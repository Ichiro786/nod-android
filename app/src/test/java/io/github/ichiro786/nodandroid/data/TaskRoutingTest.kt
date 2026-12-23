package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class TaskRoutingTest {
    private val task = Task("t", "Book", "needs_you", "", "", botId = "bot", messageId = "start",
        questionMessageId = "question", delegation = Delegation("start", "Travel"))

    @Test fun mainChatIncludesDelegatedWorkButNotPrivateBotTasks() {
        assertTrue(task.visibleIn(null))
        assertTrue(task.visibleIn("bot"))
        assertFalse(task.visibleIn("other"))
        assertFalse(task.copy(delegation = null).visibleIn(null))
    }

    @Test fun useTheConversationOwningTheTargetMessage() {
        assertEquals("bot" to "question", task.chatTarget())
        assertEquals(null to "start", task.copy(questionMessageId = null).chatTarget())
        assertEquals("bot" to "result", task.copy(status = "done", finishMessageId = "result").chatTarget())
        assertNull(task.copy(questionMessageId = null, messageId = null).chatTarget())
    }
}
