package io.github.ichiro786.nodandroid.data

import java.net.URI
import kotlinx.serialization.json.*

internal enum class DiagnosticView(val title: String, val path: String) {
    Health("Health", "health"), Desktop("Desktop", "desktop/status"), Configuration("Configuration", "configuration"), Traces("Turn traces", "traces"),
}

internal fun JsonObject.traceSummaries() = objects("turns").filter { it.text("id")?.let(wireUuid::matches) == true }
internal suspend fun NodApi.trace(id: String): JsonObject {
    require(wireUuid.matches(id))
    return get<JsonObject>("turns/$id/trace").also { check((it["turn"] as? JsonObject)?.text("id") == id) }
}

// Never re-display model payloads, system instructions, credentials or arbitrary tool input/output.
private val visibleFields = setOf("ok", "source", "visible", "task", "title", "at", "provider", "model", "llmReady",
    "modelReconnect", "modelChecking", "integrationsReady", "conversationResetEnabled", "status", "background", "createdAt",
    "startedAt", "finishedAt", "endedAt", "stopReason", "requestKind", "type", "summary", "inputTokens", "outputTokens",
    "totalTokens", "cacheReadTokens", "cacheWriteTokens", "costUsd")
internal fun JsonObject.diagnosticLines(): List<String> = entries.mapNotNull { (key, value) ->
    if (key !in visibleFields || value !is JsonPrimitive || value == JsonNull) null
    else "$key: ${redactDetails(value.content).take(300)}"
} + (this["usage"] as? JsonObject)?.entries.orEmpty().mapNotNull { (key, value) ->
    if (key in visibleFields && value is JsonPrimitive && value.doubleOrNull?.isFinite() == true) "$key: $value" else null
}

/** Consent is per tap. Never pass a path, query, fragment, pairing link or email to the telemetry route. */
internal fun Pairing.linkOrigin(url: String): String? {
    if (!safeInput(url) || url.length > 2048) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.host == null || uri.rawUserInfo != null) return null
    return strictOrigin("https://${uri.rawAuthority}")?.takeUnless { it == origin }
}

internal data class LinkGates(val usageData: Boolean?, val analytics: Boolean?) {
    /** False when nothing on this phone could make sharing work, so asking would be a dead end. */
    val askable get() = when (usageData) {
        true -> analytics == true
        // The host may report analytics as off only because usage data is off.
        false -> analytics != null
        null -> false
    }
    // Usage data off also turns the host's analytics flag off, so only the cause is worth naming.
    val blocker: String? get() = if (usageData == false) "Account usage data is off." else listOfNotNull(
        "The host didn’t report the usage data setting.".takeIf { usageData == null },
        when (analytics) {
            false -> "Host analytics is off."
            null -> "The host didn’t report its analytics status."
            true -> null
        },
    ).joinToString(" ").ifEmpty { null }
}

internal suspend fun NodApi.linkGates(): LinkGates {
    val session = get<JsonObject>("session")
    fun flag(section: String, name: String) = when ((session[section] as? JsonObject)?.get(name)) {
        JsonPrimitive(true) -> true
        JsonPrimitive(false) -> false
        else -> null
    }
    return LinkGates(flag("settings", "usageData"), flag("analytics", "enabled"))
}

internal suspend fun NodApi.enableLinkUsageData() {
    request("account", campaignAccountPatch("usageData", true), "PATCH")
}

internal class LinkBlocked(val gates: LinkGates) : IllegalStateException(gates.blocker)

// The chat UriHandler receives text URLs, not preview metadata. Never infer a source from URL contents.
internal enum class LinkSource(val wireName: String) { ChatText("text") }

internal suspend fun NodApi.reportOpenedLink(origin: String, consent: Boolean, source: LinkSource) {
    require(consent && pair.linkOrigin(origin) == origin)
    val gates = linkGates()
    if (gates.blocker != null) throw LinkBlocked(gates)
    request("link-preview/opened", buildJsonObject { put("source", source.wireName); put("url", origin) })
}
