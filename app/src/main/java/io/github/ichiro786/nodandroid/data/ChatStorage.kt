package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable

/** Device storage only. There is deliberately no serialized Home, session, event or approval. */
@Serializable
internal data class SavedChat(
    val botId: String?,
    val thread: String,
    val cleared: String?,
    val rows: List<Message>,
    val drafts: List<Message>,
) {
    fun restore(origin: String, bots: List<Bot>, setup: PhoneSetup): Home {
        val outgoing = drafts.filter { it.botId == botId && it.role == "user" && !it.text.clearsChat() }
        return Home(Connection.Checking, origin, bots = bots, botId = botId, thread = thread, cleared = cleared,
            phoneSetup = setup, messages = rows.filter { it.botId == botId && it.cacheable() },
            outgoing = outgoing, failedSends = outgoing.map { it.id }.toSet(),
            failures = outgoing.associate { it.id to "Saved on this phone. Check chat before retrying." })
    }
}

@Serializable
internal data class ChatStorage(val bots: List<Bot>, val chats: List<SavedChat>)

private fun Message.cacheable() = !unsupported && approval == null && interaction == null && answerChoices == null &&
    choiceAnswer == null && presentation == null && issue == null && text.length <= 16_000

internal fun Home.forStorage(): SavedChat {
    val rows = messages.takeLast(40).filter {
        it.botId == botId && it.id !in hidden && it.turnId !in verification && it.id !in handoffs && it.cacheable()
    }.map { it.copy(replyTo = null, suggestions = null, snippet = null, retryable = false) }
    return SavedChat(botId, thread, cleared, rows, outgoing.filterNot { it.text.clearsChat() })
}

internal fun Home.canPostDraft(draft: Message) = online && draft.botId == botId && !refusesCode(draft.text) &&
    (draft.replyToMessageId == null || draft.replyToMessageId !in hidden) &&
    validMentions(draft.text, draft.mentions.orEmpty(), bots) == draft.mentions.orEmpty()
