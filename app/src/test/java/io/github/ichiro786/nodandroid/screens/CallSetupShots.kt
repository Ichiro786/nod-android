package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import org.junit.Test

class CallSetupShots : ScreenRig() {
    @Test fun liveOpensDisclosureBeforePermissionOrCapture() {
        host.messages = listOf(Fixtures.user(1, "Hello Nod", 1L))
        launch()
        await("Hello Nod")
        rule.onNodeWithContentDescription("Start voice call").performClick()
        await("Talk to Nod")
        rule.onNodeWithContentDescription("Keep going when locked").assertIsOff()
        rule.onNodeWithText("Continue").assertHasClickAction()
        rule.onNodeWithContentDescription("End call").assertDoesNotExist()
        shot("call-setup")
        rule.onNodeWithText("Add key").performClick()
        await("Call transcription")
        rule.onNodeWithText("Test connection").assertIsNotEnabled()
        shot("call-settings")
    }
}
