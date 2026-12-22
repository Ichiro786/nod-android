package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.Message
import io.github.ichiro786.nodandroid.ui.screens.joinsBubble
import io.github.ichiro786.nodandroid.ui.screens.plainBubble
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class BubbleTest {
    private val noon = LocalDate.of(2026, 5, 5).atTime(12, 0).atZone(ZoneId.systemDefault())
    private val first = Message("a", "assistant", "Hi", noon.toInstant().toString())
    private fun after(seconds: Long) = first.copy(id = "b", createdAt = noon.plusSeconds(seconds).toInstant().toString())

    @Test fun joinsOnlyWithinTwoMinutes() {
        assertTrue(after(120).joinsBubble(first))
        assertFalse(after(121).joinsBubble(first))
        assertFalse(after(-1).joinsBubble(first))
        assertFalse(first.copy(createdAt = "").joinsBubble(first))
    }

    @Test fun breaksAtSenderAndMidnight() {
        assertFalse(after(10).copy(role = "user").joinsBubble(first))
        assertFalse(after(10).copy(botId = "second").joinsBubble(first))
        assertFalse(after(10).copy(speakerBotId = "helper").joinsBubble(first))
        val midnight = noon.plusDays(1).toLocalDate().atStartOfDay(ZoneId.systemDefault())
        assertFalse(first.copy(createdAt = midnight.toInstant().toString())
            .joinsBubble(first.copy(createdAt = midnight.minusSeconds(1).toInstant().toString())))
    }

    @Test fun standaloneContentDoesNotGroup() {
        assertTrue(first.plainBubble())
        assertFalse(first.copy(reaction = "yes").plainBubble())
        assertTrue(first.copy(text = "password").plainBubble())
        assertFalse(first.copy(replyToMessageId = "m").plainBubble())
        assertFalse(first.copy(kind = "unsupported").plainBubble())
    }
}
