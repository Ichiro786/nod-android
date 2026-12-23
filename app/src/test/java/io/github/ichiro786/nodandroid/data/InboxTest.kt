package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class InboxTest {
    @Test fun keepsOnlyVisibleUnansweredRequestsAndDeliveredRunsFromThisChat() {
        val request = Message("a", "assistant", approval = Approval("x", "pending", "Private"))
        val home = Home(messages = listOf(request, request.copy(id = "b", botId = "other"),
            request.copy(id = "hidden"), request.copy(id = "answered"), Message("run", "assistant"),
            Message("plain", "assistant")), hidden = setOf("hidden"), answered = mapOf("answered" to "Yes"),
            runs = listOf(Run("schedule", "done", "now", messageId = "run")))
        assertEquals(listOf("a", "run"), home.inbox().map { it.id })
        assertTrue(home.copy(verification = setOf("payment"),
            messages = listOf(request.copy(turnId = "payment"))).inbox().isEmpty())
    }
}
