package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import org.junit.Assert.*
import org.junit.Test

class HomeShots : ScreenRig() {
    private fun down(text: String) = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction())
        .onFirst().performScrollToNode(hasText(text, substring = true))
    private fun activity() { rule.onNodeWithContentDescription("Activity").performClick(); await("18.40") }

    @Test fun theLogComesFirstAndRailsLeadToTheirFullLists() {
        launch(); activity(); shot("activity-top")
        rule.onNodeWithText("Model spend this month").assertExists()
        for (title in listOf("Needs your nod", "Posted a reply in Slack #pricing", "Tasks", "Schedules", "Artifacts"))
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(hasText(title, substring = true))
        shot("activity-rails")
    }

    @Test fun aLineOfTheLogOpensItsReceipt() {
        launch(); activity(); down("Posted a reply")
        // Scrolling to a row stops with it under the header, where the avatar takes the tap.
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction()).onFirst()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, -400f) }
        settle()
        rule.onNodeWithText("Posted a reply in Slack #pricing").performClick()
        await("claude-sonnet · ${'$'}0.02"); shot("activity-receipt")
        rule.onNodeWithText("Show in chat").assertExists()
    }

    /** The purchase is the owner's own money: it says so and never sits in the cost column. */
    @Test fun aCardUseIsNotModelSpend() {
        launch(); activity(); rule.onNodeWithText("Card uses").performClick(); settle(); down("Card used at Lumen")
        rule.onNodeWithText("${'$'}86.40, your purchase", substring = true).assertExists()
        // The row can stop under the floating navigation, which would take the tap.
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction()).onFirst()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 400f) }
        settle()
        shot("activity-cards")
        rule.onNodeWithText("Card used at Lumen Lighting").performClick(); await("Not part of model spend")
    }

    @Test fun missingSpendIsSaidNotInvented() {
        host.overrides["trust"] = """{"entries":[]}"""
        launch(); rule.onNodeWithContentDescription("Activity").performClick()
        await("Spend unavailable from your Nod"); shot("activity-no-spend")
        for (invented in listOf("\$0.00", "18.40", "%")) rule.onNodeWithText(invented, substring = true).assertDoesNotExist()
        rule.onNodeWithText("Signed in to parksidedental.com").assertExists()
    }

    @Test fun aRailCardOpensItsTask() {
        launch(); activity()
        rule.onNodeWithText("Chase the Brightline invoice").performClick()
        await("Started ")
        rule.onNodeWithContentDescription("Back").assertExists()
    }

    @Test fun nothingWaitingSaysSo() {
        host.overrides["tasks"] = "[]"
        launch(); activity(); down("Nothing needs your nod"); shot("activity-clear")
    }

    @Test fun microphoneBecomesVoiceSendUntilCancelled() {
        org.robolectric.Shadows.shadowOf(rule.activity.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        launch(); await("On it.")
        rule.onNodeWithContentDescription("Record voice message").performClick()
        pump { rule.onAllNodesWithContentDescription("Send voice message").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Send voice message").assertHasClickAction()
        shot("voice-listening")
        rule.onNodeWithContentDescription("Cancel recording").performClick(); settle()
        rule.onNodeWithContentDescription("Record voice message").assertHasClickAction()
        rule.onNodeWithText("Message Nod").assertExists()
    }

    @Test fun longPressPlusKeepsTheNameInTheSheet() {
        launch(); await("On it.")
        rule.onNodeWithContentDescription("Attachments and chat options").performTouchInput { longClick() }
        await("Model and reasoning")
        await("Claude Sonnet")
        shot("chat-model-control")
    }

    @Test fun swipeOnComposerOpensModels() {
        launch(); await("On it."); settle()
        rule.onNodeWithContentDescription("Attachments and chat options").performTouchInput {
            swipe(center, center - androidx.compose.ui.geometry.Offset(0f, height * 1.2f), 280L)
        }
        await("Model and reasoning")
    }

    @Test fun drawerPinsAndSearches() {
        launch(); rule.onNodeWithContentDescription("Open menu").performClick(); settle()
        rule.onNodeWithText("Pinned").assertExists()
        rule.onNodeWithContentDescription("Pin Scout").performClick(); settle()
        assertEquals(listOf("", uuid(51)), repository.drawer.value.pinned)
        rule.onNodeWithContentDescription("Unpin Scout").assertExists()
        shot("drawer-pinned")
        rule.onNodeWithText("Search chats and bots").performTextInput("invoice"); settle()
        rule.onNodeWithText("Ledger").assertExists()
        rule.onNodeWithText("Scout").assertDoesNotExist()
        shot("drawer-search")
    }

    @Test fun sidebarFiltersAndPeeksWithoutOpeningAChat() {
        launch(); rule.onNodeWithContentDescription("Open menu").performClick(); settle()
        rule.onNodeWithContentDescription("Filter chats").performClick(); settle()
        rule.onNodeWithText("Pinned only").performClick(); settle()
        rule.onNodeWithContentDescription("Unpin Nod").assertExists()
        rule.onNodeWithContentDescription("Pin Scout").assertDoesNotExist()
        rule.onNodeWithContentDescription("Unpin Nod").onParent().performTouchInput { longClick() }
        await("Unpin chat"); shot("drawer-peek")
        rule.onNodeWithText("Open chat").assertHasClickAction()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle(); rule.onNodeWithContentDescription("Unpin Nod").assertExists()
    }

    @Test fun drawerDark() {
        launch(Appearance(themeMode = ThemeMode.Dark, amoled = true), dark = true)
        rule.onNodeWithContentDescription("Open menu").performClick(); shot("drawer-amoled")
    }
}
