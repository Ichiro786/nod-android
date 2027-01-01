package io.github.ichiro786.nodandroid.screens

import io.github.ichiro786.nodandroid.ui.screens.ModelLift
import io.github.ichiro786.nodandroid.ui.screens.modelsEnabled
import org.junit.Assert.*
import org.junit.Test

class ModelGestureTest {
    @Test fun rejectHorizontalDownAndMultilineText() {
        val lift = ModelLift()
        assertFalse(lift.claim(35f, -40f, false))
        assertFalse(lift.claim(0f, 60f, false))
        assertFalse(lift.claim(0f, -60f, true))
        assertTrue(lift.claim(0f, -60f, false))
    }

    @Test fun thresholdIsLatchedAndHapticOnlyFiresOnce() {
        val lift = ModelLift()
        assertFalse(lift.activate(39.99f, 0f))
        assertTrue(lift.activate(40f, 0f))
        assertFalse(lift.activate(10f, -100f))
        assertFalse(lift.activate(50f, 900f))
        assertTrue(lift.committed)
    }

    @Test fun flickNeedsBothMinimumDistanceAndUpwardSpeed() {
        val lift = ModelLift()
        assertFalse(lift.activate(19f, 1200f))
        assertFalse(lift.activate(20f, 599f))
        assertFalse(lift.activate(20f, -600f))
        assertTrue(lift.activate(20f, 600f))
    }

    @Test fun onlyIdleMainChatCanSwitch() {
        assertTrue(modelsEnabled(null, false, false))
        assertFalse(modelsEnabled("bot", false, false))
        assertFalse(modelsEnabled(null, true, false))
        assertFalse(modelsEnabled(null, false, true))
    }
}
