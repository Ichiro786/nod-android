package io.github.ichiro786.nodandroid.screens

import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

class CallModelTest {
    @Test fun readyAndMicAreBothRequiredAndFinalIsConsumedOnce() {
        val call = CallModel()
        val id = call.listen()
        assertFalse(call.signal(id, engine = true))
        assertFalse(call.connected)
        assertNull(call.final(id, "premature"))
        assertTrue(call.signal(id, mic = true))
        assertTrue(call.connected)
        assertEquals("hello", call.final(id, " hello "))
        assertNull(call.final(id, "hello"))
        assertFalse(call.signal(id, true, true))
    }

    @Test fun focusMuteInvalidatesInputAndLateResultsAfterEndAreIgnored() {
        val call = CallModel()
        val first = call.listen()
        call.mute(true)
        assertFalse(call.accepts(first))
        call.mute(false)
        val next = call.listen()
        assertFalse(call.signal(first, true, true))
        assertFalse(call.signal(next, mic = true))
        assertTrue(call.signal(next, engine = true))
        assertTrue(call.end())
        assertFalse(call.end())
        assertNull(call.final(next, "stale"))
    }

    @Test fun aLateTranscriptCannotFollowASwitchOrClear() {
        val home = Home(thread = "a", origin = "https://nod.example.com")
        val call = VoiceTarget(home)
        assertTrue(call.matches(home))
        assertFalse(call.matches(home.copy(botId = "another")))
        assertFalse(call.matches(home.copy(thread = "another")))
        assertFalse(call.matches(home.copy(origin = "https://other.example.com")))
        assertFalse(call.matches(home.copy(cleared = "now")))
    }

    @Test fun boundedRetry() {
        val call = CallModel()
        assertEquals(listOf(1000L, 2000L, 4000L, null), List(4) { call.retry() })
    }

    @Test fun speakOnlyTheMatchingTurnAndNeverSensitiveOrBackgroundReplies() {
        val home = Home(messages = listOf(Message("user", "user", "hi", turnId = "one"),
            Message("a", "assistant", "answer", turnId = "one"),
            Message("b", "assistant", "unrelated", turnId = "two")))
        assertEquals(SpokenReply("answer", true), home.spokenReply("user"))
        assertNull(home.spokenReply("missing"))
        assertNull(home.copy(verification = setOf("one")).spokenReply("user"))
        assertNull(home.copy(background = setOf("one")).spokenReply("user"))
        assertNull(home.copy(hidden = setOf("a")).spokenReply("user"))
    }

    @Test fun aLongToolRunIsNotSilenceButAnUnansweredTurnIs() {
        val working = Home(chatRun = ChatRun(RunPhase.Tool))
        assertTrue(working.replying)
        assertTrue(working.holdsCall(CallPhase.Thinking, "turn"))
        assertFalse(working.holdsCall(CallPhase.Listening, null))
        assertFalse(Home().holdsCall(CallPhase.Thinking, "turn"))
        assertTrue(Home().holdsCall(CallPhase.Speaking, null))
    }
}
