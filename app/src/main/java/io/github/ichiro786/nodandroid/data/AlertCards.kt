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
    val turn: String? = null, val revision: String? = null, val choices: List<String> = emptyList(),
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
internal fun String.previewable() = safeApprovalText(this) && !likelyCode.containsMatchIn(this)

// Joiners hold emoji families together. Other invisible characters can reorder or disguise text.
private val invisible = Regex("""(?!\u200D)[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F\p{Cf}]""")
private val secretKey = Regex("""(?i)\b(?:sk-|gh[pousr]_|github_pat_|xox[baprs]-|glpat-|AKIA|ASIA|AIza|eyJ)[\w.-]{8,}|\b(?:bearer|basic)\s+\S{8,}|nodpair:\S+""")
// "The code is ready" is ordinary speech, so only password values are masked without a digit.
private val secretValue = Regex("""(?i)\b((?:pass[\s-]?(?:word|code|phrase|key)|pwd|passwd)(?=\s*(?:[:=]|\bis\b))|(?:secret|token|api[\s_-]?key|pin|otp|code|cookie)(?=\s*(?:[:=]|\bis\b)\s*\S*\d))(\s*(?:[:=]|\bis\b)\s*)(["'`*]*)[^\s"'`*]+""")
private val codeTalk = Regex("""(?i)\b(?:codes?|otp|pin|2fa|mfa|passcode|verif\w*|one[\s-]?time)\b""")

/** Masks the secret, not the message. Dates, amounts and everyday words such as "token" stay readable. */
internal fun String.redacted(): String {
    var text = replace(invisible, "").replace(secretKey, "••••••").replace(secretValue, "$1$2$3••••••")
    if (codeTalk.containsMatchIn(text)) text = likelyCode.replace(text) {
        if (it.value.trim().matches(Regex("""\d{4}-\d{2}-\d{2}"""))) it.value else "••••••" + it.value.takeLastWhile(Char::isWhitespace)
    }
    return text.trim()
}
private val String.exposesNothing get() = redacted() == replace(invisible, "").trim()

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
        if (actions.isEmpty()) return Alert(key, NEEDS, bot = botId, message = id, 
            body = listOfNotNull("Review an approval on your computer.", reviewBlock?.reason).joinToString(" "))
        return Alert(key, NEEDS, bot = botId, message = id, actions = actions,
            title = request.title.preview(100), body = (request.cardQuestion ?: text.takeIf { request.questionOnly && it.previewable() }
                ?: "${request.app.ifBlank { "Nod" }} · Review the full action before deciding.").preview(),
            approveLabel = request.label(true), declineLabel = request.label(false), revision = alertRevision())
    }
    if (!openQuestion || answerChoices == null) return null
    val key = "question:$id"
    if (actions.isEmpty()) return Alert(key, NEEDS, bot = botId, message = id, title = "Nod has a question",
        body = (displayText ?: text).redacted().preview().ifBlank { "Open Nod to review a question" })
    val options = answerChoices.options.joinToString(" · ") { it.caption.preview(80) }
    return Alert(key, NEEDS, bot = botId, message = id, actions = actions,
        title = "Nod has a question", body = "${text.preview(220)}\n${options.preview(240)}", revision = alertRevision(),
        choices = if (answerChoices.multiple) emptyList() else answerChoices.options.map { it.caption })
}

// Rendering visible text and authorizing a follow-up are separate decisions.
internal fun Message.completionText(): String? {
    if (row != ChatRow.Reply || pending || choiceAnswer != null || cardAnswer || cardChoice) return null
    return (displayText ?: replyText).redacted().preview().ifBlank { null }
}

private fun List<Message>.canFollowUp(target: Message) = lastOrNull() == target &&
    count { it.id == target.id } == 1 && none { it.pending } && target.presentation == null &&
    target.suggestions == null && target.attachments.isEmpty() && target.displayText == null &&
    actionId.matches(target.id) && target.answerChoices == null && !target.answerChoicesPending &&
    target.replyText.exposesNothing && target.interaction == null && target.failure() == null && target.audioCaption == null && !target.retryable

internal fun List<Message>.replyPreview(latest: Message): String? = latest.completionText()
    ?: if (latest.turnId == null || latest.displayText != null || latest.replyText.isNotBlank()) null
    else asReversed().firstNotNullOfOrNull {
        if (it.turnId == latest.turnId && it.botId == latest.botId) it.completionText() else null
    }

