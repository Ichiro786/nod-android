package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.Event
import io.github.ichiro786.nodandroid.data.Message
import io.github.ichiro786.nodandroid.data.Streams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEntriesTest {
    private val user = Message("u1", "user", "Plan my day")

    @Test fun messageMenuOnlyUsesVisibleContent() {
        assertEquals("Visible", user.copy(displayText = "Visible").menuText())
        assertEquals("Answer", Message("a", "assistant", "Answer").menuText())
        assertEquals(null, user.copy(kind = "unknown").menuText())
        assertEquals(null, user.copy(displayText = "").menuText())
    }

    @Test fun finishedReplyKeepsItsStreamRowKey() {
        val streaming = Streams().append("th", Event("delta", threadId = "th", turnId = "t1", streamId = "s1", text = "Here is"))
        val during = chatEntries(listOf(user), streaming)
        val live = during.first()
        assertTrue(live.streaming)
        assertEquals("Here is", live.message.replyText)

        // The server persists the reply and the repository retires the stream in the same update.
        val reply = Message("m1", "assistant", "Here is your plan", turnId = "t1", streamId = "s1")
        val after = chatEntries(listOf(reply, user), streaming.retire(listOf("s1")))
        assertEquals(live.key, after.first().key)
        assertFalse(after.first().streaming)
        assertEquals(during.map { it.key }, after.map { it.key })
    }

    @Test fun streamAndItsSavedMessageNeverShareTwoRows() {
        val streaming = Streams().append("th", Event("delta", threadId = "th", turnId = "t1", streamId = "s1", text = "Here"))
        val reply = Message("m1", "assistant", "Here is your plan", turnId = "t1", streamId = "s1")
        val entries = chatEntries(listOf(reply, user), streaming)
        assertEquals(2, entries.size)
        assertEquals(entries.size, entries.map { it.key }.toSet().size)
        assertFalse(entries.any { it.streaming })
    }

    @Test fun keysStayUniqueWhenTheServerRepeatsAStreamId() {
        val a = Message("a", "assistant", "first", streamId = "s")
        val b = Message("b", "assistant", "second", streamId = "s")
        val keys = chatEntries(listOf(b, a, user), Streams()).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(streamKey("s"), keys.first())
    }

    @Test fun userAndUnstreamedMessagesKeepTheirIdKeysAcrossUpdates() {
        val outgoing = Message("local-1", "user", "Hi")
        val plain = Message("p", "assistant", "Done", streamId = "")
        val keys = chatEntries(listOf(plain, outgoing), Streams()).map { it.key }
        assertEquals(listOf("message:p", "message:local-1"), keys)
        // A user message never borrows a stream key.
        val odd = Message("x", "user", "Hi", streamId = "s9")
        assertEquals("message:x", chatEntries(listOf(odd), Streams()).single().key)
    }

    @Test fun liveStreamsComeFirstNewestFirst() {
        val streams = Streams()
            .append("th", Event("delta", threadId = "th", turnId = "t1", streamId = "s1", text = "one"))
            .append("th", Event("delta", threadId = "th", turnId = "t2", streamId = "s2", text = "two"))
        val entries = chatEntries(listOf(user), streams)
        assertEquals(listOf(streamKey("s2"), streamKey("s1"), "message:u1"), entries.map { it.key })
        assertTrue(entries.take(2).all { it.streaming && it.message.role == "assistant" })
    }
}
