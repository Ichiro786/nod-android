package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ReplyFormattingTest {
    @Test fun excerptKeepsEmphasisAndNoLinkTarget() {
        val result = quoteText("Try **multi-step work** with [Nod](/settings)")
        assertEquals("Try multi-step work with Nod", result.text)
        assertEquals(1, result.spanStyles.size)
        assertEquals("Cut here…", quoteText("Cut **here…").text)
    }

    @Test fun hostFailureCannotReachReplyOrQuote() {
        val original = Message("a", "assistant", "I couldn't finish this. The model request failed: usage limit HTTP 200",
            streamId = "model-failure:t", turnId = "t")
        val reply = Message("b", "user", replyTo = ReplyReference("a", "assistant", original.text))
        assertEquals(ReplyIssue.Limit.title, original.replyText)
        assertEquals(original.replyText, reply.replyQuote(listOf(original), "Nod")!!.excerpt)
        assertEquals(original.replyText, reply.replyQuote(emptyList(), "Nod")!!.excerpt)
        assertEquals(ReplyIssue.Context, original.copy(streamId = "context-failure:t").issue)
        assertNull(original.copy(role = "user").issue)
    }

    @Test fun streamingAndCopyPreserveFences() {
        val sample = "Before\n\n```kt\n  a\n\nb\n```\n\nNext"
        val parts = streamParts(sample)
        assertEquals(listOf("Before", "```kt\n  a\n\nb\n```", "Next"), parts)
        assertEquals(ReplyBlock("  a\n\nb", "kt"), replyBlocks(sample)[1])
        assertNull(replyBlocks("~~~txt\nopen").single().language)
    }
}
