package io.github.ichiro786.nodandroid.data

import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import kotlinx.serialization.json.*

private fun fingerprint(value: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(
    MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray()))

// A same-ID edit, a new interaction or a different task revision must invalidate an old Reply button.
internal fun Message.alertRevision(task: Task? = null) = fingerprint(buildJsonArray {
    add(id); add(botId); add(turnId); add(text); add(revision)
    add(wire.encodeToJsonElement(approval)); add(wire.encodeToJsonElement(answerChoices))
    add(wire.encodeToJsonElement(interaction)); add(wire.encodeToJsonElement(work))
    add(speakerName); add(speakerBotId)
    task?.let { add(it.id); add(it.updatedAt); add(it.revision); add(it.title); add(it.result) }
}.toString())

/** The receiver reads routing ONLY from this pre-filled action, never from mutable extras or a URI. */
internal data class AlertTarget(
    val generation: String, val bot: String?, val message: String, val key: String,
    val action: AlertAction, val stamp: String,
) {
    val intentAction get() = "nod.review.v2/$generation/${bot ?: "main"}/$message/$key/${action.name}/$stamp"
    val task get() = key.takeIf { it.startsWith("task:") }?.removePrefix("task:")?.removeSuffix(":done")

    companion object {
        private val digest = Regex("[A-Za-z0-9_-]{43}")
        fun parse(raw: String?): AlertTarget? {
            if (raw == null || raw.length > 320) return null
            val parts = raw.split('/')
            if (parts.size != 7 || parts[0] != "nod.review.v2") return null
            val bot = parts[2].takeUnless { it == "main" }
            val message = parts[3]
            val key = parts[4]
            val action = AlertAction.entries.singleOrNull { it.name == parts[5] } ?: return null
            if (!actionId.matches(parts[1]) || bot?.matches(actionId) == false || !actionId.matches(message) ||
                !digest.matches(parts[6])) return null
            val target = AlertTarget(parts[1], bot, message, key, action, parts[6])
            val valid = if (action == AlertAction.Reply) {
                key == "question:$message" || key == "reply:$message" ||
                    (target.task?.matches(actionId) == true && key == "task:${target.task}:done")
            } else key.startsWith("approval:") && key.removePrefix("approval:").matches(actionId)
            return target.takeIf { valid }
        }
    }
}

internal fun Alert.target(state: Snapshot, session: String, action: AlertAction): AlertTarget? {
    if (action !in actions || message == null || revision == null || state.verificationRequests.isNotEmpty() ||
        !actionId.matches(state.threadId) || (bot != null && state.bots.count { it.id == bot } != 1)) return null
    val scope = buildJsonArray {
        add(state.threadId); add(if (bot == null) state.chatClearedAt else null); add(revision)
    }
    val target = AlertTarget(session, bot, message, key, action, fingerprint(scope.toString()))
    return AlertTarget.parse(target.intentAction)
}

internal data class AlertReview(val target: AlertTarget, val home: Home, val card: Message, val speaker: String) {
    fun request(text: String = ""): CardSubmission? {
        if (target.action != AlertAction.Reply) return home.approvalRequest(card, target.action == AlertAction.Approve)
        if (!text.safeAlertReply()) return null
        // One immutable key per posted target, so an ambiguous response never duplicates the reply.
        val clientId = UUID.nameUUIDFromBytes(target.intentAction.encodeToByteArray()).toString()
        if (target.key.startsWith("question:")) {
            // A tapped suggestion or the exact words select the real option instead of a written answer.
            val option = card.answerChoices?.takeIf { !it.multiple }?.options?.singleOrNull { it.caption.trim() == text.trim() }
            return if (option != null) home.choiceRequest(card, listOf(option.id), "", clientId)
                else home.choiceRequest(card, emptyList(), text, clientId)
        }
        if (!home.canQueue || home.refusesCode(text) || home.verification.isNotEmpty() || home.messages.lastOrNull() != card ||
            card.row != ChatRow.Reply || card.pending || card.answerChoices != null || card.interaction != null) return null
        val reply = text.trim()
        return CardSubmission("messages", home.payload(reply, clientId, card.id), reply)
    }
}

/** Recompute the exact authorized action from fresh paired-host data, including hidden and pending IDs. */
internal fun Snapshot.resolveAlert(target: AlertTarget, page: List<Message>, tasks: List<Task> = emptyList()): AlertReview? {
    if (verificationRequests.isNotEmpty() || !actionId.matches(threadId)) return null
    val bot = target.bot
    val visible = alertPage(bot, page)
    val card = visible.singleOrNull { it.id == target.message } ?: return null
    val alert = when {
        target.task != null -> {
            val task = tasks.singleOrNull { it.id == target.task && it.botId == bot && it.status == "done" } ?: return null
            alerts(listOf(task), visible, false).singleOrNull { it.task == task.id }
        }
        target.key.startsWith("reply:") -> completedReply(bot, page)
        else -> {
            if (reviewCard(bot, page, target.message, target.key, target.action) != card) return null
            alerts(emptyList(), listOf(card), false).singleOrNull()
        }
    } ?: return null
    if (alert.target(this, target.generation, target.action) != target) return null
    val home = Home(Connection.Connected, botId = bot, thread = threadId, cleared = chatClearedAt.takeIf { bot == null },
        messages = visible, hidden = hiddenMessageIds.toSet())
    if (card.pending && !home.currentCard(card)) return null
    val name = bots.singleOrNull { it.id == bot }?.name?.takeIf { it.length <= 80 && safeApprovalText(it) } ?: "Nod"
    return AlertReview(target, home, card, name)
}

internal suspend fun NodApi.loadAlert(target: AlertTarget): AlertReview {
    val state = get<Snapshot>("state")
    check(state.verificationRequests.isEmpty())
    val page = target.bot?.let { id ->
        require(actionId.matches(id) && state.bots.count { it.id == id } == 1)
        get<Page>("bots/$id/messages").messages
    } ?: state.messages
    val tasks = if (target.task != null) get<List<Task>>("tasks") else emptyList()
    return checkNotNull(state.resolveAlert(target, page, tasks))
}

internal suspend fun NodApi.submitAlert(
    target: AlertTarget, text: String = "", reviewed: Message? = null, current: () -> Boolean,
) {
    check(current())
    if (target.action == AlertAction.Reply) require(text.safeAlertReply() && pair.safeInput(text))
    else require(reviewed != null && text.isEmpty())
    val review = loadAlert(target)
    if (reviewed != null) check(review.card == reviewed)
    val request = checkNotNull(review.request(text))
    check(current() && pair.safeInput(request.body.toString()))
    request(request.path, request.body)
}
