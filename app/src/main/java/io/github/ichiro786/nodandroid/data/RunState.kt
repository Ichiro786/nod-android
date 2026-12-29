package io.github.ichiro786.nodandroid.data

import java.time.Instant

/** Where this chat's own run is. One owner: [Home.nextRun]. Header, avatar, timeline, composer and badges read it. */
internal enum class RunPhase {
    Idle, Sending, Queued, Connecting, Thinking, Streaming, Tool, Waiting, Done, Failed, Cancelled, TimedOut;

    /** Something is still expected to happen without the owner. */
    val live get() = this in Sending..Tool
}

/**
 * How long a phase may go without any sign of progress before it counts as [RunPhase.TimedOut]. A run that moves
 * again afterwards simply carries on: the host is the truth, this only bounds what the phone claims.
 */
internal val RunPhase.limitMs get() = when (this) {
    RunPhase.Sending, RunPhase.Connecting -> 45_000L
    RunPhase.Streaming -> 60_000L
    RunPhase.Tool -> 600_000L
    else -> 120_000L
}

/**
 * [startedAt] and [movedAt] are elapsed realtime in ms. [mark] fingerprints the host's last sign of progress, and
 * [stalled] is the phase a timed-out run was stuck in.
 */
internal data class ChatRun(
    val phase: RunPhase = RunPhase.Idle, val startedAt: Long = 0, val movedAt: Long = 0, val mark: Int = 0,
    val stalled: RunPhase? = null, val turn: String? = null,
)

/** The phase the host's facts support right now, or null when nothing of this chat's own is running. */
internal fun Home.livePhase(): RunPhase? {
    // A lost link says nothing about the run, so one in flight waits for the reconnect rather than vanishing.
    if (connection == Connection.Offline) return RunPhase.Connecting.takeIf { chatRun?.let { it.phase.live || it.phase == RunPhase.TimedOut } == true }
    val step = current.firstOrNull()
    return when {
        streaming -> RunPhase.Streaming
        step != null -> when (step.doing) {
            "queued" -> RunPhase.Queued
            "model" -> RunPhase.Thinking
            else -> RunPhase.Tool
        }
        turns.isNotEmpty() -> if (latestTurn?.id in turns && latestTurn?.status == "queued") RunPhase.Queued else RunPhase.Thinking
        sending -> RunPhase.Sending
        accepted.isNotEmpty() -> RunPhase.Connecting
        else -> null
    }
}

/** How a run that is over ended, from the host's record of the latest owner turn. */
private fun Home.outcome(): RunPhase = when {
    stopped -> RunPhase.Cancelled
    verification.isNotEmpty() || latestTurn?.status == "waiting" -> RunPhase.Waiting
    outgoing.any { it.id in failedSends } || latestTurn?.status == "failed" -> RunPhase.Failed
    latestTurn?.status == "cancelled" -> RunPhase.Cancelled
    finished -> RunPhase.Done
    else -> RunPhase.Idle
}

private fun Home.progressMark(): Int {
    var mark = latestTurn?.status.hashCode()
    mark = 31 * mark + turns.hashCode()
    for (step in current) mark = 31 * mark + (step.turnId.hashCode() xor step.since.hashCode() xor step.step.hashCode() xor
        step.tool.hashCode() xor step.doing.hashCode() xor step.recent.size)
    for (stream in streams.active.values) mark = 31 * mark + stream.turn.hashCode() + stream.text.length
    return 31 * mark + accepted.size + outgoing.size + connection.ordinal
}

/**
 * The run after the current facts, at [now]. Every change to [Home] passes through here, so repeated, late or
 * out-of-order events can only restate a fact, never leave a phase behind: with nothing live the run settles, and
 * with no progress for [limitMs] it times out. [wall] places a turn that started before this app was opened.
 */
internal fun Home.nextRun(now: Long, wall: Long): ChatRun {
    val old = chatRun ?: ChatRun()
    val phase = livePhase() ?: return outcome().let { if (it == old.phase) old else ChatRun(it, old.startedAt, now, turn = latestTurn?.id) }
    val mark = progressMark()
    val turn = latestTurn?.id?.takeIf { it in turns }
    // A queued follow-up is a new run with its own clock.
    val same = (old.phase.live || old.phase == RunPhase.TimedOut) && (old.turn == null || turn == null || old.turn == turn)
    val began = turn?.let { latestTurn?.createdAt }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        ?.let { wall - it }?.takeIf { it in 0..86_400_000L }?.let { now - it }
    val started = if (same) old.startedAt else began ?: now
    val moved = if (same && old.mark == mark) old.movedAt else now
    val stuck = now - moved >= phase.limitMs
    return ChatRun(if (stuck) RunPhase.TimedOut else phase, started, moved, mark, phase.takeIf { stuck }, turn ?: old.turn.takeIf { same })
}

