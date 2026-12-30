package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.inboxItems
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

    @Test fun inboxItemsResolveScheduleTitlesRunFlagsAndAvoidDuplicateTaskQuestions() {
        val home = Home(
            messages = listOf(
                Message("q1", "assistant", text = "Which slot?", answerChoices = Choices(listOf(Option("1", "Morning")), false), answerChoicesPending = true),
                Message("brief", "assistant", text = "Your brief", createdAt = "2026-12-15T08:00:00Z"),
                Message("named", "assistant", text = "Update", createdAt = "2026-12-15T09:00:00Z"),
                Message("fallback", "assistant", text = "Ping", createdAt = "2026-12-15T10:00:00Z"),
            ),
            tasks = listOf(
                Task("t1", "Duplicate question", "needs_you", "", "2026-12-15T07:00:00Z", questionMessageId = "q1"),
                Task("t2", "Unique blocker", "needs_you", "", "2026-12-15T07:05:00Z", question = "Approve date"),
            ),
            schedules = listOf(Schedule("sched-2", "Weekly digest", true)),
            runs = listOf(
                Run("sched-1", "succeeded", "2026-12-15T08:00:00Z", messageId = "brief"),
                Run("sched-2", "failed", "2026-12-15T09:00:00Z", messageId = "named", modelFailed = true),
                Run("sched-3", "succeeded", "2026-12-15T10:00:00Z", messageId = "fallback", title = "Evening summary", quiet = true),
            ),
            firstBriefIds = setOf("brief"),
        )
        val items = home.inboxItems()
        assertEquals(listOf("q1", "t2", "fallback", "named", "brief"), items.map { it.id })
        assertEquals("Evening summary", items[2].title)
        assertTrue(items[2].detail.contains("Quiet check"))
        assertEquals("Weekly digest", items[3].title)
        assertTrue(items[3].detail.contains("Model failed"))
        assertEquals("Morning brief", items[4].title)
    }
}
