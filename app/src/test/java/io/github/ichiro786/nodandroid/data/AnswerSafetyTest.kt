package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class AnswerSafetyTest {
    private val choices = Choices(listOf(Option("a", "Yes")), true)

    @Test fun customAnswersCannotClearHistory() {
        assertNull(choices.answer(emptyList(), "  /ClEaR\n"))
        assertNull(choices.answer(emptyList(), "\uFEFF/clear"))
        assertEquals("Explain /clear", choices.answer(emptyList(), "Explain /clear")?.text)
    }

    @Test fun limitIncludesChosenOptionsAndSeparators() {
        assertNotNull(choices.answer(listOf("a"), "x".repeat(99_996)))
        assertNull(choices.answer(listOf("a"), "x".repeat(99_997)))
    }
}
