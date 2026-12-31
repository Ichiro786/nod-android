package io.github.ichiro786.nodandroid.data

import java.text.Normalizer
import java.time.Instant

internal enum class AlertAction { Approve, Decline, Reply }

// Stay below Android's notification text clipping threshold. Never silently send a prefix.
internal fun String.safeAlertReply(): Boolean {
    if (length !in 1..4_000 || !safeApprovalText(this)) return false
    val plain = Normalizer.normalize(this, Normalizer.Form.NFKC).trim()
    return !plain.startsWith('/') && !paymentCodeLike(plain.map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString(""))
}

internal data class Alert(
    val key: String, val channel: String, val task: String? = null, val bot: String? = null,
    val message: String? = null, val actions: List<AlertAction> = emptyList(),
    val title: String = "Nod", val body: String = "Open Nod for an update",
    val messaging: Boolean = false, val approveLabel: String = "Approve", val declineLabel: String = "Decline",
    val turn: String? = null, val revision: String? = null,
) {
    // Persist only identifiers, never preview text. Either source may arrive first.
    val keys get() = buildSet {
        add(key)
        if (channel == DONE) {
            message?.let { add("reply:$it") }
            turn?.takeIf(actionId::matches)?.let { add("turn:$it") }
        }
    }
}

internal fun Snapshot.alertPage(bot: String?, page: List<Message>): List<Message> {
    val pending = pendingAnswerChoiceMessageIds?.toSet()
    val hidden = hiddenMessageIds.toSet()
    return page.filter { it.botId == bot && it.id !in hidden }.map { message ->
        if (pending != null && message.answerChoices != null)
            message.copy(answerChoicesPending = message.id in pending) else message
    }
}

internal fun Snapshot.pendingCards(bot: String?, page: List<Message>) =
    alertPage(bot, page).filter { it.role == "assistant" && it.pending }

internal fun Snapshot.reviewCard(
    bot: String?, page: List<Message>, id: String?, key: String?, action: AlertAction,
): Message? {
    if (verificationRequests.isNotEmpty()) return null
    val card = alertPage(bot, page).singleOrNull { it.id == id } ?: return null
    val item = card.pendingAlert() ?: return null
    return card.takeIf { item.key == key && action in item.actions }
}

private val likelyCode = Regex("""(?<!\p{Nd})(?:\p{Nd}[ -]?){5,8}(?!\p{Nd})""")
private fun String.previewable() = safeApprovalText(this) && !likelyCode.containsMatchIn(this)
private fun String.preview(limit: Int = 360): String {
    val plain = trim().replace(Regex("""\s+"""), " ")
    if (plain.length <= limit) return plain
    return plain.take(limit - 1).trimEnd { it.isHighSurrogate() || it.isWhitespace() } + "…"
}

internal fun Message.alertActions(): List<AlertAction> = when {
    role != "assistant" || unsupported || computerOnly || !actionId.matches(id) ||
        (botId != null && !actionId.matches(botId)) || interaction?.open == false -> emptyList()
    approval?.state == "pending" -> listOf(AlertAction.Approve, AlertAction.Decline)
    openQuestion && text.previewable() && displayText == null &&
        answerChoices?.options?.all { it.caption.previewable() } == true -> listOf(AlertAction.Reply)
    else -> emptyList()
}

private fun Message.pendingAlert(): Alert? {
    if (role != "assistant" || !actionId.matches(id) || (botId != null && !actionId.matches(botId))) return null
    val actions = alertActions()
    val request = approval
    if (request?.state == "pending") {
        val key = "approval:${interaction?.id?.takeIf(actionId::matches) ?: request.id.takeIf(actionId::matches) ?: id}"
        if (actions.isEmpty()) return Alert(key, NEEDS, bot = botId, message = id, body = "Review an approval on your computer")
        return Alert(key, NEEDS, bot = botId, message = id, actions = actions,
            title = request.title.preview(100), body = (request.cardQuestion ?: text.takeIf { request.questionOnly && it.previewable() }
                ?: "${request.app.ifBlank { "Nod" }} · Review the full action before deciding.").preview(),
            approveLabel = request.label(true), declineLabel = request.label(false), revision = alertRevision())
    }
    if (!openQuestion || answerChoices == null) return null
    val key = "question:$id"
    if (actions.isEmpty()) return Alert(key, NEEDS, bot = botId, message = id, body = "Open Nod to review a question")
    val options = answerChoices.options.joinToString(" · ") { it.caption.preview(80) }
    return Alert(key, NEEDS, bot = botId, message = id, actions = actions,
        title = "Nod has a question", body = "${text.preview(220)}\n${options.preview(240)}", revision = alertRevision())
}

