package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URI
import java.time.ZoneId

@Serializable
internal data class PhonePreferences(
    val speechVoice: String? = null,
    val speechReply: String = "auto",
    val locale: String? = null,
    val timeZone: String? = null,
    val hourCycle: String = "auto",
    val quietHoursEnabled: Boolean = true,
    val quietStart: String = "22:00",
    val quietEnd: String = "08:00",
    val proactivePaused: Boolean = true,
    val localFilesEnabled: Boolean = false,
    val notificationRule: String = "",
    val rules: String = "",
)

@Serializable internal data class OwnerSession(val settings: OwnerSettings, val capabilities: OwnerCapabilities = OwnerCapabilities(), val user: OwnerUser? = null)
@Serializable internal data class OwnerUser(val id: String? = null, val name: String? = null, val email: String? = null, val avatarUrl: String? = null)
@Serializable internal data class OwnerSettings(
    val theme: String = "system",
    val usageData: Boolean,
    val usageDataRevision: String? = null,
    val traces: Boolean,
    val onboardingCompleted: Boolean = true,
    val teamBotsNotified: Boolean = false,
    val teamBotsDismissed: Boolean = false,
    val botsIntroSeen: Boolean = false,
    val toolOutputRetentionDays: Int? = null,
)
@Serializable internal data class OwnerCapabilities(
    val developer: Boolean = false,
    val turnTraces: Boolean = false,
    val traces: Boolean = false,
    val updatesEmail: Boolean = false,
)

@Serializable
internal data class HostConfiguration(
    val provider: String = "unconfigured",
    val model: String = "Unconfigured",
    val llmReady: Boolean = false,
    val modelReconnect: Boolean = false,
    val modelChecking: Boolean = false,
    val integrationsReady: Boolean = false,
    val conversationResetEnabled: Boolean = false,
)

@Serializable
internal data class SpeechSettings(
    val transcription: Boolean = false,
    val synthesis: Boolean = false,
    val speechVoice: String? = null,
    val speechReply: String = "auto",
    val voices: List<SpeechVoice> = emptyList(),
    val voicesError: String? = null,
    val defaultVoice: String? = null,
    val transcriptionFormat: String? = null,
    val localInput: SpeechDownload? = null,
    val local: SpeechDownload? = null,
)

@Serializable internal data class SpeechVoice(val id: String, val name: String, val engine: String, val description: String = "",
    val language: String? = null, val source: String? = null)

@Serializable internal data class SpeechDownload(val state: String, val progress: Double? = null) {
    fun label() = when (state) {
        "downloading" -> progress?.takeIf { it in 0.0..100.0 }?.let { "Downloading · ${it.toInt()}%" } ?: "Downloading"
        "not_downloaded" -> "Not downloaded"
        "failed" -> "Download failed"
        "ready" -> "Ready"
        else -> "Unavailable"
    }
}

internal fun speechRequest(inputOnly: Boolean? = null, voice: String? = null, locale: String = java.util.Locale.getDefault().toLanguageTag()) = buildJsonObject {
    if (inputOnly != null) put("inputOnly", inputOnly) else {
        require(voice == null || voice.length <= 128)
        put("voice", voice)
    }
    if (locale.isNotBlank() && locale.length <= 35) put("locale", locale)
}

@Serializable
internal data class PreparedWork(
    val title: String,
    val draft: String,
    val updatedAt: String,
    val state: String,
    val unknowns: List<String> = emptyList(),
    val sources: List<PreparedSource> = emptyList(),
    val id: String = "",
    val url: String? = null,
    val category: String? = null,
    val summary: String? = null,
    val benefit: String? = null,
    val delayCost: String? = null,
    val impact: String? = null,
    val deadline: String? = null,
    val nextCheck: String? = null,
    val snoozedUntil: String? = null,
    val notifiedAt: String? = null,
    val feedback: String? = null,
)

@Serializable internal data class PreparedSource(
    val label: String,
    val url: String? = null,
    val sourceId: String? = null,
    val checkedAt: String? = null,
)

internal data class PreparedLink(
    val id: String,
    val title: String,
    val at: String,
    val messageId: String? = null,
)

