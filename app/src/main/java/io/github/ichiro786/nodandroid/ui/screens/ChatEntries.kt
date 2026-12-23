package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.Message
import io.github.ichiro786.nodandroid.data.Streams
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform

/** How often a streaming reply re-renders its Markdown. */
internal const val StreamRenderMs = 32L

/**
 * Passes the first value at once, then at most one value per [periodMs]: the newest one, so the last value is
 * never dropped. Values in between are skipped.
 */
internal fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> = conflate().transform {
    emit(it)
    delay(periodMs)
}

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
internal fun chatEntries(messages: List<Message>, streams: Streams): List<ChatEntry> {
    val used = HashSet<String>()
    val rows = messages.map { message ->
        val stream = message.streamId?.takeIf { it.isNotBlank() && message.role == "assistant" }?.let(::streamKey)
        val key = stream?.takeIf { used.add(it) } ?: "message:${message.id}".also { used.add(it) }
        ChatEntry(key, message)
    }
    val live = streams.active.entries.toList().asReversed().mapNotNull { (id, stream) ->
        val key = streamKey(id)
        if (key in used) null
        else ChatEntry(key, Message(key, "assistant", stream.text, turnId = stream.turn, streamId = id), streaming = true)
    }
    return live + rows
}

/** Reveal a burst over a few frames. Replacements and large backlogs catch up immediately. */
internal fun revealNext(shown: String, target: String): String {
    val pending = target.length - shown.length
    if (pending !in 2..160 || !target.startsWith(shown)) return target
    var end = shown.length + (pending + 2) / 3
    if (target[end].isLowSurrogate()) end++
    return target.substring(0, end)
}
