package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.NodState
import org.junit.Assert.*
import org.junit.Test

class NodLogoTest {
    @Test fun everyPoseHasADistinctAccessibleName() {
        assertEquals(9, NodState.entries.map { it.description }.toSet().size)
        assertEquals("needs you", NodState.NeedsYou.description)
    }

    @Test fun voiceOnlyOverridesWhileInUse() {
        val voice = VoicePose()
        voice.speaking = true
        assertEquals(NodState.Speaking, voice.over(NodState.Working))
        voice.recording = true
        assertEquals(NodState.Listening, voice.over(NodState.Working))
        voice.speaking = false
        voice.recording = false
        assertEquals(NodState.Error, voice.over(NodState.Error))
    }
}
