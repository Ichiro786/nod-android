package io.github.ichiro786.nodandroid.screens

import io.github.ichiro786.nodandroid.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

class ComposerMorphTest {
    private fun state(call: Boolean = false, recording: Boolean = false, text: Boolean = false,
        files: Boolean = false, stop: Boolean = false, multi: Boolean = false, fits: Boolean = true,
        scale: Float = 1f) = composerMorph(call, recording, text, files, stop, multi, fits, scale)

    @Test fun runningTurnsYieldToQueuedSendsAndRecording() {
        assertEquals(BarState(BarAction.Live, true), state())
        assertEquals(BarState(BarAction.Stop, true), state(stop = true))
        assertEquals(BarState(BarAction.Send, true), state(stop = true, text = true))
        assertEquals(BarState(BarAction.Send, false), state(stop = true, files = true))
        assertEquals(BarState(BarAction.Confirm, false, true), state(recording = true, text = true, stop = true))
    }

    @Test fun callAlwaysKeepsEndReachable() {
        assertEquals(BarState(BarAction.EndCall, true), state(call = true, recording = true, stop = true))
        assertEquals(BarState(BarAction.EndCall, false), state(call = true, text = true, stop = true))
        assertEquals(BarState(BarAction.EndCall, false), state(call = true, files = true))
    }

    @Test fun widenedDraftDoesNotReinsertTheMicUntilItFitsTheNarrowSlot() {
        assertFalse(state(text = true, multi = true).mic)
        for (multi in listOf(true, false, false)) assertFalse(state(text = true, multi = multi, fits = false).mic)
        assertTrue(state(text = true).mic)
        assertFalse(state(text = true, scale = 1.5f).mic)
        assertTrue(state(scale = 2f).mic)
    }
}
