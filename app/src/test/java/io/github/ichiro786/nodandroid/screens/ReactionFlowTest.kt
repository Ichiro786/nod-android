package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Test

class ReactionFlowTest : ScreenRig() {
    private val parkside get() = rule.onNodeWithText("Parkside Dental has", substring = true, useUnmergedTree = true)
    private fun press() { parkside.performTouchInput { longClick() }; settle() }

    @Test fun reactingShowsAtOnceAndAFailureCanBeRetried() {
        host.overrides["tasks"] = "[]"
        host.failing["messages/.*/reaction"] = 500
        launch(); await("Parkside Dental has"); press()
        rule.onNodeWithContentDescription("React with 😂").performClick()
        await("Reaction not saved")
        rule.onNode(hasContentDescription("😂, You", substring = true)).assertExists()
        shot("reaction-failed")
        host.failing.clear()
        host.overrides["messages/${uuid(5)}/reaction"] = """{"ok":true,"reaction":"😂"}"""
        rule.onNodeWithText("Retry").performClick()
        pump({ "still pending: ${repository.home.value.reacting}" }) { repository.home.value.reacting.isEmpty() }
        assertEquals(2, host.requests.count { it.first.endsWith("/reaction") })
        assertTrue(host.requests.last { it.first.endsWith("/reaction") }.second.contains("😂"))
    }

    @Test fun backClosesThePopoutBeforeAnythingElse() {
        launch(); await("Parkside Dental has"); press()
        rule.onNodeWithText("Copy").assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        rule.onNodeWithText("Copy").assertDoesNotExist()
        parkside.assertExists()
        assertFalse(rule.activity.isFinishing)
    }

    @Test fun nothingIsOfferedThatTheHostCannotDo() {
        launch(); await("Parkside Dental has"); press()
        for (label in listOf("Edit", "Delete", "Edit message", "Delete message")) rule.onNodeWithText(label).assertDoesNotExist()
        for (label in listOf("Reply", "Select text", "Read aloud", "Mark unread", "Details")) rule.onNodeWithText(label).assertExists()
    }

    @Test fun liftsYourOwnMessageBesideItsBubble() {
        launch(); await("9:30 is perfect")
        rule.onNodeWithText("9:30 is perfect", substring = true, useUnmergedTree = true).performTouchInput { longClick() }
        shot("popout-mine")
    }
}
