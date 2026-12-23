package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.ui.theme.nodBackdrop
import io.github.ichiro786.nodandroid.ui.components.FloatingHeader
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ConversationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun recoveryUsesSafeDetailsAndModelAction() {
        val issue = replyIssue("quota exceeded, diagnostic-marker")
        var opened = false
        compose.setContent {
            NodTheme(Appearance(), dark = true) {
                RecoveryCard(issue, { opened = true }, {}, null)
            }
        }
        compose.onNodeWithText(issue.detail).assertDoesNotExist()
        compose.onNodeWithText("Details").performClick()
        compose.onNodeWithText(issue.detail).assertIsDisplayed()
        compose.onNodeWithText("diagnostic-marker", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Change model").performClick()
        compose.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun longPressShowsSelectedReactionAndDismissesOnToggle() {
        val message = Message("row", "user", "Check the forecast", reaction = "👍")
        var tapped = ""
        compose.setContent {
            NodTheme(Appearance(), dark = false) {
                var selected by remember { mutableStateOf(false) }
                MessageActions(message, selected, { selected = it }, {}, false, {}, {}, {}, emptyList(),
                    { tapped = it }) { Text(message.text) }
            }
        }
        compose.onNodeWithText(message.text).performTouchInput { longClick() }
        compose.onNodeWithText("Reply").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove 👍 reaction").assertIsOn().performClick()
        compose.onNodeWithText("Reply").assertDoesNotExist()
        compose.runOnIdle { assertEquals("👍", tapped) }
    }

    @Test fun offlineReadExplainsWhyThereIsNoProgress() {
        compose.setContent {
            NodTheme(Appearance(), dark = true) {
                CompositionLocalProvider(LocalConnection provides Connection.Offline) { WorkLoading() }
            }
        }
        compose.onNodeWithText("Reconnect to load this section.").assertIsDisplayed()
    }

    @Test fun darkBackgroundHasVisibleTonalDepth() {
        compose.setContent {
            NodTheme(Appearance(), dark = true) {
                Box(Modifier.size(180.dp).testTag("backdrop").nodBackdrop())
            }
        }
        val pixels = compose.onNodeWithTag("backdrop").captureToImage().toPixelMap()
        org.junit.Assert.assertNotEquals(pixels[pixels.width / 5, 2], pixels[pixels.width / 2, pixels.height / 2])
    }

    @Test fun stopIsUniqueAndClearsWithTheTurn() {
        var home by mutableStateOf(Home(Connection.Connected, turns = setOf("one")))
        compose.setContent {
            NodTheme(Appearance(animateAvatar = false), dark = false) {
                FloatingHeader(rememberHazeState(), home, {}, {}, { home = home.copy(turns = emptySet()) }, {}, {})
            }
        }
        compose.onAllNodesWithContentDescription("Stop reply").assertCountEquals(1)
        compose.onNodeWithContentDescription("Stop reply").performClick()
        compose.onNodeWithContentDescription("Stop reply").assertDoesNotExist()
        compose.onNodeWithText("Working").assertDoesNotExist()
    }
}