@Serializable
internal data class FeedbackContext(
    val enabled: Boolean,
    val source: String,
    val recipient: String? = null,
    val appVersion: String? = null,
    val appRelease: String? = null,
    val platform: String? = null,
    val development: Boolean = false,
    val appModified: Boolean? = null,
) {
    fun submission(id: String, category: String, summary: String, reportId: String?) = buildJsonObject {
        put("submissionId", id)
        put("category", category)
        put("feedback", summary.trim())
        put("source", source)
        put("appVersion", appVersion)
        put("appRelease", appRelease)
        put("platform", platform)
        put("development", development)
        put("appModified", appModified?.let(::JsonPrimitive) ?: JsonNull)
        put("reportId", reportId)
        put("attachments", JsonArray(emptyList()))
    }
}

@Serializable internal data class FeedbackReport(val id: String, val content: String)
@Serializable internal data class FeedbackReceipt(val status: String)

internal enum class PhoneSetup {
    Model, Done;

    companion object {
        fun restore(saved: String?) = entries.firstOrNull { it.name == saved } ?: Done
    }
}

private val clockTime = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal val allowedHourCycles = setOf("auto", "h12", "h23")
internal val allowedAccountThemes = setOf("system", "light", "dark")
internal val allowedRetentionDays = setOf(0, 7, 30, 90)

internal fun isValidIanaZone(value: String): Boolean =
    !value.startsWith("+") && !value.startsWith("-") && runCatching { ZoneId.of(value) }.isSuccess

internal fun quietHoursPatch(start: String, end: String): JsonObject? {
    if (!clockTime.matches(start) || !clockTime.matches(end)) return null
    return buildJsonObject {
        put("quietStart", start)
        put("quietEnd", end)
    }
}

internal fun preferencesPatch(
    locale: String? = null,
    updateLocale: Boolean = false,
    timeZone: String? = null,
    updateTimeZone: Boolean = false,
    hourCycle: String? = null,
    quietHoursEnabled: Boolean? = null,
    quietStart: String? = null,
    quietEnd: String? = null,
    proactivePaused: Boolean? = null,
    localFilesEnabled: Boolean? = null,
    notificationRule: String? = null,
    rules: String? = null,
): JsonObject? {
    if (updateLocale && locale != null && locale.trim().length < 2) return null
    if (updateTimeZone && timeZone != null && !isValidIanaZone(timeZone)) return null
    if (hourCycle != null && hourCycle !in allowedHourCycles) return null
    if (quietStart != null && !clockTime.matches(quietStart)) return null
    if (quietEnd != null && !clockTime.matches(quietEnd)) return null
    if (notificationRule != null && notificationRule.length > 4000) return null
    if (rules != null && rules.length > 4000) return null
    return buildJsonObject {
        if (updateLocale) put("locale", locale?.trim()?.let(::JsonPrimitive) ?: JsonNull)
        if (updateTimeZone) put("timeZone", timeZone?.let(::JsonPrimitive) ?: JsonNull)
        if (hourCycle != null) put("hourCycle", hourCycle)
        if (quietHoursEnabled != null) put("quietHoursEnabled", quietHoursEnabled)
        if (quietStart != null) put("quietStart", quietStart)
        if (quietEnd != null) put("quietEnd", quietEnd)
        if (proactivePaused != null) put("proactivePaused", proactivePaused)
        if (localFilesEnabled != null) put("localFilesEnabled", localFilesEnabled)
        if (notificationRule != null) put("notificationRule", notificationRule)
        if (rules != null) put("rules", rules)
    }
}

internal fun accountPatch(
    theme: String? = null,
    toolOutputRetentionDays: Int? = null,
    teamBotsNotified: Boolean = false,
    teamBotsDismissed: Boolean = false,
    botsIntroSeen: Boolean = false,
): JsonObject? {
    if (theme != null && theme !in allowedAccountThemes) return null
    if (toolOutputRetentionDays != null && toolOutputRetentionDays !in allowedRetentionDays) return null
    return buildJsonObject {
        if (theme != null) put("theme", theme)
        if (toolOutputRetentionDays != null) put("toolOutputRetentionDays", toolOutputRetentionDays)
        if (teamBotsNotified) put("teamBotsNotified", true)
        if (teamBotsDismissed) put("teamBotsDismissed", true)
        if (botsIntroSeen) put("botsIntroSeen", true)
    }
}

