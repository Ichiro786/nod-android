package io.github.ichiro786.nodandroid.data

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class PhoneAlertsTest {
    private val task = Task(optionUuid(1), "Weekly summary", "done", "", "")

    @Test fun transitionsUseSeparateKeysAndTitles() {
        val items = alerts(listOf(task, task), emptyList(), false)
        assertEquals("task:${task.id}:done", items.single().key)
        assertEquals("Finished · Weekly summary", items.single().title)
        assertTrue(items.single().actions.isEmpty())
        assertEquals(ERRORS, alerts(listOf(task.copy(status = "failed")), emptyList(), false).single().channel)
        assertTrue(alerts(listOf(task.copy(status = "working")), emptyList(), false).isEmpty())
    }

    @Test fun approvalDisappearsWhenResolved() {
        val a = Approval(approvalUuid, "pending", "private")
        val m = Message(messageUuid, "assistant", approval = a)
        assertEquals("approval:$approvalUuid", alerts(emptyList(), listOf(m), false).single().key)
        assertTrue(alerts(emptyList(), listOf(m.copy(approval = a.copy(state = "done"))), false).isEmpty())
    }

    private val question = Message(messageUuid, "assistant", "When?", botId = botUuid,
        answerChoices = Choices(listOf(Option(optionUuid(2), "Now"), Option(optionUuid(3), "Later")), false), answerChoicesPending = true)

    @Test fun questionsTargetTheirBotAndDisappearWhenClosed() {
        val item = alerts(emptyList(), listOf(question), false).single()
        assertEquals("question:$messageUuid", item.key)
        assertEquals(botUuid, item.bot)
        assertTrue(alerts(emptyList(), listOf(question.copy(interaction = Interaction(interactionUuid, "closed"))), false).isEmpty())
        assertTrue(alerts(emptyList(), listOf(question.copy(interaction = Interaction(interactionUuid, "open", validUntil = "2020-01-01T00:00:00Z"))), false).isEmpty())
    }

    @Test fun pendingListAndVisibilityOverrideStaleQuestionFlags() {
        val state = Snapshot("t", emptyList(), emptyList(), pendingAnswerChoiceMessageIds = listOf(messageUuid))
        val page = listOf(question.copy(answerChoicesPending = false), question.copy(id = "stale"), question.copy(botId = null))
        assertEquals(listOf(question), state.pendingCards(botUuid, page))
        assertTrue(state.copy(hiddenMessageIds = listOf(messageUuid)).pendingCards(botUuid, page).isEmpty())
    }

    @Test fun repliesRejectCommandsAndCredentials() {
        assertTrue("This evening".safeAlertReply())
        assertFalse("  /clear".safeAlertReply())
        assertFalse("One-time code 1234".safeAlertReply())
        assertFalse("123456".safeAlertReply())
    }

    @Test fun reviewRequiresExactCardTargetAndNoVerification() {
        val state = Snapshot("t", emptyList(), emptyList(), pendingAnswerChoiceMessageIds = listOf(messageUuid))
        fun Snapshot.review(item: Message = question) =
            reviewCard(botUuid, listOf(item), messageUuid, "question:$messageUuid", AlertAction.Reply)
        assertEquals(question, state.review())
        assertNull(state.review(question.copy(botId = "other")))
        assertNull(state.review(question.copy(id = "other")))
        assertNull(state.copy(pendingAnswerChoiceMessageIds = emptyList()).review())
        assertNull(state.copy(verificationRequests = listOf(Verification("turn"))).review())
        assertNull(state.reviewCard(botUuid, listOf(question), messageUuid, "question:$messageUuid", AlertAction.Approve))
        assertNull(state.reviewCard(botUuid, listOf(question), messageUuid, "question:other", AlertAction.Reply))
    }

    @Test fun actionsRequireSafeCompleteTargets() {
        val mail = Approval(approvalUuid, "pending", "Send email", "Gmail", "gmail",
            listOf(Field("To", "test@example.com")), "Hello")
        val message = Message(messageUuid, "assistant", approval = mail)
        assertEquals(listOf(AlertAction.Approve, AlertAction.Decline), message.alertActions())
        assertTrue(message.copy(approval = mail.copy(bodyCut = true)).alertActions().isEmpty())
        assertTrue(message.copy(approval = mail.copy(body = "Send payment")).alertActions().isEmpty())
        assertTrue(message.copy(interaction = Interaction(interactionUuid, "closed")).alertActions().isEmpty())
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
