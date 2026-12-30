package io.github.ichiro786.nodandroid.ui.components

import org.junit.Assert.*
import org.junit.Test

class VoiceMeterTest {
    @Test fun onePeakTravelsAcrossTheStripWithoutAnotherRead() {
        val meter = VoiceMeter(motion = true)
        meter.frame(0) { 32768 } // absolute value of Short.MIN_VALUE
        meter.frame(32) { error("sample drained twice") }
        assertEquals(.5f, meter.level(), .001f)
        meter.frame(64) { 0 }
        assertEquals(1f, meter.level(), .001f)
        meter.frame(128) { 0 }
        assertEquals(0f, meter.level(), .001f)
        assertEquals(1f, meter.level(1), .001f)
        repeat(VoiceMeter.MaxBars) { meter.frame(192 + it * 64L) { 0 } }
        for (bar in 0 until VoiceMeter.MaxBars) assertEquals(0f, meter.level(bar), .001f)
    }

    @Test fun reducedMotionNeverSamplesAndNewClipsStartQuiet() {
        val still = VoiceMeter(motion = false)
        val start = still.sweep
        still.frame(600) { error("animation disabled") }
        assertEquals(start, still.sweep, 0f)
        assertEquals(0f, still.level(), 0f)
        val next = VoiceMeter(motion = true)
        next.frame(600) { 0 }
        assertEquals(0f, next.level(), 0f)
        assertNotEquals(start, next.sweep)
    }
}
