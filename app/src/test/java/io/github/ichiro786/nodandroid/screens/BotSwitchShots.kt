package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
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
            await("Listening ·")
            lift()
            rule.onNodeWithContentDescription("Send voice message").performClick()
            pump { host.requests.any { it.first == "POST messages/audio" } }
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

    @Test fun dragOrderDrivesGentleSwipeAndWrap() {
        launch()
        rule.onNodeWithContentDescription("Open menu").performClick()
        settle()
        rule.onNodeWithText("Go to").assertDoesNotExist()
        rule.onNodeWithText("View all").performClick()
        settle()
        shot("drawer-order")
        rule.onNodeWithContentDescription("Reorder Scout").performTouchInput {
            swipe(center, center + Offset(0f, height * 1.35f), durationMillis = 420)
        }
        val ordered = listOf(uuid(52), uuid(51), uuid(53))
        pump { repository.drawer.value.botOrder == ordered }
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
