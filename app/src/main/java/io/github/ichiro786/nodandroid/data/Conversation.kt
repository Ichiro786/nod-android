package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*

internal data class ConversationInfo(
    val revision: String? = null,
    val recovery: String? = null,
    val resetEnabled: Boolean = false,
    val sleepNotice: Boolean = false,
    val planning: String? = null,
    val hidden: Int = 0,
    val configuration: JsonObject = JsonObject(emptyMap()),
)

internal fun Snapshot.conversation(bot: String?) = ConversationInfo(
    eventRevision, chatRecovery?.turnId?.takeIf { bot == null && wireUuid.matches(it) },
    bot == null && configuration["conversationResetEnabled"] == JsonPrimitive(true),
    sleepNotice && bot == null,
    if (planningTasks && bot == null) planningStep?.ifBlank { null } ?: "Planning tasks" else null,
    if (bot == null) hiddenMessageCount else 0, configuration,
)

internal enum class ConversationCommand(val path: String, val title: String, val detail: String) {
    Restart("conversation/restart-context", "Restart context", "Start a fresh model context for this failed turn. Messages stay in chat. Nothing is resent."),
    Reset("conversation/reset", "Reset conversation", "Stop work across chats and archive the current thread. This cannot be undone from your phone."),
    Forget("conversation/reset", "Reset and forget", "Also erase what Nod learned. This may happen even if the conversation reset fails. This cannot be undone."),
    StopAll("thread/stop", "Stop all work", "Ask Nod to stop running and queued work across all chats. This cannot undo actions already taken."),
    Sleep("sleep-notice", "Got it", "Mark this reminder as seen on your computer.");

    fun verify(response: JsonObject, thread: String) {
        check(response["ok"] == JsonPrimitive(true))
        if (this == Reset || this == Forget) check(response.text("threadId")?.let { it != thread && wireUuid.matches(it) } == true)
    }
}

internal fun Home.commandBody(command: ConversationCommand) = buildJsonObject {
    require(online && wireUuid.matches(thread))
    when (command) {
        ConversationCommand.Restart -> {
            require(botId == null)
            put("threadId", thread)
            put("turnId", requireNotNull(context.recovery?.takeIf(wireUuid::matches)))
        }
        ConversationCommand.Reset, ConversationCommand.Forget -> {
            require(botId == null && context.resetEnabled && outgoing.isEmpty() && submitting.isEmpty())
            put("threadId", thread)
            put("forget", command == ConversationCommand.Forget)
        }
        ConversationCommand.StopAll -> put("all", true)
        ConversationCommand.Sleep -> require(context.sleepNotice)
    }
}

internal val Message.quotedText get() = replyTo?.takeIf { it.isQuote && it.id == replyToMessageId }?.text
internal val Message.quotable get() = if (pending || computerOnly || unsupported || failure() != null || approval != null) "" else displayText ?: replyText
internal fun String.quoteRange(start: Int, end: Int): String? {
    val low = minOf(start, end)
    val high = maxOf(start, end)
    if (low < 0 || high > length || low == high || this[low].isLowSurrogate() || this[high - 1].isHighSurrogate()) return null
    return substring(low, high).trim().takeIf { it.length in 1..4000 }
}
internal fun Home.seen() = messages.lastOrNull { it.role == "assistant" && it.botId == botId && it.id !in hidden }?.id?.takeIf(wireUuid::matches)
internal fun Home.reference(id: String?, quote: String?): ReplyReference? {
    if (quote == null) return null
    val target = messages.single { it.id == id && it.botId == botId && it.id !in hidden && it.turnId !in verification }
    require(quote.length in 1..4000 && quote == quote.trim() && quote in target.quotable)
    return ReplyReference(target.id, target.role, quote, true)
}
