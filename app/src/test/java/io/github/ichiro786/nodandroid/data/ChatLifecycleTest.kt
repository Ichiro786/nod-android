package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.chatEntries
import io.github.ichiro786.nodandroid.ui.screens.timeline
import org.junit.Assert.*
import org.junit.Test

class ChatLifecycleTest {
    @Test fun savedRetryUsesFreshHostKeyButOneStableOwnerBubble() {
        val original = Message("same", "user", "hello")
        val home = Home(connection = Connection.Connected, messages = listOf(original))
        val target = checkNotNull(home.retryTarget(original))
        val id = checkNotNull(home.deliveryId(null))
        assertNotEquals(target.id, id)
        assertNull(home.deliveryId(original.id))
        assertEquals("\"$id\"", home.payload(target.text, id, null)["clientMessageId"].toString())
        val attempt = original.copy(id = id)
        val pending = home.copy(outgoing = listOf(attempt), retryRoots = home.rootsAfterSend(id, target.id))
        assertNull(pending.retryTarget(original))
        assertNull(home.retryTarget(original.copy(id = "other")))
        fun Home.row() = chatEntries(timeline(messages, outgoing, failedSends, retryRoots), streams, retryRoots).single()
        val failed = pending.sendResult(id, "offline")
        assertEquals(id, failed.deliveryId(id))
        assertEquals(attempt, failed.row().message)
        assertEquals(original, failed.copy(outgoing = emptyList()).row().message)
        val saved = pending.sendResult(id, null)
        assertEquals(listOf(original, attempt), saved.messages)
        assertEquals(home.row().key, saved.row().key)
        assertEquals(attempt, saved.row().message)
        val again = saved.copy(messages = saved.messages + attempt.copy(id = "third"), retryRoots = saved.rootsAfterSend("third", id))
        assertEquals(home.row().key, again.row().key)
        assertEquals("third", again.row().message.id)
    }

    @Test fun backgroundLinkOnlyFollowsLiveOwnerReplies() {
        val chat = Home(connection = Connection.Connected)
        assertFalse(chat.syncReply)
        assertTrue(chat.copy(outgoing = listOf(Message("id", "user", "hello"))).syncReply)
        assertTrue(chat.copy(turns = setOf("live")).syncReply)
        assertTrue(chat.copy(connection = Connection.Offline, chatRun = ChatRun(RunPhase.Connecting)).syncReply)
        for (phase in listOf(RunPhase.Waiting, RunPhase.Done, RunPhase.Cancelled, RunPhase.Failed))
            assertFalse(chat.copy(chatRun = ChatRun(phase)).syncReply)
        val quiet = chat.copy(connection = Connection.Offline, chatRun = ChatRun(RunPhase.TimedOut))
        assertTrue(quiet.syncReply)
        assertFalse(quiet.copy(syncExpired = true).syncReply)
        assertFalse(chat.copy(connection = Connection.Unauthorized, turns = setOf("old")).syncReply)
    }

    @Test fun delegatedReplySurvivesActivityGapAndReconnectUntilSnapshot() {
        val busy = Home(connection = Connection.Connected).withActivity(listOf(Step("a", "now", taskId = "task")))
        val offline = busy.withActivity(emptyList()).copy(connection = Connection.Offline)
        assertTrue(offline.syncReply)
        assertTrue(offline.justSucceeded(listOf(Turn("a", "succeeded"))))
        assertFalse(offline.justSucceeded(listOf(Turn("a", "failed"))))
        assertFalse(offline.justSucceeded(listOf(Turn("other", "succeeded"))))
        assertFalse(offline.settleStop(null).syncReply)
        assertFalse(offline.copy(awaitingTurns = emptySet()).syncReply)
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
