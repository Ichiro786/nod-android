package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class ChatStorageTest {
    private val plain = Message("m", "assistant", "Saved")
    private val draft = Message("d", "user", "Please check")

    @Test fun cachedRowsCannotAuthorizeActionsOrLeakProtectedContent() {
        val home = Home(thread = "t", verification = setOf("payment"), hidden = setOf("h"),
            handoffs = mapOf("browser" to "turn"),
            messages = listOf(plain, plain.copy(id = "h"), plain.copy(id = "browser"),
                plain.copy(id = "ask", answerChoices = Choices(emptyList(), false)),
                plain.copy(id = "error", streamId = "model-failure:a"),
                plain.copy(id = "blocked", turnId = "payment"), plain.copy(id = "other", botId = "b")),
            outgoing = listOf(draft, draft.copy(id = "danger", text = "/clear")))
        val restored = wire.decodeFromString<SavedChat>(
            wire.encodeToString(SavedChat.serializer(), home.forStorage())
        ).restore("origin", emptyList(), PhoneSetup.Done)
        assertEquals(listOf(plain), restored.messages)
        assertEquals(listOf(draft), restored.outgoing)
        assertTrue(draft.id in restored.failedSends)
        assertFalse(restored.working)
        assertFalse(restored.canSend)
    }

    @Test fun offlineNeedsKnownConversationAndRechecksBeforePosting() {
        val home = Home(Connection.Offline, thread = "t")
        assertTrue(home.canQueue)
        assertFalse(home.copy(verification = setOf("x")).canQueue)
        assertFalse(home.copy(connection = Connection.Unauthorized).canQueue)
        assertFalse(home.canPostDraft(draft))
        val online = home.copy(connection = Connection.Connected)
        assertTrue(online.canPostDraft(draft))
        assertFalse(online.canPostDraft(draft.copy(botId = "removed")))
        assertFalse(online.copy(hidden = setOf("gone")).canPostDraft(draft.copy(replyToMessageId = "gone")))
        assertFalse(online.copy(verification = setOf("x")).canPostDraft(draft.copy(text = "123")))
    }
}
