package io.github.ichiro786.nodandroid.screens

import androidx.compose.ui.test.*
import io.github.ichiro786.nodandroid.data.settings.Appearance
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chat and two secondary screens in each theme family: nothing may turn opaque behind the chrome. */
class ThemeShots : ScreenRig() {
    private fun tour(name: String, appearance: Appearance = Appearance(), dark: Boolean = false) {
        launch(appearance, dark)
        await("On it.")
        // Pull the timeline down so messages sit behind the composer and the navigation.
        rule.onNodeWithText("Booked for 9:30", substring = true, useUnmergedTree = true)
            .performTouchInput { swipe(center, center + Offset(0f, 420f), 500) }
        // History hides the pill. Wait for its idle reveal before testing the visible dock.
        pump({ "Navigation did not return after scrolling" }) {
            rule.onAllNodesWithContentDescription("Tasks").fetchSemanticsNodes().isNotEmpty()
        }
        shot("$name-chat"); seesThrough("$name-chat")
        rule.onNodeWithContentDescription("Tasks").performClick(); await("Brightline")
        rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(durationMillis = 400) }
        shot("$name-tasks")
        rule.onNodeWithContentDescription("Activity").performClick(); await("18.40")
        rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = centerY, endY = centerY - 500, durationMillis = 400) }
        shot("$name-activity")
    }

    /** Beside and between the floating controls the timeline must still show, never one flat colour. */
    private fun seesThrough(name: String) {
        val image = BitmapFactory.decodeFile("${System.getProperty("nod.screens")}/$name.png")
        val band = (image.height * 86 / 100 until image.height * 97 / 100).flatMap { y ->
            (0 until image.width step 3).filter { it < image.width / 6 || it > image.width * 5 / 6 }.map { x -> image.getPixel(x, y) }
        }
        val common = band.groupingBy { it }.eachCount().values.max()
        assertTrue("$name is a solid slab behind the navigation", common < band.size * 97 / 100)
    }

    @Test fun light() = tour("light")
    @Test fun dark() = tour("dark", dark = true)
    @Test fun amoled() = tour("amoled", Appearance(amoled = true), dark = true)
    @Test fun materialYou() = tour("you", Appearance(dynamicColor = true))
    @Test fun materialYouDark() = tour("you-dark", Appearance(dynamicColor = true), dark = true)
}