private fun Message.completionText(): String? {
    if (row != ChatRow.Reply || !actionId.matches(id) || approval != null || answerChoices != null ||
        answerChoicesPending || interaction != null || choiceAnswer != null || failure() != null ||
        cardAnswer || cardChoice || audioCaption != null || retryable) return null
    return (displayText ?: text).takeIf { it.previewable() }?.preview()
}

private fun List<Message>.canFollowUp(target: Message) = lastOrNull() == target &&
    count { it.id == target.id } == 1 && none { it.pending } && target.presentation == null &&
    target.suggestions == null && target.attachments.isEmpty() && target.displayText == null

internal fun Snapshot.completedReply(bot: String?, page: List<Message>, since: Instant? = null): Alert? {
    val visible = alertPage(bot, page)
    val latest = visible.lastOrNull() ?: return null
    if (latest.role != "assistant" || latest.pending || !actionId.matches(latest.id)) return null
    val turn = turns.singleOrNull { it.id == latest.turnId && it.botId == bot && it.owner && it.status == "succeeded" } ?: return null
    if (!actionId.matches(turn.id) || (since != null && runCatching { Instant.parse(latest.createdAt) >= since }.getOrDefault(false).not())) return null
    val text = latest.completionText()
    val canReply = text != null && visible.canFollowUp(latest) && verificationRequests.isEmpty()
    val sender = latest.speakerName ?: bots.singleOrNull { it.id == bot }?.name
    return Alert("reply:${latest.id}", DONE, bot = bot, message = latest.id, turn = turn.id,
        actions = if (canReply) listOf(AlertAction.Reply) else emptyList(),
        title = sender?.takeIf { it.previewable() }?.preview(60) ?: "Nod",
        body = text ?: "Your reply is ready", messaging = text != null,
        revision = if (canReply) latest.alertRevision() else null)
}

internal fun alerts(tasks: List<Task>, messages: List<Message>, ongoing: Boolean): List<Alert> {
    val cards = messages.mapNotNull { it.pendingAlert() }
    val chats = messages.groupBy { it.botId }
    return (cards + tasks.mapNotNull { task ->
        if (!actionId.matches(task.id) || (task.botId != null && !actionId.matches(task.botId))) return@mapNotNull null
        val (channel, status) = when (task.status) {
            "done" -> DONE to "Finished"
            "failed", "error" -> ERRORS to "Needs review"
            "needs_you" -> NEEDS to "Needs your nod"
            "working" -> if (ongoing) ONGOING to "In progress" else return@mapNotNull null
            else -> return@mapNotNull null
        }
        if (channel == NEEDS && cards.any { it.bot == task.botId && it.message == task.questionMessageId }) return@mapNotNull null
        val page = chats[task.botId].orEmpty()
        // messageId is often the *user's* request. Only a finishMessageId can authorize a follow-up.
        val finish = if (channel == DONE) page.singleOrNull { it.id == task.finishMessageId && it.role == "assistant" } else null
        val title = task.title.takeIf { it.previewable() }?.preview(100)
        val reply = finish?.completionText()
        val detail = task.headline.takeIf { it.previewable() }?.preview()
        val canReply = title != null && finish != null && reply != null && page.canFollowUp(finish) &&
            task.result.let { it.isBlank() || it.previewable() }
        Alert("task:${task.id}:${task.status}", channel, task.id, task.botId, finish?.id,
            actions = if (canReply) listOf(AlertAction.Reply) else emptyList(),
            title = if (title == null) "Nod · $status" else "$status · $title",
            body = if (title == null) "Open Nod for an update" else reply ?: detail ?: "Open Nod for details",
            turn = finish?.turnId, revision = if (canReply) finish?.alertRevision(task) else null)
    }).distinctBy { it.key }
}
