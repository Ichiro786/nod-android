package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

/** The end of the owner's recording: Thinking for as long as anyone watched. */
class RunLifecycleTest : ScreenRig() {
    private fun start() {
        launch(); await("On it.")
        host.messages += Fixtures.user(30, "Hi", 0, ""","turnId":"${uuid(530)}"""")
        host.turns = "[${Fixtures.turn(530, "running", createdAt = java.time.Instant.now().toString())}]"
        host.emit("""{"type":"refresh"}""")
        pump { repository.home.value.phase == RunPhase.Thinking }
    }

    @Test fun aFinishedRunSettlesWithoutBeingTold() {
        start()
        // The host finishes and its refresh never arrives.
        host.turns = "[${Fixtures.turn(530, "failed")}]"
        host.messages += Fixtures.failed(31, Fixtures.accessDenied, 0, turn = 530)
        settle(9_000)
        pump { repository.home.value.phase == RunPhase.Failed }
        assertEquals(if (repository.home.value.needsYou) NodState.NeedsYou else NodState.Error, repository.home.value.state)
        assertFalse(repository.home.value.stoppable)
    }

    @Test fun aHungRunShowsOnlyDotsThenOffersAWayOut() {
        start()
        settle(12_000); shot("run-waiting")
        rule.onNodeWithContentDescription("Thinking", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Thinking").assertDoesNotExist()
        rule.onNodeWithText("waiting for the model", substring = true, ignoreCase = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("Running for", substring = true).assertDoesNotExist()
        settle(112_000)
        pump { repository.home.value.phase == RunPhase.TimedOut }
        shot("run-stalled")
        rule.onNodeWithText("No answer yet").assertExists()
        rule.onNodeWithText("Stop").performClick()
        pump { repository.home.value.phase == RunPhase.Cancelled }
        assertTrue(host.requests.any { it.first == "POST thread/stop" })
        settle(3_000)
        assertEquals("and stays stopped once the host has been read again", RunPhase.Cancelled, repository.home.value.phase)
    }

    @Test fun stoppingSettlesEvenWhenTheHostCannotBeTold() {
        start()
        host.failing["thread/stop"] = 500
        repository.stop()
        pump { repository.home.value.phase == RunPhase.Cancelled }
        assertFalse(repository.home.value.working)
        await("didn’t confirm the stop")
    }
}
