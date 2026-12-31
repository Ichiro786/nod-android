package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/**
 * Reason codes Nod started sending in v0.11.4, in the words its own clients use. They arrive as plain
 * strings, so a server that is older sends none and one that is newer can add a code without breaking a screen.
 * Sources: src/web/components/action-card.tsx, src/shared/task-status.ts, src/web/pages/schedule.tsx.
 */
private val askReasons = mapOf(
    "unrequested" to "Your messages and rules don’t cover this",
    "rule" to "One of your rules asks first",
    "background" to "Your notification rule doesn’t cover this",
    "schedule" to "The schedule doesn’t cover this",
    "check_failed" to "The action check failed",
    "answer_rejected" to "The action check gave no usable answer",
)

// These codes are metadata, not free text supplied by an agent. An unfamiliar projection
// can still explain the stop, but can't authorize an action on the phone.
internal fun Approval.validReviewMetadata(): Boolean {
    if (reason != null && reason !in askReasons) return false
    val check = trustCheck ?: return true
    if (check !is JsonObject) return false
    return when (reason) {
        "answer_rejected" -> check.keys == setOf("rejection") && check.text("rejection") in setOf(
            "no_answer", "previous_instruction_unavailable", "missing_source", "invalid_source", "out_of_range",
            "not_authorizable", "read_disallowed", "source_unavailable", "replacement_requires_message")
        "check_failed" -> check.keys.all { it in setOf("errorClass", "status", "code") } &&
            check.text("errorClass") in setOf("Error", "TypeError", "SyntaxError", "RangeError", "TimeoutError", "AbortError", "ModelServiceError") &&
            ("status" !in check || (check["status"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull in 400..599) &&
            ("code" !in check || check.text("code") in setOf("decision_transport", "decision_http", "decision_response", "decision_json", "decision_validation"))
        else -> false
    }
}

/** Why Nod stopped to ask, with the check's own code when the check is what went wrong. */
internal fun Approval.askedBecause(): String? {
    val text = askReasons[reason] ?: return null
    val check = trustCheck as? JsonObject
    fun part(key: String) = (check?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        ?.takeIf { it.length <= 60 && it.matches(Regex("[A-Za-z0-9_]+")) }
    fun httpStatus() = (check?.get("status") as? JsonPrimitive)?.takeUnless { it.isString }
        ?.content?.toIntOrNull()?.takeIf { it in 400..599 }?.let { "HTTP $it" }
    val detail = when (reason) {
        "answer_rejected" -> listOfNotNull(part("rejection"))
        "check_failed" -> listOfNotNull(part("errorClass"), httpStatus(), part("code"))
        else -> emptyList()
    }
    return if (detail.isEmpty()) text else "$text (${detail.joinToString()})"
}

private val cancelReasons = mapOf(
    "owner_stopped" to "You stopped this task.",
    "owner_stopped_all" to "You stopped all work in chat.",
    "owner_stopped_bot" to "You stopped this bot’s work.",
    "question_dismissed" to "You dismissed its question.",
    "nod_stopped" to "Nod stopped this task from chat.",
    "nod_stopped_all" to "Nod stopped it with the other open work in its chat.",
    "nod_closed" to "Nod closed this task without finishing it.",
    "chat_cleared" to "The chat was cleared.",
    "bot_removed" to "Its bot was removed.",
    "schedule_changed" to "Its schedule was changed, paused or deleted, or started a new run.",
)

internal fun cancelReasonText(reason: String?): String? = cancelReasons[reason]

/** The one line that says where a task stands: its question, its result, why it stopped, or what it is doing. */
internal val Task.headline: String get() = when (status) {
    "done" -> result.ifBlank { "Finished without a result." }
    "cancelled" -> result.ifBlank { cancelReasonText(cancelReason) ?: now }
    "needs_you" -> question ?: "Reply to continue this task."
    "failed" -> "This task failed. Reply to continue, or stop the task."
    else -> now
}

@Serializable internal data class RunDelivery(val target: String = "web", val result: String = "", val reason: String? = null)

private val blockReasons = mapOf(
    "message_owner_changed" to "the message belongs to another account",
    "question_closed" to "the question was already answered",
    "channel_access_changed" to "channel access changed",
    "reply_window_closed" to "the chat app’s reply window closed",
    "message_changed" to "the message changed",
    "presentation_unavailable" to "Nod couldn’t prepare the message",
    "thread_changed" to "the conversation changed",
)

/** Where a schedule's result went, or null when nothing was meant to be sent or the server doesn't say. */
internal fun RunDelivery.label(): String? {
    val channel = when (target) {
        "telegram" -> "Telegram"
        "whatsapp" -> "WhatsApp"
        else -> "your chat app"
    }
    return when (result) {
        "sent" -> "Sent to $channel"
        "waiting" -> "Waiting to send to $channel"
        "not_confirmed" -> "${channel.replaceFirstChar(Char::uppercase)} didn’t confirm delivery"
        "blocked" -> "Didn’t reach $channel" + blockReasons[reason]?.let { ": $it" }.orEmpty()
        "not_routed" -> if (target == "web") "Shown in Nod only" else "Not sent to $channel"
        else -> null
    }
}

/** How long the server keeps saved tool outputs. 0 keeps them. */
internal val outputRetention = mapOf(0 to "Never", 7 to "7 days", 30 to "30 days", 90 to "90 days")
