package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

/** Local-only. Never insert Gemini replies into the host ledger, retry graph, or seen receipts. */
@Serializable
internal data class LiveLine(val thread: String, val cleared: String?, val message: Message) {
    fun matches(home: Home) = thread == home.thread && cleared == home.cleared && message.botId == home.botId
}

internal fun Home.withLiveLines(lines: List<Pair<String, String>>): List<LiveLine> {
    val now = Instant.now().toString()
    return (liveLines + lines.map { (role, text) ->
        LiveLine(thread, cleared, Message("live:${UUID.randomUUID()}", role, text, createdAt = now, botId = botId))
    }).takeLast(100)
}

internal fun Home.displayMessages(): List<Message> {
    val local = liveLines.filter { it.matches(this) }.map { it.message }
    if (local.isEmpty()) return messages
    val rows = messages.toMutableList()
    for (line in local) {
        val time = Instant.parse(line.createdAt)
        val index = rows.indexOfLast { runCatching { Instant.parse(it.createdAt) <= time }.getOrDefault(true) }
        rows.add(index + 1, line)
    }
    return rows
}
