package io.github.ichiro786.nodandroid.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.components.BotSwitch
import io.github.ichiro786.nodandroid.ui.components.ChatStatus
import io.github.ichiro786.nodandroid.ui.components.DrawerChat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BotSwitchShots : ScreenRig() {
    private val avatar = SemanticsMatcher("agent avatar") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == "See what Nod is doing"
    }

    @Test fun avatarCannotDisposeAnInFlightVoiceSend() {
        org.robolectric.Shadows.shadowOf(rule.activity.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val gate = java.util.concurrent.CountDownLatch(1)
        host.audioResponseGate = gate
        host.failing["messages/audio"] = 503
        launch()
        fun lift() = rule.onNode(avatar).performTouchInput {
            swipe(center, center - Offset(0f, height * .4f), durationMillis = 320)
        }
        try {
            rule.onNodeWithContentDescription("Record voice message").performClick()
            pump { rule.onAllNodesWithContentDescription("Send voice message").fetchSemanticsNodes().isNotEmpty() }
            lift()
            rule.onNodeWithContentDescription("Send voice message").performClick()
            pump({ "Voice never posted: " + rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
                .flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty() } }) {
                host.requests.any { it.first == "POST messages/audio" }
            }
            await("Transcribing and sending")
            lift()
            settle()
            assertNull(repository.home.value.botId)
        } finally {
            gate.countDown()
        }
        await("Voice message unconfirmed")
        lift()
        pump { repository.home.value.botId == uuid(51) }
    }

    @Test fun thresholdFeedbackPrecedesReleaseAndDoesNotCommitTheSwitch() {
        var signals = 0
        var selections = 0
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (hapticFeedbackType == HapticFeedbackType.GestureThresholdActivate) signals++
            }
        }
        val next = DrawerChat("a", "Scout", "S", "", ChatStatus.Idle, false, null)
        rule.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                Box(Modifier.size(80.dp).testTag("switch")) {
                    BotSwitch(next, motion = false, select = { selections++ }) { }
                }
            }
        }
        val node = rule.onNodeWithTag("switch")
        node.performTouchInput { down(center); moveBy(Offset(0f, -height * .18f)) }
        assertEquals(0, signals)
        node.performTouchInput { moveBy(Offset(0f, -height * .2f)) }
        assertEquals(1, signals)
        assertEquals(0, selections)
        node.performTouchInput { moveBy(Offset(0f, -height * .05f)); up() }
        assertEquals(1, signals)
        assertEquals(1, selections)
    }

    @Test fun lockedLiftIsNotATapButATapStillIs() {
        var taps = 0
        rule.setContent {
            Box(Modifier.size(80.dp).testTag("switch").clickable { taps++ }) {
                BotSwitch(null, motion = false, select = { fail("Nothing to switch to") }) { }
            }
        }
        val node = rule.onNodeWithTag("switch")
        node.performTouchInput { swipe(center, center - Offset(0f, height * .4f), durationMillis = 320) }
        rule.runOnIdle { assertEquals(0, taps) }
        node.performClick()
        rule.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun dragOrderDrivesGentleSwipeAndWrap() {
        launch()
        rule.onNodeWithContentDescription("Open menu").performClick()
        settle()
        rule.onNodeWithText("Go to").assertDoesNotExist()
        rule.onNodeWithText("View all").performClick()
        settle()
        shot("drawer-order")
        val handle = rule.onNodeWithContentDescription("Reorder Scout")
        fun centerY() = handle.fetchSemanticsNode().boundsInRoot.center.y
        val original = centerY()
        step(1)
        handle.performTouchInput {
            swipe(center, center + Offset(0f, height * 1.05f), durationMillis = 420)
        }
        step(2)
        val landing = centerY()
        val ordered = listOf(uuid(52), uuid(51), uuid(53))
        pump { repository.drawer.value.botOrder == ordered }
        assertTrue("Card should spring from the drop point into the new slot", original < landing && landing < centerY())
        pump { runBlocking { store.drawer() }?.botOrder == ordered }
        rule.onNodeWithText("Done").performClick()
        settle()
        rule.onNodeWithContentDescription("Close sidebar").performClick()
        settle()
        rule.onNode(avatar).performTouchInput {
            down(center); moveBy(Offset(0f, -height * .43f)); moveBy(Offset(0f, height * .4f)); up()
        }
        settle()
        assertNull(repository.home.value.botId)
        for (id in ordered + listOf(null)) {
            rule.onNode(avatar).performTouchInput { swipe(center, center - Offset(0f, height * .4f), durationMillis = 320) }
            pump { repository.home.value.botId == id && repository.home.value.online }
        }
        assertEquals(ordered, repository.drawer.value.botOrder)
    }
}