internal fun Snapshot.completedReply(bot: String?, page: List<Message>, since: Instant? = null): Alert? {
    val visible = alertPage(bot, page)
    val latest = visible.lastOrNull() ?: return null
    if (latest.role != "assistant" || latest.pending || !actionId.matches(latest.id)) return null
    val turn = turns.singleOrNull { it.id == latest.turnId && it.botId == bot && it.owner && it.status == "succeeded" } ?: return null
    if (!actionId.matches(turn.id) || (since != null && runCatching { Instant.parse(latest.createdAt) >= since }.getOrDefault(false).not())) return null
    val text = visible.replyPreview(latest)
    val canReply = latest.completionText() != null && visible.canFollowUp(latest) && verificationRequests.isEmpty()
    val sender = latest.speakerName ?: bots.singleOrNull { it.id == bot }?.name
    return Alert("reply:${latest.id}", DONE, bot = bot, message = latest.id, turn = turn.id,
        actions = if (canReply) listOf(AlertAction.Reply) else emptyList(),
        title = sender?.takeIf { it.previewable() }?.preview(60) ?: "Nod",
        body = text ?: "Your reply is ready", messaging = text != null,
        revision = if (canReply) latest.alertRevision() else null)
}

internal fun alerts(tasks: List<Task>, messages: List<Message>, ongoing: Boolean): List<Alert> {
    val chats = messages.groupBy { it.botId }
    val open = messages.filter { it.pending && it.interaction?.open != false }.groupBy { it.botId }
    val cards = open.values.flatMap { it.newestRequests() }.mapNotNull { it.pendingAlert() }
    return (cards + tasks.mapNotNull { task ->
        if (!actionId.matches(task.id) || (task.botId != null && !actionId.matches(task.botId))) return@mapNotNull null
        val (channel, status) = when (task.status) {
            "done" -> DONE to "Finished"
            "failed", "error" -> ERRORS to "Needs review"
            "needs_you" -> NEEDS to "Needs your nod"
            "working" -> if (ongoing) ONGOING to "In progress" else return@mapNotNull null
            else -> return@mapNotNull null
        }
        // Include older copies and cards too broken to alert for. The task is still the same single request.
        if (channel == NEEDS && open[task.botId].orEmpty().any { it.id == task.questionMessageId || it.work?.kind == "task" && it.work.id == task.id })
            return@mapNotNull null
        val page = chats[task.botId].orEmpty()
        // messageId is often the *user's* request. Only a finishMessageId can authorize a follow-up.
        val finish = if (channel == DONE) page.singleOrNull { it.id == task.finishMessageId && it.role == "assistant" } else null
        val title = task.title.redacted().preview(100).ifBlank { null }
        val reply = finish?.let(page::replyPreview)
        val detail = (if (channel == ERRORS) plainFailure(task.result.ifBlank { task.headline }) else task.headline)
            .redacted().preview().ifBlank { null }
        val canReply = title != null && finish != null && finish.completionText() != null && page.canFollowUp(finish) &&
            task.result.exposesNothing && task.title.exposesNothing
        Alert("task:${task.id}:${task.status}", channel, task.id, task.botId, finish?.id,
            actions = if (canReply) listOf(AlertAction.Reply) else emptyList(),
            title = if (title == null) "Nod · $status" else "$status · $title",
            body = reply ?: detail ?: "Open Nod for details", messaging = reply != null,
            turn = finish?.turnId, revision = if (canReply) finish?.alertRevision(task) else null)
    }).distinctBy { it.key }
}

/** Only the just-ended owner turn can contribute a fallback. Never borrow a previous answer. */
internal fun Snapshot.terminalAlert(old: Home, current: Home): Alert? {
    if (old.thread != threadId || current.stopped || current.syncExpired) return null
    val bot = old.botId
    val page = alertPage(bot, messages)
    val sent = old.outgoing.map { it.id }.toSet() + old.accepted
    val candidates = old.turns + old.awaitingTurns + old.delegated.map { it.turnId } +
        page.filter { it.id in sent }.mapNotNull { it.turnId }
    val turn = turns.filter { it.botId == bot && it.id in candidates && it.owner }.maxByOrNull { it.createdAt }
    val last = page.lastOrNull { it.role == "assistant" && it.turnId in candidates && actionId.matches(it.id) }
    if (last?.pending == true) return last.pendingAlert()
    val changed = current.tasks.filter { task -> task.botId == bot && old.tasks.any { it.id == task.id && it.status == "working" } }
    val task = alerts(changed, page, false).firstOrNull { it.task != null }
    if (turn == null) return task
    if (turn.status == "failed") {
        val reason = last?.takeIf { it.turnId == turn.id && it.failure() != null }?.completionText()
        return task ?: Alert("error:${turn.id}", ERRORS, bot = bot, title = "Nod couldn’t finish",
            body = reason ?: "Open the chat to review or retry")
    }
    if (turn.status != "succeeded") return task
    completedReply(bot, page)?.takeIf { it.turn == turn.id }?.let { return it }
    if (last == null || last.turnId != turn.id) return task
    val text = page.replyPreview(last)
    return Alert("reply:${last.id}", DONE, bot = bot, message = last.id, turn = turn.id,
        body = text ?: "Your reply is ready", messaging = text != null)
}

internal fun List<Alert>.preferredAlerts(): List<Alert> = sortedByDescending {
    when {
        it.channel == NEEDS -> 4
        it.messaging && it.actions.isNotEmpty() -> 3
        it.messaging -> 2
        it.channel == ONGOING -> 0
        else -> 1
    }
}
