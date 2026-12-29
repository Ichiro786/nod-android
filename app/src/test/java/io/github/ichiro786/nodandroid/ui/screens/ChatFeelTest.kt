package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ChatFeelTest {
    @Test fun splitsBlocksAtBlankLinesButNeverInsideAFence() {
        assertEquals(listOf("One", "Two\nthree"), markdownBlocks("One\n\nTwo\nthree"))
        val fenced = "```kotlin\nval a = 1\n\nval b = 2\n```"
        assertEquals(listOf("Look:", fenced, "Done"), markdownBlocks("Look:\n\n$fenced\n\nDone"))
        // A fence that is still streaming keeps everything after it.
        assertEquals(listOf("A", "```\nx\n\ny"), markdownBlocks("A\n\n```\nx\n\ny"))
    }

    @Test fun keepsListContinuationsAndLinkDefinitionsTogether() {
        assertEquals(listOf("1. One\n\n   more", "2. Two"), markdownBlocks("1. One\n\n   more\n\n2. Two"))
        val linked = "See [docs][d]\n\n[d]: https://example.com"
        assertEquals(listOf(linked), markdownBlocks(linked))
    }

    @Test fun finishedBlocksDoNotChangeWhileTheLastOneGrows() {
        val before = markdownBlocks("First\n\nSecond gro")
        val after = markdownBlocks("First\n\nSecond grows")
        assertEquals(before.dropLast(1), after.dropLast(1))
    }

    @Test fun revealsEvenlyAndAlwaysCatchesUp() {
        val text = "a".repeat(400)
        var shown = 0
        var ticks = 0
        while (shown < text.length) { val next = revealNext(shown, text); assertTrue(next > shown); shown = next; ticks++ }
        assertTrue("$ticks", ticks in 20..60)
        assertEquals(3, revealNext(0, "abcdef"))
        assertEquals("never cuts an emoji in half", 4, revealNext(0, "ab😀 and more"))
    }

    private fun message(id: String, role: String, at: String, approval: Approval? = null) =
        Message(id, role, "Hi", createdAt = at, approval = approval)

    @Test fun showsATimeOnlyWhereTheConversationPauses() {
        val first = message("1", "user", "2026-12-29T10:00:00Z")
        assertTrue(showsTime(first, null))
        assertFalse(showsTime(first, message("2", "assistant", "2026-12-29T10:01:00Z")))
        assertTrue(showsTime(first, message("2", "assistant", "2026-12-29T10:11:00Z")))
    }

    @Test fun cachesTheSettledMainChatWithoutAnythingToAnswer() {
        val question = Message("3", "assistant", "Which?", createdAt = "2026-12-29T10:02:00Z",
            answerChoices = Choices(emptyList(), multiple = false), answerChoicesPending = true)
        val home = Home(Connection.Connected, thread = "t", messages = listOf(message("1", "user", "2026-12-29T10:00:00Z"), question))
        val saved = checkNotNull(home.chatCache())
        assertEquals(listOf("1"), saved.messages.map { it.id })
        assertNull(home.copy(botId = "bot").chatCache())
        assertNull(home.copy(connection = Connection.Offline).chatCache())
        val cold = Home(Connection.Checking).restore(saved)
        assertEquals(listOf("1"), cold.messages.map { it.id })
        assertTrue("awake while it reconnects", cold.awake)
        assertEquals(NodState.Idle, cold.state)
        assertFalse(cold.online)
        assertSame("never replaces a loaded chat", home, home.restore(saved))
    }
}
