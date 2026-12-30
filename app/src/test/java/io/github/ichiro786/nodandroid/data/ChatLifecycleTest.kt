package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class ChatLifecycleTest {
    @Test fun backgroundLinkOnlyFollowsLiveOwnerReplies() {
        val chat = Home(connection = Connection.Connected)
        assertFalse(chat.syncReply)
        assertTrue(chat.copy(outgoing = listOf(Message("id", "user", "hello"))).syncReply)
        assertTrue(chat.copy(turns = setOf("live")).syncReply)
        assertTrue(chat.copy(connection = Connection.Offline, chatRun = ChatRun(RunPhase.Connecting)).syncReply)
        for (phase in listOf(RunPhase.Waiting, RunPhase.Done, RunPhase.Cancelled, RunPhase.Failed, RunPhase.TimedOut))
            assertFalse(chat.copy(chatRun = ChatRun(phase)).syncReply)
        assertFalse(chat.copy(connection = Connection.Unauthorized, turns = setOf("old")).syncReply)
    }

    @Test fun continueOnlyTargetsTheLatestAuthorizedFailureInAnIdleChat() {
        val failed = Message("failed", "assistant", retryable = true)
        val home = Home(connection = Connection.Connected, messages = listOf(failed))
        assertTrue(home.canContinue(failed))
        assertFalse(home.copy(messages = listOf(failed, Message("new", "user"))).canContinue(failed))
        assertFalse(home.copy(turns = setOf("busy")).canContinue(failed))
        assertFalse(home.copy(verification = setOf("payment")).canContinue(failed))
        assertFalse(home.copy(botId = "other").canContinue(failed))
        assertFalse(home.canContinue(failed.copy(retryable = false)))
    }

    @Test fun scheduleOnlyActivityNeverStartsWorkingInChat() {
        val step = Step("turn", "now", scheduleId = "schedule")
        assertFalse(Home().withActivity(listOf(step)).working)
    }

    @Test fun hiddenQuestionsCannotBeAnswered() {
        val question = Message("q", "assistant", answerChoicesPending = true)
        val home = Home(connection = Connection.Connected, hidden = setOf("q"))
        assertFalse(home.canAnswer(question))
    }

    @Test fun alertRepliesCannotBypassTheHostsCommandOrLengthChecks() {
        assertFalse("\uFEFF/clear".safeAlertReply())
        assertFalse("x".repeat(100_001).safeAlertReply())
    }
}
