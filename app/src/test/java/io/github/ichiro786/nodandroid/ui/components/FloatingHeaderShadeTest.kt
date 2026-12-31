package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class FloatingHeaderShadeTest {
    @Test fun headerShadeStretchesFartherWithoutChangingLayoutPadding() {
        assertEquals(18.dp, HeaderFadePadding)
        assertEquals(144.dp, HeaderFadeEnd)
    }

    @Test fun headerShadeUsesSmoothMonotonicStops() {
        assertTrue("Expected multi-stop gradient", HeaderShadeStops.size >= 5)
        assertEquals(0f, HeaderShadeStops.first().first, 0.0001f)
        assertEquals(.94f, HeaderShadeStops.first().second, 0.0001f)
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

}
