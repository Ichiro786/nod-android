package io.github.ichiro786.nodandroid.data

import java.time.Instant
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

private const val maxDiagnosticBytes = 1024 * 1024
private const val maxDetailDepth = 6

private val prettyJson = Json { prettyPrint = true }

private val hiddenDetailKeys = setOf(
    "id", "turnId", "sessionId", "runId", "parentRunId", "callId", "messageId",
    "at", "createdAt", "ageMs", "tool", "event", "type", "status", "app", "provider",
    "source", "channel",
)

private val camelBoundary = Regex("([a-z0-9])([A-Z])")
private val separators = Regex("[_-]+")

@Serializable
internal data class FeedbackDeliveryReceipt(
    val submissionId: String = "",
    val status: String,
    val issueUrl: String? = null,
    val message: String? = null,
    val messageOmitted: Boolean = false,
    val httpStatus: Int? = null,
    val reason: String? = null,
    val canRetryAttachments: Boolean = false,
) {
    val isSettled get() = status == "submitted"
    val isSent get() = status == "submitted" || status == "partial"
    val needsCheck get() = status == "unknown"
    val canRetry get() = status == "partial" && canRetryAttachments
    val isRejected get() = status == "rejected"

    override fun toString() =
        "FeedbackDeliveryReceipt(status=$status, hasIssueUrl=${issueUrl != null}, httpStatus=$httpStatus, reason=$reason, canRetryAttachments=$canRetryAttachments)"
}

@Serializable
internal data class FeedbackDraft(
    val id: String,
    val summary: String,
    val enabled: Boolean,
    val receipt: FeedbackDeliveryReceipt? = null,
) {
    override fun toString() = "FeedbackDraft(id=$id, enabled=$enabled, status=${receipt?.status})"
}

@Serializable
internal data class FeedbackReportSnapshot(
    val id: String,
    val content: String,
    val expiresAt: String? = null,
) {
    fun isExpired(now: Instant = Instant.now()): Boolean {
        val raw = expiresAt ?: return false
        val at = runCatching { Instant.parse(raw) }.getOrNull() ?: return true
        return !at.isAfter(now)
    }

    override fun toString() =
        "FeedbackReportSnapshot(id=$id, bytes=${content.toByteArray(Charsets.UTF_8).size}, expiresAt=$expiresAt)"
}

internal data class DiagnosticSection(
    val name: String,
    val label: String,
    val status: String,
    val scope: String,
    val rows: Int,
    val truncated: Boolean,
)

internal data class DiagnosticLogCoverage(
    val hours: Int?,
    val dropped: Int,
    val truncated: Boolean,
    val unavailable: Boolean,
)

internal data class DiagnosticCoverage(
    val hours: Int?,
    val contentIncluded: Boolean,
    val redaction: String,
    val truncated: Boolean,
    val logs: DiagnosticLogCoverage?,
    val sections: List<DiagnosticSection>,
) {
    val hasUnavailable get() = sections.any { it.status == "unavailable" }
    val redactionUnavailable get() = redaction == "unavailable"
}

internal data class DiagnosticDetail(val label: String, val value: String)

internal data class DiagnosticEntry(
    val title: String,
    val description: String? = null,
    val status: String? = null,
    val age: String? = null,
    val details: List<DiagnosticDetail> = emptyList(),
)

internal data class DiagnosticMessage(
    val roleLabel: String,
    val role: String,
    val text: String,
    val age: String? = null,
    val characters: Long? = null,
    val attachmentCount: Long? = null,
    val hasReply: Boolean = false,
)

internal data class ParsedDiagnosticReport(
    val generatedAt: String?,
    val coverage: DiagnosticCoverage,
    val messages: List<DiagnosticMessage>,
    val turns: List<DiagnosticEntry>,
    val logs: List<DiagnosticEntry>,
    val execution: List<DiagnosticEntry>,
    val activity: List<DiagnosticEntry>,
    val connections: List<DiagnosticEntry>,
    val overview: List<DiagnosticDetail>,
    val rawJson: String,
) {
    val hasActivity get() = turns.isNotEmpty() || logs.isNotEmpty() || execution.isNotEmpty() || activity.isNotEmpty()
    val totalCount get() = messages.size + turns.size + logs.size + execution.size + activity.size + connections.size
}

internal fun normalizeFeedbackId(id: String): String? =
    id.trim().takeIf(wireUuid::matches)?.lowercase(Locale.ROOT)

