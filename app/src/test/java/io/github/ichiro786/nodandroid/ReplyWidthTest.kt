package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.ui.screens.plainReply
import io.github.ichiro786.nodandroid.ui.screens.replyWidthFraction
import org.junit.Assert.*
import org.junit.Test

class ReplyWidthTest {
    @Test fun greetingUsesNaturalWidthEvenWithEmoji() {
        for (text in listOf("Good morning!", "Good morning! ☀️", "こんにちは！👋", "a".repeat(48))) {
            assertTrue(plainReply(text))
            assertEquals(.82f, replyWidthFraction(text), 0f)
        }
    }

    @Test fun longAndStructuredRepliesKeepTheFullAvailableWidth() {
        assertEquals(1f, replyWidthFraction("a".repeat(49)), 0f)
        for (text in listOf("**bold**", "```kt\n```", "    code", "a | b", "https://example.org", "a\nb")) {
            assertFalse(plainReply(text))
            assertEquals(1f, replyWidthFraction(text), 0f)
        }
    }
}
