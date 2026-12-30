package io.github.ichiro786.nodandroid.data

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class PhoneAlertsTest {
    private val task = Task("id", "private", "done", "", "")

    @Test fun transitionsUseSeparateKeysWithoutContent() {
        val items = alerts(listOf(task, task), emptyList(), false)
        assertEquals(listOf(Alert("task:id:done", DONE, "id")), items)
        assertEquals(ERRORS, alerts(listOf(task.copy(status = "failed")), emptyList(), false).single().channel)
        assertTrue(alerts(listOf(task.copy(status = "working")), emptyList(), false).isEmpty())
    }

    @Test fun approvalDisappearsWhenResolved() {
        val a = Approval("a", "pending", "private")
        val m = Message("m", "assistant", approval = a)
        assertEquals("approval:a", alerts(emptyList(), listOf(m), false).single().key)
        assertTrue(alerts(emptyList(), listOf(m.copy(approval = a.copy(state = "done"))), false).isEmpty())
    }

    private val question = Message("q", "assistant", "When?", botId = "b",
        answerChoices = Choices(listOf(Option("now", "Now")), false), answerChoicesPending = true)

    @Test fun questionsTargetTheirBotAndDisappearWhenClosed() {
        val item = alerts(emptyList(), listOf(question), false).single()
        assertEquals("question:q", item.key)
        assertEquals("b", item.bot)
        assertTrue(alerts(emptyList(), listOf(question.copy(interaction = Interaction("i", "closed"))), false).isEmpty())
        assertTrue(alerts(emptyList(), listOf(question.copy(interaction = Interaction("i", "open", validUntil = "2020-01-01T00:00:00Z"))), false).isEmpty())
    }

    @Test fun pendingListAndVisibilityOverrideStaleQuestionFlags() {
        val state = Snapshot("t", emptyList(), emptyList(), pendingAnswerChoiceMessageIds = listOf("q"))
        val page = listOf(question.copy(answerChoicesPending = false), question.copy(id = "stale"), question.copy(botId = null))
        assertEquals(listOf(question), state.pendingCards("b", page))
        assertTrue(state.copy(hiddenMessageIds = listOf("q")).pendingCards("b", page).isEmpty())
    }

    @Test fun repliesRejectCommandsAndCredentials() {
        assertTrue("This evening".safeAlertReply())
        assertFalse("  /clear".safeAlertReply())
        assertFalse("One-time code 1234".safeAlertReply())
        assertFalse("123456".safeAlertReply())
    }

    @Test fun reviewRequiresExactCardTargetAndNoVerification() {
        val state = Snapshot("t", emptyList(), emptyList(), pendingAnswerChoiceMessageIds = listOf("q"))
        fun Snapshot.review(item: Message = question) =
            reviewCard("b", listOf(item), "q", "question:q", AlertAction.Reply)
        assertEquals(question, state.review())
        assertNull(state.review(question.copy(botId = "other")))
        assertNull(state.review(question.copy(id = "other")))
        assertNull(state.copy(pendingAnswerChoiceMessageIds = emptyList()).review())
        assertNull(state.copy(verificationRequests = listOf(Verification("turn"))).review())
        assertNull(state.reviewCard("b", listOf(question), "q", "question:q", AlertAction.Approve))
        assertNull(state.reviewCard("b", listOf(question), "q", "question:other", AlertAction.Reply))
    }

    @Test fun actionsRequireSafeCompleteTargets() {
        val mail = Approval("a", "pending", "Send email", "Gmail", "gmail",
            listOf(Field("To", "test@example.com")), "Hello")
        val message = Message("m", "assistant", approval = mail)
        assertEquals(listOf(AlertAction.Approve, AlertAction.Decline), message.alertActions())
        assertTrue(message.copy(approval = mail.copy(bodyCut = true)).alertActions().isEmpty())
        assertTrue(message.copy(approval = mail.copy(body = "Send payment")).alertActions().isEmpty())
        assertTrue(message.copy(interaction = Interaction("a", "closed")).alertActions().isEmpty())
        assertEquals(listOf(AlertAction.Reply), question.alertActions())
        assertTrue(question.copy(text = "Enter your password").alertActions().isEmpty())
        assertTrue(question.copy(role = "user").alertActions().isEmpty())
    }

    @Test fun overnightQuietHoursRespectZoneAndBoundary() {
        val p = PhonePreferences(timeZone = "Asia/Kolkata")
        assertTrue(p.quiet(Instant.parse("2026-12-19T16:30:00Z")))
        assertFalse(p.quiet(Instant.parse("2026-12-20T02:30:00Z")))
        assertFalse(p.copy(quietEnd = "22:00").quiet(Instant.parse("2026-12-19T16:30:00Z")))
    }
}
