package io.github.ichiro786.nodandroid.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NodMotionTest {
    @Test fun tabSwitchesFadeThroughBothWays() {
        assertEquals(NavMotion.FadeThrough, navMotion(fromTab = true, toTab = true, pop = false))
        assertEquals(NavMotion.FadeThrough, navMotion(fromTab = true, toTab = true, pop = true))
    }

    @Test fun subScreensSlideOnTheSharedAxis() {
        // Chat -> Settings, Trust -> Skills, Tasks -> task detail.
        assertEquals(NavMotion.Forward, navMotion(fromTab = true, toTab = false, pop = false))
        // Settings -> Models.
        assertEquals(NavMotion.Forward, navMotion(fromTab = false, toTab = false, pop = false))
        // Back from Skills to Trust, or from Models to Settings: predictive Back previews this.
        assertEquals(NavMotion.Backward, navMotion(fromTab = false, toTab = true, pop = true))
        assertEquals(NavMotion.Backward, navMotion(fromTab = false, toTab = false, pop = true))
    }

    @Test fun jumpingToATabFromASubScreenIsATabSwitch() {
        // Settings -> Trust or Artifacts -> Chat go through switchTab, not Back.
        assertEquals(NavMotion.FadeThrough, navMotion(fromTab = false, toTab = true, pop = false))
    }

    @Test fun openingATaskFromItsRowGrowsButBackStillSlides() {
        // Tasks -> task detail from a tapped row: container transform, approximated.
        assertEquals(NavMotion.Grow, navMotion(fromTab = true, toTab = false, pop = false, grows = true))
        // Back from the task is untouched, so predictive Back previews the same slide as before.
        assertEquals(NavMotion.Backward, navMotion(fromTab = false, toTab = true, pop = true, grows = true))
        // Growing never overrides a tab switch.
        assertEquals(NavMotion.FadeThrough, navMotion(fromTab = true, toTab = true, pop = false, grows = true))
        assertEquals(NavMotion.FadeThrough, navMotion(fromTab = false, toTab = true, pop = false, grows = true))
        // Without a row to grow from it is the usual shared-axis slide.
        assertEquals(NavMotion.Forward, navMotion(fromTab = true, toTab = false, pop = false, grows = false))
    }

    @Test fun growOriginIsTheRowCentreAsAFractionOfTheScreen() {
        assertEquals(TransformOrigin(0.5f, 0.25f), growOrigin(Offset(200f, 200f), IntSize(400, 800)))
        assertEquals(TransformOrigin(0.25f, 0.75f), growOrigin(Offset(100f, 600f), IntSize(400, 800)))
    }

    @Test fun growOriginStaysOnScreenAndFallsBackToTheCentre() {
        // A row partly scrolled past an edge still grows from inside the screen.
        assertEquals(TransformOrigin(0f, 1f), growOrigin(Offset(-40f, 900f), IntSize(400, 800)))
        // Not laid out yet: the middle, like a plain fade-through.
        assertEquals(TransformOrigin.Center, growOrigin(Offset(10f, 10f), IntSize(0, 0)))
        assertEquals(TransformOrigin.Center, growOrigin(Offset(10f, 10f), IntSize(400, 0)))
    }

    @Test fun growingStartsSmallerThanFadeThroughAndKeepsItsTiming() {
        assertTrue(GrowScale in 0.8f..0.9f)
        // Same motion-system durations as fade-through: no new, slower crossfade.
        assertEquals(210, FadeInMillis)
    }

    @Test fun fadeThroughNeverDrawsTwoScreensAtOnce() {
        // The incoming screen starts after the outgoing one is gone, in about 300 ms total.
        assertEquals(300, FadeOutMillis + FadeInMillis)
        assertTrue(FadeOutMillis < FadeInMillis)
    }

    @Test fun headerClearanceIsFixed() {
        assertEquals(86.dp, headerClearance(settingsChrome = false))
        assertEquals(68.dp, headerClearance(settingsChrome = true))
        assertEquals(84.dp, navClearance(pillNav = true))
        assertEquals(16.dp, navClearance(pillNav = false))
    }

    @Test fun contentSitsOnTheKeyboardOnlyWhenItIsTaller() {
        assertEquals(108.dp, contentBottom(bars = 24.dp, chrome = 84.dp, ime = 0.dp))
        assertEquals(108.dp, contentBottom(bars = 24.dp, chrome = 84.dp, ime = 60.dp))
        assertEquals(320.dp, contentBottom(bars = 24.dp, chrome = 84.dp, ime = 320.dp))
    }

    @Test fun chromePaddingAddsChromeToBarsAndFollowsTheKeyboard() {
        val bars = PaddingValues(start = 4.dp, top = 30.dp, end = 6.dp, bottom = 24.dp)
        val closed = ChromePadding(bars, PaddingValues(0.dp), top = 86.dp, bottom = 84.dp, side = 16.dp)
        assertEquals(20.dp, closed.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(22.dp, closed.calculateRightPadding(LayoutDirection.Ltr))
        assertEquals(116.dp, closed.calculateTopPadding())
        assertEquals(108.dp, closed.calculateBottomPadding())

        val open = closed.copy(ime = PaddingValues(bottom = 300.dp))
        assertEquals(116.dp, open.calculateTopPadding())
        assertEquals(300.dp, open.calculateBottomPadding())
    }

    @Test fun belowPaddingReplacesOnlyTheTop() {
        val base = ChromePadding(PaddingValues(bottom = 24.dp), PaddingValues(bottom = 300.dp), 86.dp, 84.dp, 16.dp)
        val body = BelowPadding(base, top = 12.dp)
        assertEquals(12.dp, body.calculateTopPadding())
        assertEquals(300.dp, body.calculateBottomPadding())
        assertEquals(16.dp, body.calculateLeftPadding(LayoutDirection.Rtl))
    }
}
