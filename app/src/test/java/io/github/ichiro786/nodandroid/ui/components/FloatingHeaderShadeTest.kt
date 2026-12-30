package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class FloatingHeaderShadeTest {
    @Test fun headerShadeStretchesFartherWithoutChangingLayoutPadding() {
        assertEquals(18.dp, HeaderFadePadding)
        assertTrue("Expected extended shade tail, got $HeaderShadeTail", HeaderShadeTail > 24.dp)
        assertTrue("Expected total gradient span well past 18dp, got $HeaderShadeSpan", HeaderShadeSpan >= 72.dp)
    }

    @Test fun headerShadeUsesSmoothMonotonicStops() {
        assertTrue("Expected multi-stop gradient", HeaderShadeStops.size >= 5)
        assertEquals(0f, HeaderShadeStops.first().first, 0.0001f)
        assertEquals(1f, HeaderShadeStops.first().second, 0.0001f)
        assertEquals(1f, HeaderShadeStops.last().first, 0.0001f)
        assertEquals(0f, HeaderShadeStops.last().second, 0.0001f)

        for (i in 1 until HeaderShadeStops.size) {
            val (prevStop, prevAlpha) = HeaderShadeStops[i - 1]
            val (stop, alpha) = HeaderShadeStops[i]
            assertTrue("Stops must strictly increase: $prevStop -> $stop", stop > prevStop)
            assertTrue("Alphas must strictly decrease: $prevAlpha -> $alpha", alpha < prevAlpha)
            assertTrue("Single stop drop too harsh: ${prevAlpha - alpha}", prevAlpha - alpha <= 0.36f)
        }
    }

    @Test fun headerScrollBlurStaysOffWhenIdleOrDisabledAndNeverConsumesScroll() {
        val blur = HeaderScrollBlur().apply { density = 3f; enabled = false }
        assertEquals(0f, blur.intensity, 0f)
        assertEquals(Offset.Zero, blur.connection.onPostScroll(Offset(0f, -60f), Offset.Zero, NestedScrollSource.UserInput))
        assertEquals(0f, blur.intensity, 0f)

        blur.enabled = true
        // Sub-pixel jitter stays off.
        assertEquals(Offset.Zero, blur.connection.onPostScroll(Offset(0f, -0.5f), Offset.Zero, NestedScrollSource.UserInput))
        assertEquals(0f, blur.intensity, 0f)

        // Real scroll drives bounded blur intensity without consuming delta.
        assertEquals(Offset.Zero, blur.connection.onPostScroll(Offset(0f, -36f), Offset.Zero, NestedScrollSource.UserInput))
        assertTrue("Expected visible blur during scroll, got ${blur.intensity}", blur.intensity in 0.2f..1f)

        // After hold + decay steps, blur settles back to exact zero.
        repeat(20) { blur.stepDecay(32f) }
        assertEquals(0f, blur.intensity, 0f)
    }

    @Test fun headerScrollBlurCurvesAreBoundedAndPerfSafe() {
        assertTrue(HeaderBlurInputScale in 0.2f..0.5f)
        assertTrue(HeaderBlurMaxRadiusDp in 4f..14f)
        assertEquals(0f, scrollDeltaToBlurIntensity(0f, 3f), 0f)
        assertEquals(1f, scrollDeltaToBlurIntensity(500f, 3f), 0f)
        assertTrue(scrollDeltaToBlurIntensity(18f, 3f) in 0.4f..0.8f)

        assertEquals(0f, flingVelocityToBlurIntensity(100f, 3f), 0f)
        assertEquals(1f, flingVelocityToBlurIntensity(9000f, 3f), 0f)
        assertTrue(flingVelocityToBlurIntensity(2400f, 3f) in 0.5f..0.95f)
    }

    @Test fun headerScrollBlurFlingDoesNotConsumeVelocity() = kotlinx.coroutines.runBlocking {
        val blur = HeaderScrollBlur().apply { density = 3f; enabled = true }
        val consumed = blur.connection.onPreFling(Velocity(0f, -2400f))
        assertEquals(Velocity.Zero, consumed)
        assertTrue("Expected fling to boost blur intensity, got ${blur.intensity}", blur.intensity > 0.5f)
        blur.reset()
        assertEquals(0f, blur.intensity, 0f)
    }
}
