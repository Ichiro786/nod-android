package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class ParityTest {
    @Test fun aroundIsOrderedAndScoped() {
        val page = wire.decodeFromString<List<Message>>("""[
            {"id":"b","role":"assistant","createdAt":"2","replyTo":{"id":"a"}},
            {"id":"a","role":"user","createdAt":"1"},
            {"id":"c","role":"user","botId":"other"},
            {"id":"d","role":"user"}]""")
        val home = Home(hidden = setOf("d"), messages = listOf(page.first()))
        assertEquals(listOf("a","b"), home.mergeAround(page).map { it.id })
        assertEquals("a", page.first().replyTo?.id)
    }

    @Test fun passOnce() {
        val m = wire.decodeFromString<Message>("""{"id":"m","role":"assistant","presentation":{"type":"pass","botId":"bot"}}""")
        assertEquals("bot", m.passBot())
        assertNull(m.copy(passed = true).passBot())
    }

    @Test fun scheduleCompatibility() {
        val s = wire.decodeFromString<Schedule>("""{"id":"x","title":"Name","enabled":false}""")
        assertFalse(s.needsInstruction)
        assertNull(s.model)
        val draft = wire.decodeFromString<ScheduleDraft>("""{"title":"Name","prompt":"Do","omittedSensitive":true,"hasAttachments":true}""")
        assertTrue(draft.omittedSensitive && draft.hasAttachments)
    }

    @Test fun interruptedSetup() {
        assertEquals("a", wire.decodeFromString<AppLaunch>("""{"attempt":"a"}""").attempt)
        assertTrue(wire.decodeFromString<OwnerSettings>("""{"usageData":false,"traces":false}""").onboardingCompleted)
    }
}
