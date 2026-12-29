package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.components.dotHop
import io.github.ichiro786.nodandroid.ui.components.morphRect
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class BrowserAgentTest {
    private fun step(id: String, task: String? = null, background: Boolean = false, run: String? = null, tool: String? = null,
        site: String? = null, recent: List<ActivitySummary> = emptyList()) =
        Step(id, "2026-12-29T10:00:00Z", taskId = task, background = background, runId = run,
            doing = if (tool == null) "model" else "tool", tool = tool, site = site, recent = recent)

    @Test fun aRequestThatBecameATaskStillShowsAsAReply() {
        assertFalse(step("a", task = "t").foreground)
        assertTrue(step("a", task = "t").delegated)
        assertFalse(step("a", task = "t", background = true).delegated)
        assertFalse(step("a", task = "t", run = "r").delegated)
        val home = Home(connection = Connection.Connected, delegated = listOf(step("a", task = "t")))
        assertTrue(home.replying)
        assertFalse(home.copy(stopped = true).replying)
        assertFalse(home.copy(delegated = emptyList()).replying)
        assertEquals("Thinking", home.replyLabel())
    }

    @Test fun browserLabelsSplitFromTheirSite() {
        val live = agentAct("1", "Using Nod’s browser · example.com", null, now = true)!!
        assertEquals("Using Nod’s browser" to "example.com", live.label to live.site)
        assertEquals(ActKind.Browser, live.kind)
        assertEquals("Clicked", agentAct("2", "Nod’s browser: click", null)!!.label)
        assertEquals("Checked open tabs", agentAct("3", "Nod’s browser: tab list", null)!!.label)
        assertEquals("Used Nod’s browser", agentAct("4", "Nod’s browser: something new", null)!!.label)
        assertEquals("example.com", agentAct("5", "Nod’s browser: open", "example.com")!!.site)
    }

    @Test fun textThatIsNotASiteStaysInTheLabel() {
        val act = agentAct("1", "Tidied notes · part two", null)!!
        assertEquals("Tidied notes · part two", act.label)
        assertNull(act.site)
        assertNull(agentAct("2", "{\"raw\":true}", null))
        assertNull(agentAct("3", "Nod’s browser: open", "javascript:alert(1)")!!.site)
    }

    @Test fun actsPutWhatIsHappeningFirst() {
        val home = Home(connection = Connection.Connected, delegated = listOf(step("a", task = "t", tool = "Using Nod’s browser",
            site = "example.com", recent = listOf(ActivitySummary("9", "Nod’s browser: open", "example.com")))))
        assertEquals(listOf("now:a", "9"), home.agentActs().map { it.id })
        assertEquals("example.com", home.browsing?.site)
    }

    @Test fun onlyAHandoffGivesTheOwnerControl() {
        val running = CurrentBrowser("b", status = "running")
        assertEquals(BrowserControl.Idle, browserControl(null, null, false))
        assertEquals(BrowserControl.Nod, browserControl(running, null, true))
        assertEquals(BrowserControl.Offered, browserControl(running, "turn", false))
        assertEquals(BrowserControl.Owner, browserControl(running, "turn", true))
    }

    @Test fun foldingKeepsOrderAndNeverMergesAcrossAClick() {
        val folded = foldInputs(listOf(browserWheel(0, 5), browserWheel(0, 7), browserMouse("down", .5f, .5f), browserMouse("up", .5f, .5f),
            browserMouse("move", .1f, .1f), browserMouse("move", .2f, .2f), browserWheel(0, 1)))
        assertEquals(listOf(browserWheel(0, 12), browserMouse("down", .5f, .5f), browserMouse("up", .5f, .5f), browserMouse("move", .2f, .2f), browserWheel(0, 1)), folded)
        assertEquals(2, foldInputs(listOf(browserText("a"), browserText("b"))).size)
        assertThrows(IllegalArgumentException::class.java) { browserKey("Enter\n") }
        assertThrows(IllegalArgumentException::class.java) { browserMouse("down", Float.NaN, 0f) }
    }

    @Test fun dotsLeaveAndLandOnTheGround() {
        for (i in 0..2) {
            val hops = (0..1000).map { dotHop(it / 1000f, i) }
            assertTrue(hops.all { it in 0f..1f })
            assertTrue(hops.max() > .99f)
            assertTrue(hops.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < .02f })
            assertEquals(hops.first(), hops.last(), .001f)
        }
    }

    @Test fun theSheetStartsAsTheAvatarAndEndsAsThePanel() {
        val from = Rect(100f, 20f, 170f, 90f)
        val to = Rect(8f, 40f, 400f, 720f)
        assertEquals(from, morphRect(from, to, 0f))
        assertEquals(to, morphRect(from, to, 1f))
        assertTrue(morphRect(from, to, -.2f).let { it.width >= 0f && it.height >= 0f })
    }
}
