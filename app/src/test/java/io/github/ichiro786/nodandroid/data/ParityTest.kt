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
        val bot = "efb9bb41-5bf8-4583-b521-b814ea77394d"
        fun handoff(version: Int = 1, id: String = bot, body: String = "Review this") =
            Message("m", "assistant", presentation = wire.parseToJsonElement(
                """{"type":"pass","version":$version,"title":"Forward","sources":[],"botId":"$id","body":"$body"}"""
            ))
        val m = handoff()
        assertEquals(bot, m.passBot())
        assertNull(m.copy(passed = true).passBot())
        assertNull(m.copy(role = "user").passBot())
        assertNull(handoff(version = 2).passBot())
        assertNull(handoff(id = "bot").passBot())
        assertNull(handoff(body = "  ").passBot())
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
