package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class SpeechTextTest {
    @Test fun liveSpeechWaitsForBoundariesAndFlushesOnlyTheSavedTail() {
        assertEquals(0, speechEnd("Costs 3.", 0, false, 64))
        val live = "Costs 3.14. Next wor"
        val end = speechEnd(live, 0, false, 64)
        assertEquals("Costs 3.14.", live.take(end).trim())
        assertEquals(end, speechEnd(live, end, false, 64))
        val saved = live + "d"
        assertEquals("Next word", saved.substring(end, speechEnd(saved, end, true, 64)).trim())
        assertEquals(saved.length, speechEnd(saved, saved.length, true, 64))
    }

    @Test fun longSpeechBreaksAtWordsAndKeepsSurrogatePairsWhole() {
        assertEquals("One", "One two".take(speechEnd("One two", 0, false, 6)).trim())
        assertEquals(3, speechEnd("abc🙂def", 0, true, 4))
        assertEquals(4, speechEnd("abcdefgh", 0, false, 4))
        assertEquals(3, speechEnd("你好。随后", 0, false, 100))
        assertEquals(4, speechEnd("One\nTwo", 0, false, 100))
    }

    private val question = Message(messageUuid, "assistant", "When?", answerChoicesPending = true,
        answerChoices = Choices(listOf(Option(optionUuid(0), "Now"), Option(optionUuid(1), "Later", "After lunch")), false))

    @Test fun waitingSpeechIncludesOnlyVisibleQuestionAndCaptions() {
        assertEquals("When?\nNow\nLater: After lunch", question.questionSpeech())
        assertEquals("Now\nLater: After lunch", question.copy(text = "").questionSpeech())
        assertNull(question.copy(choiceAnswer = ChoiceAnswer(listOf(optionUuid(0)), "Private answer")).questionSpeech())
        assertNull(question.copy(interaction = Interaction(interactionUuid, "closed")).questionSpeech())
        assertNull(question.copy(approval = Approval(approvalUuid, "pending", "Sign in")).questionSpeech())
        assertNull(question.copy(kind = "unknown").questionSpeech())
    }
}
