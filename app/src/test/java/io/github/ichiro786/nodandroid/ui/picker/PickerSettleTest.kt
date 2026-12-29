package io.github.ichiro786.nodandroid.ui.picker

import org.junit.Assert.assertEquals
import org.junit.Test

class PickerSettleTest {
    private fun at(top: Float, velocity: Float = 0f) = settleAt(top, velocity, expanded = 100f, collapsed = 900f, closed = 2000f, fling = 1500f)

    @Test fun lettingGoSettlesNearby() {
        assertEquals(100f, at(300f)); assertEquals(900f, at(700f)); assertEquals(900f, at(1300f)); assertEquals(2000f, at(1700f))
    }

    @Test fun aFlingGoesOneStopItsWay() {
        assertEquals("down from open is half open, not gone", 900f, at(200f, 3000f))
        assertEquals(2000f, at(950f, 3000f))
        assertEquals(100f, at(850f, -3000f))
        assertEquals(900f, at(1500f, -3000f))
    }

    @Test fun aFlingPastTheEndStaysThere() {
        assertEquals(100f, at(100f, -3000f)); assertEquals(2000f, at(2000f, 3000f))
    }
}
