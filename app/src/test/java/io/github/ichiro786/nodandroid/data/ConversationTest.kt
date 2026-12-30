package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    private val thread = "00000000-0000-4000-8000-000000000123"
    private val turn = "00000000-0000-4000-8000-000000000001"
    private val home = Home(Connection.Connected, thread = thread, context = ConversationInfo(recovery = turn, resetEnabled = true))

    @Test fun recoveryNeedsCurrentTurnAndResetRequiresOptIn() {
        assertEquals(buildJsonObject { put("threadId", thread); put("turnId", turn) }, home.commandBody(ConversationCommand.Restart))
        assertEquals(JsonPrimitive(false), home.commandBody(ConversationCommand.Reset)["forget"])
        assertEquals(JsonPrimitive(true), home.commandBody(ConversationCommand.Forget)["forget"])
        assertEquals(setOf("all"), home.commandBody(ConversationCommand.StopAll).keys)
        for (command in listOf(ConversationCommand.Reset, ConversationCommand.Restart, ConversationCommand.Sleep)) {
            assertTrue(runCatching { home.copy(context = ConversationInfo()).commandBody(command) }.isFailure)
            assertTrue(runCatching { command.verify(JsonObject(emptyMap()), thread) }.isFailure)
        }
    }

    @Test fun quoteCannotCrossChatsOrSplitSurrogatePairs() {
        val text = "a😃b end"
        assertEquals("😃b", text.quoteRange(4, 1))
        assertNull(text.quoteRange(2, 4))
        assertNull("x".repeat(4001).quoteRange(0, 4001))
        val chat = home.copy(messages = listOf(Message(turn, "assistant", text)))
        assertEquals(turn, chat.seen())
        assertEquals("end", chat.reference(turn, "end")?.text)
        assertTrue(runCatching { chat.reference(turn, "invented") }.isFailure)
        assertTrue(runCatching { chat.copy(botId = "other").reference(turn, "end") }.isFailure)
    }

    @Test fun deferredMessageSurvivesCacheButCannotAnswerNewQuestion() {
        val next = Message("a", "user", "yes", afterTurn = true)
        val held = home.copy(held = setOf("a"), outgoing = listOf(next), turns = setOf(turn))
        assertTrue(held.release(home).second.isEmpty())
        assertEquals(next, wire.decodeFromString<Unsent>(wire.encodeToString(Unsent.serializer(), held.unsent().single())).message)
        assertEquals(listOf(next), held.copy(turns = emptySet()).release(home).second)
        for (status in listOf("waiting", "cancelled", "failed")) {
            val stopped = held.copy(turns = emptySet(), latestTurn = Turn(turn, status)).release(home)
            assertTrue(stopped.second.isEmpty())
            assertTrue("a" in stopped.first.failedSends)
        }
        assertTrue("a" in held.copy(turns = emptySet(), verification = setOf(turn)).release(home).first.failedSends)
    }

    @Test fun sseIncludesAllWebVisibleVariants() {
        val events = wire.decodeFromString<List<Event>>(javaClass.getResource("/events-0114.json")!!.readText())
        assertTrue(events.first().eventRevision != null)
        assertEquals(setOf("refresh", "activity", "trace", "chrome", "delta"), events.map { it.type }.toSet())
    }
}
