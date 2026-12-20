package io.github.ichiro786.nodandroid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What screens see while a reply streams: [Home.withoutReplyText] must not change on a delta to an open stream. */
class ReplyStateTest {
    private fun delta(text: String, turn: String = "t1", stream: String = "s1") =
        Event("delta", threadId = "th", turnId = turn, streamId = stream, text = text)

    private val home = Home(connection = Connection.Connected, thread = "th", turns = setOf("t1"))

    @Test fun aDeltaToAnOpenStreamLeavesTheScreenStateEqual() {
        val first = home.copy(streams = Streams().append("th", delta("Here")))
        val next = first.copy(streams = first.streams.append("th", delta(" is your plan")))
        assertNotEquals(first, next)
        assertEquals(first.withoutReplyText(), next.withoutReplyText())
        assertEquals(mapOf("s1" to "Here is your plan"), next.streams.texts())
    }

    @Test fun aNewOrRetiredStreamChangesTheScreenState() {
        val one = home.copy(streams = Streams().append("th", delta("Here")))
        val two = one.copy(streams = one.streams.append("th", delta("Also", turn = "t2", stream = "s2")))
        assertNotEquals(one.withoutReplyText(), two.withoutReplyText())
        val retired = one.copy(streams = one.streams.retire(listOf("s1")))
        assertNotEquals(one.withoutReplyText(), retired.withoutReplyText())
    }

    @Test fun chatTruthStillHoldsWithoutTheText() {
        val streaming = home.copy(streams = Streams().append("th", delta("Hel"))).withoutReplyText()
        assertTrue(streaming.streaming)
        assertTrue(streaming.working)
        assertEquals(false, streaming.canSend)
        assertEquals(streaming.state, home.copy(streams = Streams().append("th", delta("Hel"))).state)
        // Background streams stay background.
        val background = home.copy(background = setOf("t1"), turns = emptySet(),
            streams = Streams().append("th", delta("Brief"))).withoutReplyText()
        assertEquals(false, background.streaming)
    }

    @Test fun noStreamsMeansNoCopy() {
        assertSame(home, home.withoutReplyText())
        assertEquals(emptyMap<String, String>(), Streams().texts())
    }

    @Test fun strippedStreamsStillRejectAStrayTurn() {
        val shape = Streams().append("th", delta("Here")).withoutText()
        assertEquals("t1", shape.active.getValue("s1").turn)
        assertEquals("", shape.active.getValue("s1").text)
        assertSame(shape, shape.withoutText())
    }
}
