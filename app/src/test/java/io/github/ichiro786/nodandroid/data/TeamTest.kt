package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class TeamTest {
    @Test fun pickerMatchesJobsAndKeepsUtf16Offsets() {
        val bot = Bot("b", "Sam", "Pricing")
        val text = "🌙 @pri"
        assertEquals(3, mentionStart(text, text.length))
        assertNull(mentionStart("me@site", 7))
        assertNull(mentionStart("`@Sam", 5))
        val pin = BotMention(bot.id, bot.name, 3)
        assertEquals(listOf(pin), validMentions("🌙 @Sam hi", listOf(pin), listOf(bot)))
        assertTrue(validMentions("🌙 @Samuel", listOf(pin), listOf(bot)).isEmpty())
        assertTrue(validMentions("🌙 @Sam", listOf(pin), emptyList()).isEmpty())
    }
    @Test fun phoneOfferOnlySubmitsAvailableChannels() {
        val offer = PhoneOffer(listOf("telegram", "other"))
        assertEquals("telegram", offer.answer("telegram")?.text("choice"))
        assertNotNull(offer.answer("not_now"))
        assertNull(offer.answer("whatsapp"))
        assertNull(offer.answer("other"))
    }
}
