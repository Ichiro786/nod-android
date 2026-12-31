package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*

internal enum class CallPhase { Idle, Connecting, Listening, Thinking, Speaking, Reconnecting, Ended, Failed }

/** One token per listening window, invalidated before sending, muting, or releasing resources. */
internal class CallModel {
    var token = 0L
        private set
    var muted = false
        private set
    var connected = false
        private set
    private var ready = false
    private var frame = false
    private var closed = false
    private var retries = 0

    fun accepts(id: Long) = id == token && !closed && !muted
    fun listen(): Long {
        ready = false
        frame = false
        return ++token
    }
    fun signal(id: Long, engine: Boolean = false, mic: Boolean = false): Boolean {
        if (!accepts(id)) return false
        ready = ready || engine
        frame = frame || mic
        if (ready && frame) connected = true
        return ready && frame
    }
    fun final(id: Long, text: String): String? {
        if (!accepts(id) || !ready || !frame || text.isBlank()) return null
        token++
        retries = 0
        return text.trim()
    }
    fun mute(value: Boolean) {
        muted = value
        if (value) token++
    }
    fun retry(): Long? = if (retries >= 3 || closed) null else (1000L shl retries++)
    fun end(): Boolean {
        if (closed) return false
        closed = true
        token++
        return true
    }
}

/** Fail closed even if speech arrives before the StateFlow observer sees a chat switch. */
internal class VoiceTarget(home: Home) {
    private val origin = home.origin
    private val thread = home.thread
    private val bot = home.botId
    private val cleared = home.cleared
    fun matches(home: Home) = home.origin == origin && home.thread == thread && home.botId == bot && home.cleared == cleared
}

internal data class SpokenReply(val text: String, val complete: Boolean)

/** Never select an answer by recency. Notifications, background tasks and typed turns can interleave. */
internal fun Home.spokenReply(id: String): SpokenReply? {
    val turn = messages.firstOrNull { it.role == "user" && it.id == id && it.botId == botId }?.turnId ?: return null
    if (turn in background || turn in verification || id in hidden) return null
    val saved = messages.lastOrNull { it.role == "assistant" && it.turnId == turn && it.botId == botId &&
        it.id !in hidden && !it.pending && it.row == ChatRow.Reply && it.approval == null && it.interaction == null }
    if (saved != null) return SpokenReply(saved.replyText, true)
    val stream = streams.active.values.singleOrNull { it.turn == turn } ?: return null
    return SpokenReply(stream.text, false)
}

internal val Home.pendingReview get() = messages.any { it.pending && it.id !in answered && it.id !in hidden }

/** Nod speaking, or still working on this call's turn, is not a silent caller. */
internal fun Home.holdsCall(phase: CallPhase, turn: String?) = phase == CallPhase.Speaking || turn != null && replying
