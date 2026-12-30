package io.github.ichiro786.nodandroid.data

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class RunStateTest {
    private val wall = 1_800_000_000_000L
    private fun at(ms: Long) = Instant.ofEpochMilli(wall + ms).toString()
    private val idle = Home(Connection.Connected, thread = "t")
    private fun Home.at(ms: Long) = copy(chatRun = nextRun(ms, wall + ms))
    private fun turn(status: String, id: String = "u", ms: Long = 0) = Turn(id, status, createdAt = at(ms))

    @Test fun aRunWalksThroughItsPhases() {
        var home = idle.copy(outgoing = listOf(Message("m", "user", "Hi"))).at(1_000)
        assertEquals(RunPhase.Sending, home.phase)
        home = home.copy(outgoing = emptyList(), accepted = setOf("m")).at(1_200)
        assertEquals(RunPhase.Connecting, home.phase)
        home = home.copy(accepted = emptySet(), turns = setOf("u"), latestTurn = turn("queued", ms = 1_300)).at(1_400)
        assertEquals(RunPhase.Queued, home.phase)
        home = home.copy(latestTurn = turn("running", ms = 1_300)).at(2_000)
        assertEquals(RunPhase.Thinking, home.phase)
        assertEquals("one clock for the whole run", 1_000L, home.chatRun?.startedAt)
        home = home.copy(current = listOf(Step("u", at(0), doing = "tool", tool = "Reading Pricing 2027"))).at(3_000)
        assertEquals(RunPhase.Tool, home.phase)
        assertEquals("Reading Pricing 2027", home.step)
        home = home.copy(current = emptyList(), streams = Streams().append("t", Event("delta", "t", "u", "s", text = "Here"))).at(4_000)
        assertEquals(RunPhase.Streaming, home.phase)
        home = home.copy(streams = Streams(), turns = emptySet(), latestTurn = turn("succeeded"), finished = true).at(5_000)
        assertEquals(RunPhase.Done, home.phase)
        assertEquals(RunPhase.Idle, home.copy(finished = false).at(8_000).phase)
    }

    @Test fun everyEndingIsTold() {
        val live = idle.copy(turns = setOf("u"), latestTurn = turn("running")).at(1_000)
        fun end(status: String) = live.copy(turns = emptySet(), latestTurn = turn(status)).at(2_000).phase
        assertEquals(RunPhase.Failed, end("failed"))
        assertEquals(RunPhase.Cancelled, end("cancelled"))
        assertEquals(RunPhase.Waiting, end("waiting"))
        assertEquals("an unknown ending never claims success", RunPhase.Idle, end("succeeded"))
        assertEquals(RunPhase.Cancelled, live.settleStop(null).at(2_000).phase)
        assertEquals(NodState.Idle, live.settleStop("Couldn’t reach").at(2_000).state)
    }

    @Test fun aSilentRunTimesOutAndCarriesOnIfItMoves() {
        val live = idle.copy(turns = setOf("u"), latestTurn = turn("running")).at(0)
        assertEquals(RunPhase.Thinking, live.at(119_000).phase)
        val stuck = live.at(120_000)
        assertEquals(RunPhase.TimedOut, stuck.phase)
        assertEquals(RunPhase.Thinking, stuck.chatRun?.stalled)
        assertEquals("the avatar rests on the failure pose", NodState.Error, stuck.state)
        assertTrue("and the host can still be stopped", stuck.stoppable)
        assertFalse(stuck.working)
        val moved = stuck.copy(current = listOf(Step("u", at(121_000), doing = "tool", tool = "Reading"))).at(121_000)
        assertEquals(RunPhase.Tool, moved.phase)
        assertEquals(0L, moved.chatRun?.startedAt)
    }

    @Test fun duplicateAndLateEventsChangeNothing() {
        val live = idle.copy(turns = setOf("u"), latestTurn = turn("running")).at(0)
        assertEquals(live.chatRun, live.at(1_000).chatRun?.copy(movedAt = 0))
        val done = live.copy(turns = emptySet(), latestTurn = turn("succeeded"), inactiveTurns = setOf("u"), finished = true).at(2_000)
        assertEquals(done.chatRun, done.at(2_500).chatRun)
        // Activity for a turn a snapshot already closed.
        val late = done.withActivity(listOf(Step("u", at(1_900), doing = "model"))).at(2_600)
        assertEquals(RunPhase.Done, late.phase)
    }

    @Test fun aDroppedLinkWaitsThenGivesUp() {
        val live = idle.copy(turns = setOf("u"), latestTurn = turn("running")).at(0)
        val lost = live.copy(connection = Connection.Offline, turns = emptySet()).at(1_000)
        assertEquals(RunPhase.Connecting, lost.phase)
        assertEquals("Reconnecting", lost.runLabel())
        assertEquals(RunPhase.TimedOut, lost.at(46_000).phase)
        assertEquals("nothing was running before", RunPhase.Idle, idle.copy(connection = Connection.Offline).at(0).phase)
    }

    @Test fun aRunFoundOnOpeningKeepsTheHostsClock() {
        val found = idle.copy(turns = setOf("u"), latestTurn = turn("running", ms = -90_000)).let { it.copy(chatRun = it.nextRun(500_000, wall)) }
        assertEquals(410_000L, found.chatRun?.startedAt)
        assertEquals("but gets its own time to answer", 500_000L, found.chatRun?.movedAt)
    }

    @Test fun replyDescriptionsStayStableUntilRecovery() {
        val live = idle.copy(turns = setOf("u"))
        assertEquals("Thinking", live.at(0).at(119_000).replyLabel())
        assertEquals("Queued", live.copy(latestTurn = turn("queued")).at(0).at(119_000).replyLabel())
    }

    @Test fun stalledClockFormatsMinutesAndHours() {
        assertNull(elapsedLabel(3_000))
        assertEquals("0:12", elapsedLabel(12_400))
        assertEquals("1:02:09", elapsedLabel(3_729_000))
    }

    @Test fun onlyAnUnstartedRequestIsOfferedAgain() {
        val stuck = idle.copy(messages = listOf(Message("m", "user", "Hi")), turns = setOf("u"), latestTurn = turn("running")).at(0).at(130_000)
        assertEquals("m", stuck.restartable()?.id)
        assertNull(stuck.copy(chatRun = stuck.chatRun?.copy(stalled = RunPhase.Tool)).restartable())
    }
}
