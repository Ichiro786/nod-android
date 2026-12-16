package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URI

@Serializable
internal data class PhonePreferences(
    val locale: String? = null,
    val timeZone: String? = null,
    val hourCycle: String = "auto",
    val quietHoursEnabled: Boolean = true,
    val quietStart: String = "22:00",
    val quietEnd: String = "08:00",
    val proactivePaused: Boolean = true,
    val notificationRule: String = "",
)

@Serializable internal data class OwnerSession(val settings: OwnerSettings, val capabilities: OwnerCapabilities = OwnerCapabilities())
@Serializable internal data class OwnerSettings(val theme: String = "system", val usageData: Boolean, val traces: Boolean)
@Serializable internal data class OwnerCapabilities(val traces: Boolean = false)

@Serializable
internal data class SpeechSettings(
    val transcription: Boolean = false,
    val synthesis: Boolean = false,
    val speechVoice: String? = null,
    val speechReply: String = "auto",
    val voices: List<SpeechVoice> = emptyList(),
    val voicesError: String? = null,
)

@Serializable internal data class SpeechVoice(val id: String, val name: String, val engine: String, val description: String = "")

@Serializable
internal data class PreparedWork(
    val title: String,
    val draft: String,
    val updatedAt: String,
    val state: String,
    val unknowns: List<String> = emptyList(),
    val sources: List<PreparedSource> = emptyList(),
)

@Serializable internal data class PreparedSource(val label: String, val url: String? = null)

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

/**
 * Phone onboarding is two steps: pairing (step 1) and the model step (step 2), which ends in
 * Finish setup. Apps and notification channels live in Settings and the drawer, not onboarding.
 */
internal enum class PhoneSetup {
    Model, Done;

    companion object {
        // Older builds saved "Apps" or "Alerts" for removed stages: those phones are past the model step.
        fun restore(saved: String?) = entries.firstOrNull { it.name == saved } ?: Done
    }
}

internal const val SetupSteps = 2

internal fun setupStepLabel(step: Int) = "Step ${step.coerceIn(1, SetupSteps)} of $SetupSteps"

internal fun setupFraction(step: Int) = step.coerceIn(0, SetupSteps).toFloat() / SetupSteps

private val clockTime = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal fun quietHoursPatch(start: String, end: String): JsonObject? {
    if (!clockTime.matches(start) || !clockTime.matches(end)) return null
    return buildJsonObject {
        put("quietStart", start)
        put("quietEnd", end)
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

private fun URI.httpsPort() = if (port == -1) 443 else port

@Serializable internal data class PrivacyNotice(val content: String? = null)
