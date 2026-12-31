package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DockMetricsTest {
    @Test fun safeInsetsAndFixedAnchorThroughoutTravel() {
        for ((bars, nav, shown, hidden, travel) in listOf(
            listOf(0, 20, 84, 12, 72), listOf(24, 32, 96, 32, 64), listOf(48, 56, 120, 56, 64),
        )) {
            assertEquals(nav.dp, Dock.navBottom(bars.dp))
            assertEquals(shown.dp, Dock.barShown(bars.dp))
            assertEquals(hidden.dp, Dock.barHidden(bars.dp))
            assertEquals(travel.dp, Dock.travel(bars.dp))
            for (step in 0..8) {
                val h = step / 8f
                val reserved = Dock.barReserved(bars.dp, 0.dp)
                assertEquals(shown.dp, reserved)
                assertEquals(reserved - travel.dp * h, Dock.barDrawn(bars.dp, 0.dp, h))
                assertEquals(308.dp, Dock.barReserved(bars.dp, 300.dp))
                assertEquals(308.dp, Dock.barDrawn(bars.dp, 300.dp, h))
            }
        }
    }

    @Test fun imeTakesOverRatherThanAddingToNav() {
        assertEquals(96.dp, Dock.barReserved(24.dp, 60.dp))
        assertEquals(68.dp, Dock.barDrawn(24.dp, 60.dp, 1f))
        assertEquals(.5f, Dock.fade(0f, 60.dp), .001f)
        assertEquals(1f, Dock.fade(0f, 300.dp), .001f)
        assertEquals(1f, Dock.fade(.7f, 30.dp), .001f)
    }
}
