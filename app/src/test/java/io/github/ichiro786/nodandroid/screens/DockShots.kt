package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.ichiro786.nodandroid.data.settings.Appearance
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** Hold the gesture across frames to capture the real reversed chat, not a mock dock. */
class DockShots : ScreenRig() {
    @Test @Config(qualifiers = "w364dp-h800dp-420dpi")
    fun light() = history("light", dark = false)

    @Test @Config(qualifiers = "w320dp-h704dp-420dpi")
    fun narrowDark() = history("dark", dark = true)

    @Test @Config(qualifiers = "w364dp-h800dp-420dpi")
    fun amoled() = history("amoled", dark = true, oled = true)

    private fun history(theme: String, dark: Boolean, oled: Boolean = false) {
        host.messages = (1..24).map { Fixtures.user(it, "History entry $it", 25L - it) }
        launch(Appearance(amoled = oled), dark)
        await("History entry 24")
        shot("dock-$theme-shown")
        val nav = hasContentDescription("Tasks") and hasClickAction()
        rule.onNode(nav).assertExists()
        val root = rule.onRoot()
        val density = rule.activity.resources.displayMetrics.density
        step(1)
        root.performTouchInput {
            down(center)
            moveBy(Offset(0f, 56f * density), 64L)
        }
        step(4)
        captureScreenRoboImage("${System.getProperty("nod.screens")}/dock-$theme-partial.png")
        root.performTouchInput { moveBy(Offset(0f, 60f * density), 64L) }
        step(4)
        rule.onNode(nav).assertDoesNotExist()
        captureScreenRoboImage("${System.getProperty("nod.screens")}/dock-$theme-hidden.png")
        root.performTouchInput {
            repeat(8) { moveBy(Offset.Zero, 24L) }
            up()
        }
        step(35)
        // Take a visible item's root Y through idle reveal. No anchor movement is allowed.
        val marker = rule.onNodeWithText("History entry 21", useUnmergedTree = true)
        val before = marker.fetchSemanticsNode().boundsInRoot.top
        settle(2100)
        rule.onNode(nav).assertExists()
        assertEquals(before, marker.fetchSemanticsNode().boundsInRoot.top, 0f)
    }
}