internal fun preparedId(link: String, origin: String): String? {
    val path = if (link.startsWith("/")) link else {
        val base = httpsAddress(origin) ?: return null
        val url = httpsAddress(link) ?: return null
        if (!url.host.equals(base.host, ignoreCase = true) ||
            url.httpsPort() != base.httpsPort() || url.rawQuery != null || url.rawFragment != null
        ) return null
        url.rawPath
    }
    return path.takeIf { it.startsWith("/prepared/") }?.removePrefix("/prepared/")?.takeIf(wireUuid::matches)
}

private val preparedLinkCandidate = Regex("""(?<![/\w.-])(?:[a-zA-Z][a-zA-Z0-9+.-]*://[^\s<>"')\]]*)?/prepared/[0-9a-fA-F-]{36}(?:[?#][^\s<>"')\]]*)?""")
private val markdownPreparedLink = Regex("""\[([^\]\r\n]{1,120})]\(((?:[a-zA-Z][a-zA-Z0-9+.-]*://[^\s<>"')\]]*)?/prepared/[0-9a-fA-F-]{36}(?:[?#][^\s<>"')\]]*)?)\)""")

internal fun extractPreparedLinks(text: String, origin: String): List<Pair<String, String?>> {
    val labeled = linkedMapOf<String, String?>()
    markdownPreparedLink.findAll(text).forEach { match ->
        val id = preparedId(match.groupValues[2], origin) ?: return@forEach
        val label = match.groupValues[1].trim().takeIf { it.isNotEmpty() }
        labeled.putIfAbsent(id, label)
    }
    preparedLinkCandidate.findAll(text).forEach { match ->
        val id = preparedId(match.value, origin) ?: return@forEach
        labeled.putIfAbsent(id, null)
    }
    return labeled.entries.map { it.key to it.value }
}

internal fun Home.preparedLinks(extraRuns: List<Run> = emptyList()): List<PreparedLink> {
    val base = origin ?: return emptyList()
    val found = linkedMapOf<String, PreparedLink>()
    messages.asReversed().forEach { message ->
        if (message.botId != botId || message.role != "assistant" || message.id in hidden ||
            message.turnId in verification || message.computerOnly || message.unsupported
        ) return@forEach
        message.card()?.links?.forEach { link ->
            val id = preparedId(link.url, base) ?: return@forEach
            val label = link.label.trim().takeIf { it.isNotEmpty() && !it.equals("Details", ignoreCase = true) }
            found.putIfAbsent(id, PreparedLink(id, label ?: "Prepared work", message.createdAt, message.id))
        }
        val content = listOfNotNull(message.text, message.displayText).joinToString("\n")
        extractPreparedLinks(content, base).forEach { (id, label) ->
            found.putIfAbsent(id, PreparedLink(id, label ?: "Prepared work", message.createdAt, message.id))
        }
    }
    val scheduleIds = schedules.map { it.id }.toSet()
    val messageIds = messages.map { it.id }.toSet()
    (extraRuns + runs).sortedByDescending { it.createdAt }.forEach { run ->
        val scoped = run.scheduleId in scheduleIds || (run.messageId != null && run.messageId in messageIds)
        if (!scoped) return@forEach
        val content = listOfNotNull(run.messageText, run.messagePreview).joinToString("\n")
        extractPreparedLinks(content, base).forEach { (id, label) ->
            found.putIfAbsent(
                id,
                PreparedLink(
                    id,
                    label ?: run.title.ifBlank { "Prepared work" },
                    run.createdAt,
                    run.messageId?.takeIf { it in messageIds },
                ),
            )
        }
    }
    return found.values.sortedByDescending { it.at }
}

private fun URI.httpsPort() = if (port == -1) 443 else port

@Serializable internal data class PrivacyNotice(val content: String? = null)
