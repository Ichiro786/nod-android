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
internal suspend fun NodApi.reportOpenedLink(origin: String, consent: Boolean) {
    require(consent && pair.linkOrigin(origin) == origin)
    val session = get<CampaignSession>("session")
    require(session.settings?.usageData == true && session.analytics?.enabled == true)
    request("link-preview/opened", buildJsonObject { put("source", "text"); put("url", origin) })
}
