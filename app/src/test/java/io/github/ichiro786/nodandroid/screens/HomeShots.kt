package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import org.junit.Assert.*
import org.junit.Test

class HomeShots : ScreenRig() {
    private fun activity() { rule.onNodeWithContentDescription("Activity").performClick(); await("18.40") }

    @Test fun railsLeadToTheirFullLists() {
        launch(); activity()
        for (title in listOf("Needs your nod", "Tasks", "Schedules", "Artifacts", "Latest"))
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(hasText(title))
        shot("activity-rails")
        // The full record sits behind View all, so the home never lists everything.
        rule.onAllNodesWithText("View all").onLast().performClick()
        await("Usage")
        assertTrue(rule.onAllNodesWithText("Schedules").fetchSemanticsNodes().isEmpty())
        shot("activity-history")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        rule.onNodeWithText("Latest").assertIsDisplayed()
    }

    @Test fun aRailCardOpensItsTask() {
        launch(); activity()
        rule.onNodeWithText("Chase the Brightline invoice").performClick()
        await("Started ")
        rule.onNodeWithContentDescription("Back").assertExists()
    }

    @Test fun nothingWaitingSaysSo() {
        host.overrides["tasks"] = "[]"
        launch(); activity()
        rule.onNodeWithText("Nothing needs your nod").assertExists()
        shot("activity-clear")
    }

    @Test fun drawerPinsAndSearches() {
        launch(); rule.onNodeWithContentDescription("Open menu").performClick(); settle()
        rule.onNodeWithText("Pinned").assertExists()
        rule.onNodeWithContentDescription("Pin Scout").performClick(); settle()
        assertEquals(listOf("", uuid(51)), repository.drawer.value.pinned)
        rule.onNodeWithContentDescription("Unpin Scout").assertExists()
        shot("drawer-pinned")
        rule.onNodeWithText("Search chats and tools").performTextInput("invoice"); settle()
        rule.onNodeWithText("Ledger").assertExists()
        rule.onNodeWithText("Scout").assertDoesNotExist()
        shot("drawer-search")
    }

    @Test fun drawerDark() {
        launch(Appearance(themeMode = ThemeMode.Dark, amoled = true), dark = true)
        rule.onNodeWithContentDescription("Open menu").performClick(); shot("drawer-amoled")
    }
}