internal fun bugReportDraftId(presentation: JsonElement?): String? {
    val obj = presentation as? JsonObject ?: return null
    val version = (obj["version"] as? JsonPrimitive)?.intOrNull ?: return null
    val type = (obj["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    if (version != 1 || type != "bug-report") return null
    return (obj["draftId"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::normalizeFeedbackId)
}

internal fun safeFeedbackIssueUrl(url: String?, pair: Pairing): String? {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() && it.length <= 2048 } ?: return null
    val uri = httpsAddress(raw) ?: return null
    if (uri.host.isNullOrBlank()) return null
    if (!pair.safeInput(raw)) return null
    return raw
}

internal fun draftSendPayload(reportId: String?): JsonObject {
    val normalized = reportId?.let {
        requireNotNull(normalizeFeedbackId(it)) { "Invalid diagnostic report ID." }
    }
    return buildJsonObject {
        put("reportId", normalized?.let(::JsonPrimitive) ?: JsonNull)
    }
}

internal fun isFeedbackRejection(error: Throwable): Boolean {
    val failure = error as? HttpFailure ?: return false
    return (failure.code in 400..499 && failure.code != 408 && failure.code != 409) || failure.code == 503
}

internal fun feedbackErrorMessage(error: Throwable, fallback: String): String {
    val failure = error as? HttpFailure
    failure?.serverMessage()?.let { return it }
    return when (failure?.code) {
        401 -> "That pairing token didn’t work. Reconnect and try again."
        403 -> "Access denied (HTTP 403). Check the server address and proxy access."
        404 -> "This bug report is no longer available (HTTP 404)."
        408 -> "The request timed out (HTTP 408). Check delivery status before sending again."
        409 -> "This submission already exists or changed (HTTP 409). Check delivery status."
        410 -> "The diagnostic report or attachment expired (HTTP 410). Refresh and try again."
        413 -> "This report is too large to send (HTTP 413)."
        429 -> "Too many requests (HTTP 429). Wait a moment and try again."
        503 -> "Feedback sending is not configured on this server (HTTP 503)."
        in 500..599 -> "$fallback (HTTP ${failure!!.code})"
        else -> fallback
    }
}

internal fun feedbackReceiptTitle(receipt: FeedbackDeliveryReceipt, hasDraftReport: Boolean = false): String =
    when (receipt.status) {
        "submitted" -> if (hasDraftReport) "Sent to the Nod team" else "Feedback sent"
        "partial" -> if (hasDraftReport) "Sent without the diagnostic report" else "Feedback sent, but an attachment is missing"
        "rejected" -> "Couldn’t send this report"
        "unknown" -> "Delivery not confirmed yet"
        else -> "Submission status: ${receipt.status}"
    }

internal fun feedbackReceiptDetail(receipt: FeedbackDeliveryReceipt): String {
    receipt.message?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    return when (receipt.status) {
        "submitted" -> "Your feedback was received."
        "partial" -> if (receipt.canRetryAttachments) {
            "You can retry sending the missing report or finish without it."
        } else {
            "The missing report is no longer available to retry. You can finish without it."
        }
        "rejected" -> when (receipt.reason) {
            "rate_limited" -> "Too many reports were sent recently. Wait a moment and try again."
            else -> "This submission was not received. Review your feedback and try again."
        }
        "unknown" -> "Your feedback may have been received. Check delivery status before sending again."
        else -> "Check delivery status for the latest update."
    }
}

internal fun feedbackFieldLabel(raw: String, fallback: String = "Detail"): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return fallback
    val words = clean.replace(separators, " ").replace(camelBoundary, "$1 $2").trim()
    if (words.isEmpty()) return fallback
    return words.replaceFirstChar { it.uppercase(Locale.ROOT) }
        .let { it.first() + it.drop(1).lowercase(Locale.ROOT) }
}

internal fun feedbackStatusLabel(status: String): String = when (status) {
    "succeeded" -> "Completed"
    else -> feedbackFieldLabel(status, "Unknown")
}

internal fun formatFeedbackAge(ageMs: Long?): String? {
    val ms = ageMs ?: return null
    if (ms < 0L) return null
    val seconds = ms / 1000L
    return when {
        seconds < 5L -> "Just now"
        seconds < 60L -> "${seconds}s ago"
        seconds < 3600L -> "${seconds / 60L}m ago"
        seconds < 86_400L -> "${seconds / 3600L}h ago"
        else -> "${seconds / 86_400L}d ago"
    }
}

internal fun parseDiagnosticReport(content: String): ParsedDiagnosticReport? {
    if (content.isBlank() || content.toByteArray(Charsets.UTF_8).size > maxDiagnosticBytes) return null
    val data = runCatching { wire.parseToJsonElement(content) as? JsonObject }.getOrNull() ?: return null
    if (data.str("format") != "nod-feedback-report-v3") return null
    val coverageObj = data.obj("coverage") ?: return null
    val contentIncluded = coverageObj.bool("contentIncluded") ?: return null
    val redaction = coverageObj.str("redaction") ?: return null
    val validCoverage = (contentIncluded && redaction == "best-effort") ||
        (!contentIncluded && redaction == "unavailable")
    if (!validCoverage) return null

    val logsCoverage = coverageObj.obj("logs")?.let {
        DiagnosticLogCoverage(
            hours = it.int("hours"),
            dropped = it.int("dropped") ?: 0,
            truncated = it.bool("truncated") ?: false,
            unavailable = it.bool("unavailable") ?: false,
        )
    }
    val sections = coverageObj.obj("sections")?.entries?.map { (name, value) ->
        val row = value as? JsonObject
        DiagnosticSection(
            name = name,
            label = feedbackFieldLabel(name, "Section"),
            status = row?.str("status") ?: "unavailable",
            scope = row?.str("scope") ?: "recent",
            rows = row?.int("rows") ?: 0,
            truncated = row?.bool("truncated") ?: false,
        )
    }?.sortedBy { it.label }.orEmpty()
    val coverage = DiagnosticCoverage(
        hours = coverageObj.int("hours"),
        contentIncluded = contentIncluded,
        redaction = redaction,
        truncated = coverageObj.bool("truncated") ?: false,
        logs = logsCoverage,
        sections = sections,
    )

    val messages = data.objects("messages").map { row ->
        val role = row.str("role") ?: "unknown"
        DiagnosticMessage(
            roleLabel = when (role) {
                "assistant" -> "Nod"
                "user" -> "You"
                else -> feedbackFieldLabel(role, "Message")
            },
            role = role,
            text = row.str("text") ?: "[content omitted]",
            age = formatFeedbackAge(row.long("ageMs")),
            characters = row.long("characters"),
            attachmentCount = row.long("attachmentCount"),
            hasReply = row.bool("hasReply") == true,
        )
    }

    val turns = data.objects("turns").asReversed().map { row ->
        val title = feedbackFieldLabel(row.str("source") ?: row.str("channel") ?: "Request", "Request")
        DiagnosticEntry(
            title = title,
            description = row.str("error"),
            status = row.str("status"),
            age = formatFeedbackAge(row.long("ageMs")),
            details = extractDetails(row),
        )
    }

    val logs = mergeDiagnosticLogs(data).map { entry ->
        val nested = entry.obj("data") ?: entry
        val event = entry.str("event")
        val title = feedbackFieldLabel(
            nested.str("tool") ?: nested.str("event") ?: event ?: "App error",
            "App error",
        )
        val nestedError = nested.obj("error")
        val description = nested.str("message") ?: nestedError?.str("message")
        val status = when (event) {
            "tool_start" -> "input"
            "failure" -> "failed"
            else -> nested.str("status") ?: if (event == "tool_end") "result" else null
        }
        DiagnosticEntry(
            title = title,
            description = description,
            status = status,
            age = formatFeedbackAge(entry.long("ageMs")),
            details = extractDetails(nested),
        )
    }

    val execution = data.objects("execution").asReversed().map { row ->
        DiagnosticEntry(
            title = feedbackFieldLabel(row.str("tool") ?: "Agent", "Agent"),
            description = feedbackFieldLabel(row.str("type") ?: row.str("event") ?: "Activity", "Activity"),
            age = formatFeedbackAge(row.long("ageMs")),
            details = extractDetails(row),
        )
    }

    val activity = data.obj("appActivity")?.objects("entries").orEmpty().asReversed().map { row ->
        val props = row.obj("properties") ?: JsonObject(emptyMap())
        val context = feedbackFieldLabel(
            props.str("app") ?: props.str("area") ?: props.str("provider") ?: "App",
            "App",
        )
        val title = when (row.str("event")) {
            "screen" -> "Opened ${feedbackFieldLabel(props.str("screen").orEmpty().removePrefix("/"), "Chat")}"
            "request_failed" -> "$context request failed"
            "ui_error" -> "$context error"
            "service_used" -> "$context action"
            else -> "$context connection"
        }
        DiagnosticEntry(
            title = title,
            status = props.str("status") ?: props.str("outcome"),
            age = formatFeedbackAge(row.long("ageMs")),
            details = extractDetails(props),
        )
    }

    val connections = buildList {
        data.objects("connections").forEach { row ->
            add(DiagnosticEntry(
                title = feedbackFieldLabel(row.str("app") ?: row.str("method") ?: "Connection", "Connection"),
                status = row.str("status"),
                details = extractDetails(row),
            ))
        }
        data.objects("directConnections").forEach { row ->
            val status = when {
                row.bool("reconnectRequired") == true -> "reconnect"
                row.bool("replaced") == true -> "replaced"
                else -> "configured"
            }
            add(DiagnosticEntry(
                title = "Direct connection",
                status = status,
                details = extractDetails(row),
            ))
        }
        data.objects("modelConnections").forEach { row ->
            add(DiagnosticEntry(
                title = feedbackFieldLabel(row.str("provider") ?: row.str("method") ?: "Model connection", "Model connection"),
                status = row.str("status"),
                details = extractDetails(row),
            ))
        }
    }

    val overview = buildList {
        data.str("generatedAt")?.let { add(DiagnosticDetail("Generated", it)) }
        coverage.hours?.let { add(DiagnosticDetail("Window", "Last $it hours")) }
        add(DiagnosticDetail("Content included", if (coverage.contentIncluded) "Yes" else "No"))
        add(DiagnosticDetail("Redaction", feedbackFieldLabel(coverage.redaction, "Unknown")))
        add(DiagnosticDetail("Truncated", if (coverage.truncated) "Yes" else "No"))
        data.obj("environment")?.let { env ->
            env.str("appVersion")?.let { add(DiagnosticDetail("App version", it)) }
            env.str("appRelease")?.let { add(DiagnosticDetail("Release", it)) }
            env.str("platform")?.let { add(DiagnosticDetail("Platform", it)) }
            env.str("source")?.let { add(DiagnosticDetail("Source", feedbackFieldLabel(it))) }
            env.bool("development")?.let { add(DiagnosticDetail("Development", if (it) "Yes" else "No")) }
        }
        data.obj("runtime")?.let { rt ->
            rt.str("provider")?.let { add(DiagnosticDetail("Model provider", feedbackFieldLabel(it))) }
            rt.str("model")?.let { add(DiagnosticDetail("Model", it)) }
            rt.str("modelFamily")?.let { add(DiagnosticDetail("Model family", feedbackFieldLabel(it))) }
            rt.str("trustModel")?.let { add(DiagnosticDetail("Trust model", feedbackFieldLabel(it))) }
        }
        data.obj("system")?.let { sys ->
            val os = listOfNotNull(sys.str("os"), sys.str("osRelease")).joinToString(" ").trim()
            if (os.isNotEmpty()) add(DiagnosticDetail("System", os))
            sys.str("arch")?.let { add(DiagnosticDetail("Architecture", it)) }
            sys.long("uptimeSeconds")?.let { add(DiagnosticDetail("Uptime", "${it}s")) }
            sys.bool("container")?.let { add(DiagnosticDetail("Container", if (it) "Yes" else "No")) }
        }
        data.obj("client")?.let { cl ->
            add(DiagnosticDetail("Client state", formatJsonValue(cl, 0)))
        }
    }

    val rawJson = runCatching { prettyJson.encodeToString(JsonElement.serializer(), data) }.getOrDefault(content)
    return ParsedDiagnosticReport(
        generatedAt = data.str("generatedAt"),
        coverage = coverage,
        messages = messages,
        turns = turns,
        logs = logs,
        execution = execution,
        activity = activity,
        connections = connections,
        overview = overview,
        rawJson = rawJson,
    )
}

private fun mergeDiagnosticLogs(data: JsonObject): List<JsonObject> {
    val combined = (data.objects("logs") + data.objects("failures") + data.objects("clientErrors"))
        .sortedByDescending { it.long("ageMs") ?: 0L }
    val entries = mutableListOf<JsonObject>()
    val starts = mutableMapOf<String, Int>()
    for (entry in combined) {
        val callId = entry.str("callId")
        val key = callId?.let { "${entry.str("turnId").orEmpty()}:$it" }
        val index = key?.let(starts::get)
        val event = entry.str("event")
        if (event == "tool_end" && index != null) {
            val prev = entries[index]
            val mergedData = buildJsonObject {
                prev.obj("data")?.forEach { (k, v) -> put(k, v) }
                entry.obj("data")?.forEach { (k, v) -> put(k, v) }
            }
            entries[index] = buildJsonObject {
                prev.forEach { (k, v) -> put(k, v) }
                entry.forEach { (k, v) -> put(k, v) }
                put("data", mergedData)
            }
            starts.remove(key)
        } else {
            if (event == "tool_start" && key != null) starts[key] = entries.size
            entries.add(entry)
        }
    }
    return entries.asReversed()
}

private fun extractDetails(row: JsonObject): List<DiagnosticDetail> =
    row.entries.filter { (key, _) -> key !in hiddenDetailKeys }.map { (key, value) ->
        val label = when (key) {
            "output", "result" -> "Result"
            "prompt" -> "Request"
            "durationMs" -> "Duration"
            else -> feedbackFieldLabel(key, "Detail")
        }
        val formatted = if (key == "durationMs") {
            (value as? JsonPrimitive)?.doubleOrNull?.let { String.format(Locale.US, "%.1f seconds", it / 1000.0) }
                ?: formatJsonValue(value, 0)
        } else {
            formatJsonValue(value, 0)
        }
        DiagnosticDetail(label, formatted)
    }

private fun formatJsonValue(value: JsonElement, depth: Int): String = when {
    value is JsonNull -> "Not recorded"
    value is JsonPrimitive && value.isString -> value.content
    value is JsonPrimitive && value.booleanOrNull != null -> if (value.booleanOrNull == true) "Yes" else "No"
    value is JsonPrimitive -> value.content
    depth >= maxDetailDepth -> "See the full report for nested details."
    value is JsonArray -> if (value.isEmpty()) "None" else value.joinToString("\n") { formatJsonValue(it, depth + 1) }
    value is JsonObject -> if (value.isEmpty()) "No details" else value.entries.joinToString("\n") { (k, v) ->
        "${feedbackFieldLabel(k, "Detail")}: ${formatJsonValue(v, depth + 1)}"
    }
    else -> value.toString()
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.bool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

private fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject


internal class FeedbackDraftRepository(private val api: NodApi) {
    fun safeInput(value: String) = api.pair.safeInput(value)
    suspend fun context(): FeedbackContext = api.get("feedback/context")
    suspend fun privacy(): PrivacyNotice = api.get("privacy")
    suspend fun buildReport(): FeedbackReportSnapshot = wire.decodeFromString(
        api.request("feedback/report", buildJsonObject { put("errorsAvailable", false) }),
    )
    suspend fun draft(id: String): FeedbackDraft {
        val normalized = requireNotNull(normalizeFeedbackId(id)) { "Invalid bug report ID." }
        return api.get("feedback/drafts/$normalized")
    }
    suspend fun sendDraft(id: String, reportId: String?): FeedbackDeliveryReceipt {
        val normalized = requireNotNull(normalizeFeedbackId(id)) { "Invalid bug report ID." }
        return wire.decodeFromString(api.request("feedback/drafts/$normalized/send", draftSendPayload(reportId)))
    }
    suspend fun sendFeedback(payload: JsonObject): FeedbackDeliveryReceipt {
        val text = (payload["feedback"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        require(api.pair.safeInput(text)) { "Feedback cannot include your pairing credentials." }
        return wire.decodeFromString(api.request("feedback", payload))
    }
    suspend fun status(id: String): FeedbackDeliveryReceipt {
        val normalized = requireNotNull(normalizeFeedbackId(id)) { "Invalid submission ID." }
        return api.get("feedback/$normalized")
    }
    suspend fun retry(id: String): FeedbackDeliveryReceipt {
        val normalized = requireNotNull(normalizeFeedbackId(id)) { "Invalid submission ID." }
        return wire.decodeFromString(api.request("feedback/$normalized/retry", buildJsonObject {}))
    }
}

internal fun Message.bugReportDraft(): String? = (presentation as? JsonObject)?.takeIf {
    role == "assistant" && !computerOnly && !unsupported && it["version"] == JsonPrimitive(1) && it.text("type") == "bug-report"
}?.text("draftId")?.takeIf(wireUuid::matches)
