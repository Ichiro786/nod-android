package io.github.ichiro786.nodandroid.data

internal const val SearchPageSize = 20

internal val Message.searchPreview: String
    get() = displayText ?: snippet?.takeIf { it.isNotBlank() } ?: replyText

/** The search route returns a list, not a cursor. Also scan loaded history (including
 * the restored encrypted cache) so paging chat history can extend the results. */
internal fun Home.searchMatches(query: String, remote: List<Message>): List<Message> {
    val term = query.trim()
    if (term.isEmpty()) return emptyList()
    fun visible(message: Message) = message.botId == botId && message.id !in hidden &&
        message.turnId !in verification && !message.computerOnly && !message.unsupported
    val loaded = messages.asReversed().asSequence().filter(::visible)
        .filter { (it.displayText ?: it.replyText).contains(term, ignoreCase = true) }
    return (remote.asSequence().filter(::visible) + loaded).distinctBy { it.id }.toList()
}
