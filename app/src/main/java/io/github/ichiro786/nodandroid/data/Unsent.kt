package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable

/**
 * A message the host hasn't confirmed, kept encrypted on this phone. It goes out under the id it was written with, so
 * one that did arrive before the connection dropped is recognised rather than sent twice.
 */
@Serializable
internal data class Unsent(val message: Message, val thread: String, val cleared: String?)

/** Written while the computer is away: kept in order and sent on reconnect. A phone that was never let in can't. */
internal val Home.canHold get() = !online && connection != Connection.Unauthorized && connection != Connection.Unpaired &&
    thread.isNotBlank() && outgoing.none { it.id !in failedSends && it.text.clearsChat() }

internal fun Home.unsent(): List<Unsent> = if (thread.isBlank()) emptyList()
    else outgoing.filter { it.id !in failedSends && !it.text.clearsChat() }.map { Unsent(it, thread, cleared) }

/** Puts [saved] back into the chat it was written in, waiting for the host. */
internal fun Home.restore(saved: List<Unsent>): Home {
    val mine = saved.map { it.message }.filter { it.botId == botId && outgoing.none { known -> known.id == it.id } && messages.none { known -> known.id == it.id } }
    return if (mine.isEmpty()) this else copy(outgoing = outgoing + mine, held = held + mine.map { it.id })
}

/** What to send now that the host answered: held messages, oldest first. One from a chat since cleared needs a look first. */
internal fun Home.release(before: Home): Pair<Home, List<Message>> {
    if (held.isEmpty()) return this to emptyList()
    val waiting = outgoing.filter { it.id in held }
    val same = before.thread == thread && before.cleared == cleared
    if (same && waiting.any { it.afterTurn }) {
        // Don't turn a queued follow-up into an answer to a newly arrived question.
        if (turns.isNotEmpty() || streaming || delegated.isNotEmpty()) return this to emptyList()
        if (verification.isNotEmpty() || messages.any { it.pending && it.id !in answered } || stopped || failedTurn != null ||
            latestTurn?.status in setOf("failed", "cancelled", "canceled", "waiting")) {
            return waiting.fold(copy(held = emptySet())) { home, it -> home.sendResult(it.id, "Review before sending. The run stopped or needs your answer.") } to emptyList()
        }
    }
    return if (same) copy(held = emptySet()) to waiting
    else waiting.fold(copy(held = emptySet())) { home, it -> home.sendResult(it.id, "This chat was cleared while you were away. Send it again if you still want it.") } to emptyList()
}
