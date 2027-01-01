package io.github.ichiro786.nodandroid.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class DockModelTest {
    private fun DockModel.drag(dy: Int, distance: Int = 500) = scroll(dy.toFloat(), distance.toFloat(), 64f)

    @Test fun hysteresisAccumulatesOnlyInOneDirection() {
        val start = DockModel().drag(10).drag(6)
        assertEquals(0f, start.hide, 0f)
        val half = start.drag(32)
        assertEquals(.5f, half.hide, 0f)
        val jitter = half.drag(-20).drag(8).drag(-12).drag(-12)
        assertEquals(.5f, jitter.hide, 0f)
        assertEquals(.25f, jitter.drag(-16).hide, 0f)
        assertEquals(1f, jitter.drag(200).hide, 0f)
        assertEquals(0f, jitter.drag(-200).hide, 0f)
    }

    @Test fun bottomGuardOverridesHysteresisAndFling() {
        val back = DockModel().drag(200).drag(-4, 16)
        assertEquals(.25f, back.hide, 0f)
        assertEquals(.25f, back.settle(500f, 16f, 64f), 0f)
        assertEquals(DockModel(), back.drag(-16, 0))
        assertEquals(DockModel(), DockModel().drag(80, 0))
        assertEquals(back, back.drag(0))
    }

    @Test fun velocityWinsOnlyAboveThreshold() {
        val near = DockModel().drag(40)
        val far = near.drag(8)
        assertEquals(0f, near.settle(300f, 500f, 64f), 0f)
        assertEquals(1f, near.settle(301f, 500f, 64f), 0f)
        assertEquals(1f, far.settle(-300f, 500f, 64f), 0f)
        assertEquals(0f, far.settle(-301f, 500f, 64f), 0f)
    }

    @Test fun accessibilityFocusAndOtherTabsOverrideFreeze() {
        assertEquals(DockPolicy.Tracking, dockPolicy(true, false, false, false))
        assertEquals(DockPolicy.Frozen, dockPolicy(true, false, false, true))
        assertEquals(DockPolicy.Shown, dockPolicy(false, false, false, true))
        assertEquals(DockPolicy.Shown, dockPolicy(true, true, false, true))
        assertEquals(DockPolicy.Shown, dockPolicy(true, false, true, true))
    }
}
