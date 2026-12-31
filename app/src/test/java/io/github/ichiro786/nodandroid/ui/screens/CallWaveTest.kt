package io.github.ichiro786.nodandroid.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallWaveTest {
    @Test fun soundTravelsIntoAndOutOfTheRing() {
        assertEquals((8 downTo 0).toList(), (0..8).map { CallWave.age(it, speaking = false) })
        assertEquals((0..8).toList(), (0..8).map { CallWave.age(it, speaking = true) })
    }

    @Test fun barsAndRoundCapsStayInsideBothCanvases() {
        for (compact in listOf(true, false)) {
            val halfWidth = if (compact) 92f else 100f
            assertEquals(if (compact) 86f else 94f, CallWave.x(8, compact), 0f)
            for (i in 0..8) {
                assertTrue(CallWave.x(i, compact) + 1.5f <= halfWidth)
                assertTrue(CallWave.x(i, compact) - 1.5f > 23.9f + 9.5f / 2)
                assertEquals(1.5f, CallWave.halfHeight(i, 0f), 0f)
                assertEquals(1.5f, CallWave.halfHeight(i, -1f), 0f)
                assertTrue(CallWave.halfHeight(i, 2f) <= 48f)
            }
        }
        assertEquals(16.5f, CallWave.halfHeight(0, 1f), .001f)
        assertEquals(7.5f, CallWave.halfHeight(8, 1f), .001f)
    }

    @Test fun lineSplitsFromTheRingWithTwelveMillisecondStagger() {
        for (i in 0..8) {
            val start = i * 12f
            assertEquals(0f, CallWave.split(i, start / 316f), .001f)
            assertEquals(.5f, CallWave.split(i, (start + 110f) / 316f), .001f)
            assertEquals(1f, CallWave.split(i, (start + 220f) / 316f), .001f)
        }
    }
}
