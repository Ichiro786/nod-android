package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class LiveAlertTest {
    private val turn = Turn(optionUuid(8), "succeeded")
    private val reply = Message(messageUuid, "assistant", "The score is tied.", turnId = turn.id)
    private val state = Snapshot(optionUuid(9), listOf(reply), listOf(turn))
    private val old = Home(Connection.Connected, thread = state.threadId, turns = setOf(turn.id))
    private val current = old.copy(turns = emptySet())

    @Test fun previewDoesNotGrantAnAction() {
        val voice = reply.copy(audioCaption = "Voice note", displayText = "Visible words")
        val item = checkNotNull(state.completedReply(null, listOf(voice)))
        assertEquals("Visible words", item.body)
        assertTrue(item.messaging)
        assertTrue(item.actions.isEmpty())
        assertNull(voice.copy(displayText = "").completionText())
        assertEquals("Your code is ••••••", voice.copy(displayText = "Your code is 482913").completionText())
    }

    @Test fun previewsKeepTheMessageAndMaskOnlyTheSecret() {
        for (text in listOf("Standup moved to 2027-01-04 at 9:30", "Sign in to the app, then open the token page",
            "Order 48291355 shipped", "The code is ready", "Family time 👨‍👩‍👧", "Your code review on 2027-01-04 went well"))
            assertEquals(text, reply.copy(text = text).completionText())
        for ((text, secret) in listOf("The password is hunter2 for now" to "hunter2", "OTP 482 913 expires soon" to "482 913",
            "Use sk-abcdefgh12345678" to "abcdefgh", "token: abc123" to "abc123", "Verification: 48291355" to "48291355")) {
            val preview = checkNotNull(reply.copy(text = text).completionText())
            assertFalse(preview, preview.contains(secret))
            assertTrue(preview, preview.contains("••••••"))
            assertTrue(checkNotNull(state.completedReply(null, listOf(reply.copy(text = text)))).actions.isEmpty())
        }
    }

    @Test fun emptyTrailingRowUsesOnlyTheVisibleSameTurnAnswer() {
        val empty = reply.copy(id = optionUuid(5), text = "")
        val page = listOf(reply, empty)
        val item = checkNotNull(state.completedReply(null, page))
        assertEquals(reply.text, item.body)
        assertTrue(item.actions.isEmpty())
        assertNull(state.copy(hiddenMessageIds = listOf(reply.id)).alertPage(null, page).replyPreview(empty))
        assertNull(page.replyPreview(empty.copy(turnId = optionUuid(4))))
    }

    @Test fun richReplyWinsRegardlessOfTaskArrivalOrder() {
        val task = Task(optionUuid(1), "Report", "done", "", "", finishMessageId = reply.id)
        val item = checkNotNull(state.completedReply(null, state.messages))
        val generic = alerts(listOf(task), listOf(reply.copy(text = "")), false).single()
        assertTrue(item.keys.intersect(generic.keys).isNotEmpty())
        assertEquals(item, listOf(generic, item).preferredAlerts().first())
        assertEquals(item, listOf(item, generic).preferredAlerts().first())
    }

    @Test fun terminalStateIsScopedToTheActiveOwnerTurn() {
        assertEquals(reply.text, state.terminalAlert(old, current)?.body)
        assertNull(state.terminalAlert(old.copy(turns = setOf(optionUuid(3))), current))
        assertNull(state.terminalAlert(old, current.copy(stopped = true)))
        val failed = state.copy(messages = emptyList(), turns = listOf(turn.copy(status = "failed")))
        assertEquals(ERRORS, failed.terminalAlert(old, current)?.channel)
        val question = reply.copy(text = "When?", answerChoicesPending = true,
            answerChoices = Choices(listOf(Option(optionUuid(1), "Now"), Option(optionUuid(2), "Later")), false))
        val waiting = state.copy(messages = listOf(question), turns = listOf(turn.copy(status = "waiting")))
        val alert = checkNotNull(waiting.terminalAlert(old, current))
        assertEquals(NEEDS, alert.channel)
        assertTrue(alert.body.contains("When?"))
        assertEquals(listOf(AlertAction.Reply), alert.actions)
    }

    @Test fun phasesUseOrdinalsAndOnlyPublicStepLabels() {
        assertNull(RunPhase.Connecting.livePhaseInfo().stage)
        assertEquals(listOf(0, 1, 2), listOf(RunPhase.Thinking, RunPhase.Tool, RunPhase.Streaming).map { it.livePhaseInfo().stage })
        val working = old.copy(chatRun = ChatRun(RunPhase.Tool),
            current = listOf(Step(turn.id, "", doing = "tool", tool = "Searching the web", step = "Not public")))
        assertEquals("Searching the web", working.workingAlert(true).first.body)
        assertEquals("Working", working.workingAlert(false).first.body)
        assertNull(working.workingAlert(false).second)
        assertEquals("Answering", working.copy(chatRun = ChatRun(RunPhase.Streaming)).workingAlert(true).first.body)
    }
}
