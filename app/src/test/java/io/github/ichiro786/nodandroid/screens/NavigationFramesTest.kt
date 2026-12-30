package io.github.ichiro786.nodandroid.screens

import androidx.activity.BackEventCompat
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.ichiro786.nodandroid.data.settings.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The owner's recording at 0:07 and 0:10: two destinations drawn on top of each other. */
@OptIn(ExperimentalTestApi::class)
class NavigationFramesTest : ScreenRig() {
    private val places = mapOf("Chat" to "Message Nod…", "Tasks" to "Renew the parking permit", "Trust" to "Tell it once.", "Activity" to "Export")

    private fun shown() = places.filterValues { text ->
        rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }.keys

    private fun tab(name: String) = rule.onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()

    private fun frame(name: String) = captureScreenRoboImage("${System.getProperty("nod.screens")}/$name.png")

    private fun back(progress: Float, start: Boolean = false) = rule.runOnUiThread {
        val event = BackEventCompat(progress * 800, 900f, progress, BackEventCompat.EDGE_LEFT)
        rule.activity.onBackPressedDispatcher.run { if (start) dispatchOnBackStarted(event) else dispatchOnBackProgressed(event) }
    }

    @Test fun aBackSwipeNeverShowsTwoDestinations() {
        launch(Appearance(amoled = true), dark = true); await("On it.")
        tab("Tasks"); await("Renew the parking")
        back(0f, start = true); step(3)
        for (progress in listOf(.15f, .4f, .8f)) {
            back(progress); step(3)
            frame("nav-back-${(progress * 100).toInt()}")
            assertEquals("at $progress", 1, shown().size)
        }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        step(4); frame("nav-back-commit"); assertTrue(shown().size <= 1)
        settle(); assertEquals(setOf("Chat"), shown())
    }

    @Test fun rapidTabsSettleOnTheLastOne() {
        launch(); await("On it.")
        for ((index, name) in listOf("Tasks", "Chat", "Trust", "Chat", "Tasks", "Activity", "Trust").withIndex()) {
            tab(name)
            repeat(5) {
                step(1 + index % 3)
                assertTrue("$name frame $it: ${shown()}", shown().size <= 1)
            }
            frame("nav-rapid-$index-$name")
        }
        settle()
        assertEquals(setOf("Trust"), shown())
    }

    @Test fun aCancelledBackSwipeStaysPut() {
        launch(); await("On it.")
        tab("Tasks"); await("Renew the parking")
        back(0f, start = true); step(2); back(.5f); step(2)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        settle()
        assertEquals(setOf("Tasks"), shown())
        tab("Chat"); settle()
        assertEquals(setOf("Chat"), shown())
    }

    @Test fun aTaskOpensOutOfItsRowAndFoldsBack() {
        launch(); await("On it.")
        tab("Tasks"); await("Renew the parking")
        rule.onAllNodesWithText("Book the dentist", substring = true).onFirst().performClick()
        for (at in 1..3) { step(3); frame("nav-task-$at") }
        settle(); shot("nav-task-open")
        rule.onNodeWithContentDescription("Back").performClick()
        step(4); frame("nav-task-fold"); settle()
        assertEquals(setOf("Tasks"), shown())
    }

    @Test fun settingsAndDrawerNeverMixWithChat() {
        launch(); await("On it.")
        rule.onNodeWithContentDescription("Open Settings").performClick()
        for (at in 1..4) { step(2); frame("nav-settings-$at"); assertTrue(shown().size <= 1) }
        settle(); assertTrue(shown().isEmpty())
        rule.onNodeWithContentDescription("Back").performClick()
        for (at in 1..3) { step(2); frame("nav-settings-back-$at") }
        settle(); assertEquals(setOf("Chat"), shown())
        rule.onNodeWithContentDescription("Open menu").performClick()
        for (at in 1..3) { step(4); frame("nav-drawer-$at") }
        settle()
    }

    /** Chat to each place and back, looking at frames on the way, in the two dark themes. */
    private fun everyWay(theme: String, appearance: Appearance) {
        launch(appearance, dark = true); await("On it.")
        for (name in listOf("Tasks", "Chat", "Trust", "Chat")) {
            tab(name)
            for (at in 1..3) { step(2); assertTrue("$theme $name $at: ${shown()}", shown().size <= 1); if (at == 2) frame("nav-$theme-$name") }
            settle(); assertEquals(setOf(name), shown())
        }
        fun composer() = rule.onAllNodesWithText("Message Nod…", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        val rest = composer()
        rule.onNodeWithContentDescription("Open Settings").performClick()
        for (at in 1..5) {
            step(1); assertTrue(shown().size <= 1); frame("nav-$theme-Settings-$at")
            // Chat keeps its place while it leaves. It used to drop under the navigation pill.
            composer()?.let { assertEquals("frame $at", rest!!, it, .5f) }
        }
        settle(); rule.onNodeWithContentDescription("Back").performClick()
        step(4); frame("nav-$theme-Settings-back"); settle(); assertEquals(setOf("Chat"), shown())
        rule.onNodeWithContentDescription("Open menu").performClick()
        step(6); frame("nav-$theme-drawer-open"); settle()
    }

    @Test fun everyWayInDark() = everyWay("dark", Appearance())
    @Test fun everyWayInAmoled() = everyWay("amoled", Appearance(amoled = true))
}
