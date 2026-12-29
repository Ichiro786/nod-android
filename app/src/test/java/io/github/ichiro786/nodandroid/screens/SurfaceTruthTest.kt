package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

/** The secondary screens never wait for nothing, and one decision is one decision wherever it is made. */
class SurfaceTruthTest : ScreenRig() {
    private fun settings() { rule.onNodeWithContentDescription("Open Settings").performClick(); await("Apps and channels") }

    @Test fun offlineScreensSayWhereTheirDataIs() {
        launch(); await("On it.")
        host.failing[".*"] = 530
        rule.runOnUiThread { repository.refresh() }
        await("Find it again")
        settings()
        rule.onNodeWithText("Browse files Nod created", substring = true).performScrollTo().performClick()
        await("This lives on your computer"); shot("offline-artifacts")
        rule.onAllNodes(hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate)).assertCountEquals(0)
    }

    @Test fun aBlockedConnectionNamesTheBlocker() {
        launch(); settings()
        rule.onNodeWithText("apps connected", substring = true).performClick(); await("Google Drive")
        host.failing["apps/.*/connect"] = 409
        host.failureText = "Google sign-in is not configured on this Nod."
        rule.onNodeWithText("Google Drive").performScrollTo().performClick(); settle()
        // The sheet's own button: tiles carry their app's name in the same node.
        rule.onNode(hasTextExactly("Connect") and hasClickAction()).performClick()
        await("Google sign-in is not configured on this Nod."); shot("apps-blocked")
    }

    @Test fun blockersAreNamedForEveryAnswer() {
        assertEquals("Add a client ID first.", connectBlocker(HttpFailure(400, "Add a client ID first.")))
        assertTrue(connectBlocker(HttpFailure(404))!!.contains("Update Nod"))
        assertTrue(connectBlocker(HttpFailure(503, "This request could not be completed."))!!.contains("isn’t set up on your computer"))
        assertTrue(connectBlocker(java.io.IOException("reset"))!!.contains("Nothing was connected"))
        assertNull(connectBlocker(IllegalStateException()))
    }

    /** Answered in chat, it leaves Activity and the badge; the host hears it once. */
    @Test fun aDecisionInChatIsGoneFromActivity() {
        host.messages = Fixtures.messages() + Fixtures.approval
        launch(); await("On it.")
        val before = repository.home.value.inboxCount()
        assertTrue("fixture has something waiting", before > 0)
        val asking = repository.home.value.messages.last { it.pending }
        rule.runOnUiThread { repository.approve(asking.id, true); repository.approve(asking.id, true) }
        pump { asking.id in repository.home.value.answered || repository.home.value.messages.none { it.id == asking.id && it.pending } }
        assertEquals(before - 1, repository.home.value.inboxCount())
        assertEquals(1, host.requests.count { it.first == "POST messages" && "approvalAnswer" in it.second })
        rule.onNodeWithContentDescription("Activity").performClick(); settle()
        rule.onNodeWithText(asking.approval!!.title).assertDoesNotExist()
    }
}

private fun Home.inboxCount() = inbox().count { it.pending }