/** Nod's pose. A run that settled or timed out never keeps the avatar spinning. */
internal val Home.pose get() = when {
    !awake -> NodState.Asleep
    needsYou -> NodState.NeedsYou
    else -> when (phase) {
        RunPhase.Tool, RunPhase.Streaming -> NodState.Working
        RunPhase.Sending, RunPhase.Queued, RunPhase.Connecting, RunPhase.Thinking -> NodState.Thinking
        RunPhase.Done -> NodState.Done
        RunPhase.Failed, RunPhase.TimedOut -> NodState.Error
        // This chat is quiet, but Nod is still at work on a task.
        else -> if (tasks.any { it.status == "working" }) NodState.Working else NodState.Idle
    }
}

/** The run's own words, or the task's when the host moved this request into one. */
internal fun Home.replyLabel(elapsed: Long = 0): String =
    if (working) runLabel(elapsed) else delegated.firstOrNull()?.displayLabel ?: "Working"

/** What is happening, in the owner's words. [elapsed] escalates the copy as a wait drags on. */
internal fun Home.runLabel(elapsed: Long = 0): String = when (phase) {
    RunPhase.Sending -> "Sending"
    RunPhase.Queued -> if (elapsed < 20_000) "Queued" else "Waiting for its turn"
    RunPhase.Connecting -> if (online) "Waiting for your computer" else "Reconnecting"
    RunPhase.Thinking -> when {
        elapsed < 6_000 -> "Thinking"
        elapsed < 30_000 -> "Waiting for the model"
        elapsed < 75_000 -> "Still waiting for the model"
        else -> "The model is taking longer than usual"
    }
    RunPhase.Tool -> current.firstOrNull()?.displayLabel ?: "Working"
    RunPhase.Streaming -> current.firstOrNull()?.takeIf { it.doing == "tool" }?.displayLabel ?: "Writing"
    else -> "Working"
}

/** Why a run stopped being believable, for the timeline. */
internal fun ChatRun.stalledReason(): String = when (stalled) {
    RunPhase.Sending -> "Your message hasn’t reached your computer yet."
    RunPhase.Connecting -> "The connection to your computer dropped while this was running."
    RunPhase.Queued -> "This is still waiting behind other work on your computer."
    RunPhase.Tool -> "The current step hasn’t reported anything for 10 minutes."
    RunPhase.Streaming -> "The reply stopped arriving part way through."
    else -> "The model hasn’t answered for 2 minutes."
}

/** `0:12`, `12:04`, `1:02:09`. Null for the first seconds, when a clock would only add noise. */
internal fun elapsedLabel(ms: Long): String? {
    val seconds = ms / 1000
    if (seconds < 4) return null
    val clock = "%d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
}

/** Stopping settles the chat on this phone; the next snapshot corrects it if the host is still at it. */
internal fun Home.settleStop(failure: String?) = copy(
    submitting = submitting - "stop", stopped = true, turns = emptySet(), current = emptyList(), delegated = emptyList(), accepted = emptySet(),
    inactiveTurns = inactiveTurns + turns + current.map { it.turnId }, streams = streams.retire(streams.active.keys.toList()),
    failures = if (failure == null) failures - "stop" else failures + ("stop" to failure),
)

/**
 * The owner's message a stuck run belongs to. Null once a step ran: sending it again could repeat something Nod
 * already did.
 */
internal fun Home.restartable(): Message? = messages.lastOrNull { it.role == "user" }?.takeIf {
    phase == RunPhase.TimedOut && chatRun?.stalled != RunPhase.Tool && current.all { step -> step.recent.isEmpty() } &&
        it.replyToMessageId?.let { id -> messages.find { m -> m.id == id }?.let { m -> m.approval != null || m.answerChoices != null } ?: true } != true &&
        it.interaction == null && it.choiceAnswer == null && !it.unsupported && (it.text.isNotBlank() || it.attachments.isNotEmpty())
}
