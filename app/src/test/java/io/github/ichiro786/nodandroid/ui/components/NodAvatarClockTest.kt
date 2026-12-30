package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.NodState
import org.junit.Assert.assertEquals
import org.junit.Test

class NodAvatarClockTest {
    @Test fun onlyMovingPosesKeepTheFrameClockRunning() {
        val moving = NodState.entries.filter { it.needsClock() }.toSet()
        assertEquals(setOf(NodState.Thinking, NodState.Working, NodState.Listening, NodState.Speaking, NodState.NeedsYou, NodState.Asleep), moving)
    }
}
