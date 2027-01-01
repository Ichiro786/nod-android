package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class RailsTest {
    private fun task(id: String, status: String, at: String, asked: String? = null) =
        Task(id, "Task $id", status, at, at, questionMessageId = asked)

    @Test fun tasksThatAreMovingComeBeforeFinishedOnes() {
        val tasks = listOf(task("done-old", "done", "2026-01-01T00:00:00Z"), task("ask", "needs_you", "2026-01-05T00:00:00Z"),
            task("done-new", "done", "2026-01-03T00:00:00Z"), task("busy", "working", "2026-01-02T00:00:00Z"))
        assertEquals(listOf("busy", "done-new", "done-old"), railTasks(tasks).map { it.id })
    }

    @Test fun schedulesFollowTheirNextRunWithPausedOnesLast() {
        val rows = listOf(Schedule("paused", "P", false, "2026-01-01T00:00:00Z"), Schedule("later", "L", true, "2026-01-09T00:00:00Z"),
            Schedule("soon", "S", true, "2026-01-02T00:00:00Z"), Schedule("never", "N", true))
        assertEquals(listOf("soon", "later", "never", "paused"), railSchedules(rows).map { it.id })
    }

    @Test fun aTaskIsNotListedTwiceWhenItsQuestionIsInTheChat() {
        val question = Message(messageUuid, "assistant", "Which day?", createdAt = "2026-01-01T00:00:00Z",
            answerChoices = Choices(listOf(Option(optionUuid(0), "Monday")), false), answerChoicesPending = true)
        val home = Home(Connection.Connected, messages = listOf(question),
            tasks = listOf(task("t1", "needs_you", "2026-01-01T00:00:00Z", asked = messageUuid), task("t2", "needs_you", "2026-01-01T00:00:00Z"),
                task("t3", "working", "2026-01-01T00:00:00Z")))
        assertEquals(listOf(messageUuid, "t2"), home.inboxItems().map { it.id })
        assertEquals("Which day?", home.inboxItems().first().title)
        assertTrue(home.inboxItems().all { it.pending })
        val broken = question.copy(answerChoices = Choices(emptyList(), false))
        assertEquals("Question for your computer", home.copy(messages = listOf(broken)).inboxItems().first().title)
    }

    @Test fun momentsStayShort() {
        val now = Instant.parse("2026-06-10T18:00:00Z")
        assertEquals("Yesterday", moment("2026-06-09T09:00:00Z", now, ZoneOffset.UTC))
        assertEquals("Jun 1", moment("2026-06-01T09:00:00Z", now, ZoneOffset.UTC))
        assertEquals("Jun 1, 2025", moment("2025-06-01T09:00:00Z", now, ZoneOffset.UTC))
        assertEquals("", moment("soon", now, ZoneOffset.UTC))
    }
}
