package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.Message
import io.github.ichiro786.nodandroid.data.Streams
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform

/** How often a streaming reply re-renders its Markdown. */
internal const val StreamRenderMs = 100L

/**
 * Passes the first value at once, then at most one value per [periodMs]: the newest one, so the last value is
 * never dropped. Values in between are skipped.
 */
internal fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> = conflate().transform {
    emit(it)
    delay(periodMs)
}

/**
 * Everything in this chat, newest first. The host's order is final for what it has. A message still being sent is the
 * newest thing there is; one that failed stays at the time it was written, so an old failure never sits under today.
 */
internal fun timeline(saved: List<Message>, outgoing: List<Message>, failed: Set<String>, roots: Map<String, String> = emptyMap()): List<Message> {
    fun at(message: Message) = runCatching { java.time.Instant.parse(message.createdAt) }.getOrNull()
    val rows = saved.distinctBy { it.id }.toMutableList()
    val known = rows.mapTo(HashSet()) { it.id }
    for (message in outgoing.distinctBy { it.id }.filterNot { it.id in known }) {
        val written = at(message).takeIf { message.id in failed }
        val place = if (written == null) rows.size else rows.indexOfLast { row -> at(row)?.let { it <= written } == true } + 1
        rows.add(place, message)
    }
    // Newest attempt wins. Discarding a failed resend reveals the original again.
    return rows.asReversed().distinctBy { it.rowId(roots) }
}

private fun Message.rowId(roots: Map<String, String>) = if (role == "user") roots[id] ?: id else id

/** One row of the chat list. A [streaming] row is a reply still arriving, shown as an assistant message. */
internal data class ChatEntry(val key: String, val message: Message, val streaming: Boolean = false)

internal fun streamKey(streamId: String) = "reply:$streamId"

/**
 * Chat rows, newest first: live streams, then [messages] (already newest first).
 *
 * A persisted assistant reply takes its stream's key, so when streaming ends the same lazy row (and the same
 * composition path) carries on with the saved message: no removal, no re-add, no flash. Keys are unique even if
 * the server repeats a stream id or the stream has not been retired yet.
 */
internal fun chatEntries(messages: List<Message>, streams: Streams, roots: Map<String, String> = emptyMap()): List<ChatEntry> {
    val used = HashSet<String>()
    val rows = messages.map { message ->
        val stream = message.streamId?.takeIf { it.isNotBlank() && message.role == "assistant" }?.let(::streamKey)
        val key = stream?.takeIf { used.add(it) } ?: "message:${message.rowId(roots)}".also { used.add(it) }
        ChatEntry(key, message)
    }
    val live = streams.active.entries.toList().asReversed().mapNotNull { (id, stream) ->
        val key = streamKey(id)
        if (key in used) null
        else ChatEntry(key, Message(key, "assistant", stream.text, turnId = stream.turn, streamId = id), streaming = true)
    }
    return live + rows
}
