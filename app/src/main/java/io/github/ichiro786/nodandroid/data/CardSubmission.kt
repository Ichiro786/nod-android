package io.github.ichiro786.nodandroid.data

import java.util.UUID
import kotlinx.serialization.json.*

/** A validated request and its local receipt. Chat and notification reviews share these builders. */
internal data class CardSubmission(val path: String, val body: JsonObject, val receipt: String)

internal fun Home.currentCard(reviewed: Message): Boolean = canAnswer(reviewed) &&
    actionId.matches(thread) && messages.singleOrNull { it.id == reviewed.id } == reviewed &&
    (reviewed.approval == null || messages.soleRequest(reviewed)) &&
    (reviewed.interaction == null || messages.count { it.interaction?.id == reviewed.interaction.id } == 1)

/** Why a waiting approval that looks answerable isn't, or null. Without this the button would do nothing. */
internal fun Home.answerConflict(reviewed: Message): String? = when {
    reviewed.approval?.state != "pending" || !canAnswer(reviewed) || currentCard(reviewed) -> null
    !actionId.matches(thread) || reviewed !in messages -> "This chat is still loading. Refresh it before you answer."
    else -> "Nod sent copies of this request that don’t match, so this phone can’t tell which one you’d answer. Review it on your computer."
}

internal fun Home.approvalRequest(reviewed: Message, approved: Boolean): CardSubmission? {
    if (!currentCard(reviewed)) return null
    val approval = reviewed.approval?.takeIf { it.state == "pending" && it.allowed } ?: return null
    val label = approval.label(approved)
    val payload = payload(label, approval.clientId(reviewed.id, approved), reviewed.id) {
        putJsonObject("approvalAnswer") {
            put("approvalId", approval.id)
            put("approved", approved)
        }
    }
    return CardSubmission("messages", payload, label)
}

internal fun Home.choiceRequest(
    reviewed: Message, ids: List<String>, written: String, clientId: String = UUID.randomUUID().toString(),
): CardSubmission? {
    if (!currentCard(reviewed) || !reviewed.openQuestion || !actionId.matches(clientId)) return null
    val answer = reviewed.answerChoices?.answer(ids, written) ?: return null
    val options = JsonArray(answer.ids.map(::JsonPrimitive))
    if (!answer.custom && reviewed.interaction != null) {
        // Never fall back to a message when the host issued an interaction but it cannot be verified.
        val target = reviewed.selectionTarget(answer) ?: return null
        return CardSubmission("interactions/$target/select", buildJsonObject { put("optionIds", options) }, answer.text)
    }
    val payload = payload(answer.text, clientId, reviewed.id) {
        putJsonObject("questionAnswer") {
            if (answer.ids.isNotEmpty()) put("choiceIds", options)
            if (answer.custom) put("custom", true)
        }
    }
    return CardSubmission("messages", payload, answer.text)
}
