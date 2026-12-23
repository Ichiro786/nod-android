package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class OutboxTest {
    private val first = Message("a", "user", "First")
    private val second = Message("b", "user", "Next")
    private val home = Home(connection = Connection.Connected, outgoing = listOf(first, second))

    @Test fun textCanQueueWhileAnEarlierMessageIsSubmitting() {
        assertTrue(home.canQueue)
        assertFalse(home.copy(connection = Connection.Offline).canQueue)
        assertFalse(home.copy(outgoing = listOf(first.copy(text = "/clear"))).canQueue)
    }

    @Test fun successfulClearBlocksFollowUpsUntilTheNewSnapshotArrives() {
        val clear = home.copy(outgoing = listOf(first.copy(text = "/clear")))
        assertFalse(clear.sendResult("a", null).canQueue)
        assertTrue(clear.sendResult("a", "Rejected").canQueue)
    }

    @Test fun acceptedAndFailedSendsDoNotKeepTheAvatarWorking() {
        val failed = home.sendResult("a", "Try again")
        assertTrue(failed.sending)
        val result = failed.sendResult("b", null)
        assertFalse(result.working)
        assertEquals(listOf(first), result.outgoing)
        assertEquals(listOf(second), result.messages)
        assertEquals(setOf("a"), result.failedSends)
    }

    @Test fun lateFailureCannotReopenARowAlreadySavedBySse() {
        val saved = home.copy(outgoing = emptyList(), messages = listOf(first))
        assertTrue(saved.sendResult("a", "Lost response").failedSends.isEmpty())
        assertEquals(listOf(first), saved.sendResult("a", null).messages)
    }
}
