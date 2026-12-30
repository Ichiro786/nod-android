package io.github.ichiro786.nodandroid.ui.components

import org.junit.Assert.*
import org.junit.Test

class VoiceMeterTest {
    @Test fun lateFramesDoNotShiftTheNextSampleBoundary() {
        val meter = VoiceMeter(true)
        meter.frame(1000) { 32767 }
        meter.frame(1080) { 0 }
        assertEquals(.75f, meter.level(), .001f)
        assertEquals(.25f, meter.level(1), .001f)
        meter.frame(1128) { 0 }
        assertEquals(1f, meter.level(1), .001f)
    }

    @Test fun stalledFrameExpiresOldHistoryAndDrainsOnlyOnce() {
        val meter = VoiceMeter(true)
        meter.frame(0) { 32767 }
        var reads = 0
        meter.frame(6432) { reads++; 32767 }
        assertEquals(1, reads)
        assertEquals(.5f, meter.level(), .001f)
        for (bar in 1 until VoiceMeter.MaxBars) assertEquals(0f, meter.level(bar), 0f)
    }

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
