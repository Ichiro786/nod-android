package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.*

class CompanionWireTest {
    @Test fun preparedLinksStayOnThePairedOrigin() {
        val origin = "https://nod.example"
        val id = "c9e55531-4ccb-423e-a861-e92dbef388a9"
        assertEquals(id, preparedId("/prepared/$id", origin))
        assertEquals(id, preparedId("$origin/prepared/$id", origin))
        assertNull(preparedId("https://nod.example:444/prepared/$id", origin))
        assertNull(preparedId("https://other.example/prepared/$id", origin))
        assertNull(preparedId("/prepared/$id?next=/vault", origin))
        assertNull(preparedId("/prepared/not-a-uuid", origin))
    }

    @Test fun quietHoursPatchOnlyUpdatesTheSchedule() {
        assertEquals(
            wire.parseToJsonElement("""{"quietStart":"22:00","quietEnd":"07:15"}"""),
            quietHoursPatch("22:00", "07:15"),
        )
        assertNull(quietHoursPatch("24:00", "07:15"))
        assertNull(quietHoursPatch("22:00", "7:15"))
    }

    @Test fun olderPairingsOpenChatAndNewPairingsVisitAllThreeSteps() {
        assertEquals(PhoneSetup.Done, PhoneSetup.restore(null))
        assertEquals(PhoneSetup.Model, PhoneSetup.restore("Model"))
        assertEquals(PhoneSetup.Done, PhoneSetup.restore("Apps"))
        assertEquals(PhoneSetup.Done, PhoneSetup.restore("Alerts"))
        assertEquals(PhoneSetup.Done, PhoneSetup.restore("Done"))
    }

    @Test fun feedbackUsesServerContextAndExplicitlyOmitsDiagnosticsByDefault() {
        val context = wire.decodeFromString<FeedbackContext>(
            """{"enabled":true,"source":"local-web","appVersion":"0.10.16","extra":1}""",
        )
        val payload = context.submission("stable-id", "bug", "  A problem  ", null)
        assertEquals(JsonPrimitive("stable-id"), payload["submissionId"])
        assertEquals(JsonPrimitive("A problem"), payload["feedback"])
        assertEquals(JsonPrimitive("local-web"), payload["source"])
        assertEquals(JsonPrimitive("0.10.16"), payload["appVersion"])
        assertEquals(JsonNull, payload["reportId"])
        assertEquals(JsonArray(emptyList()), payload["attachments"])
    }

    @Test fun speechCatalogAndAudioAttachmentsDecodeFromTheServer() {
        val speech = wire.decodeFromString<SpeechSettings>(
            """{"synthesis":true,"speechReply":"voice","voices":[{"id":"openai:alloy","name":"Alloy","engine":"OpenAI"}]}""",
        )
        assertEquals("voice", speech.speechReply)
        assertEquals("Alloy", speech.voices.single().name)
        assertTrue(wire.decodeFromString<Attachment>("""{"id":"id","name":"reply.mp3","mimeType":"audio/mpeg"}""").isAudio)
        assertFalse(wire.decodeFromString<Attachment>("""{"id":"id","name":"document"}""").isAudio)
    }

    @Test fun preparedWorkDecodesFullIssueDetailsAndLegacySubset() {
        val full = wire.decodeFromString<PreparedWork>("""{
            "id":"c9e55531-4ccb-423e-a861-e92dbef388a9",
            "url":"/prepared/c9e55531-4ccb-423e-a861-e92dbef388a9",
            "category":"billing",
            "title":"Review renewal",
            "summary":"Contract renews next week.",
            "benefit":"Avoid auto-renewal charge.",
            "delayCost":"Locks in another year.",
            "draft":"Please cancel before Friday.",
            "impact":"high",
            "state":"offered",
            "deadline":"2026-12-20T17:00:00Z",
            "nextCheck":"2026-12-18T09:00:00Z",
            "snoozedUntil":"2026-12-17T09:00:00Z",
            "notifiedAt":"2026-12-15T10:00:00Z",
            "feedback":"useful",
            "unknowns":["Notice period"],
            "sources":[{"sourceId":"gmail","label":"Renewal notice","url":"https://mail.example/1","checkedAt":"2026-12-15T09:55:00Z"}],
            "updatedAt":"2026-12-15T10:00:00Z"
        }""")
        assertEquals("billing", full.category)
        assertEquals("Contract renews next week.", full.summary)
        assertEquals("Avoid auto-renewal charge.", full.benefit)
        assertEquals("Locks in another year.", full.delayCost)
        assertEquals("high", full.impact)
        assertEquals("2026-12-20T17:00:00Z", full.deadline)
        assertEquals("2026-12-17T09:00:00Z", full.snoozedUntil)
        assertEquals("useful", full.feedback)
        assertEquals("2026-12-15T09:55:00Z", full.sources.single().checkedAt)

        val legacy = wire.decodeFromString<PreparedWork>("""{
            "title":"Draft","draft":"Hello","updatedAt":"2026-12-15T10:00:00Z","state":"open"
        }""")
        assertEquals("", legacy.id)
        assertNull(legacy.summary)
        assertNull(legacy.snoozedUntil)
        assertTrue(legacy.sources.isEmpty())
    }

    @Test fun preparedLinkExtractionStaysOriginAndChatScoped() {
        val origin = "https://nod.example"
        val validA = "c9e55531-4ccb-423e-a861-e92dbef388a9"
        val validB = "11111111-2222-4333-8444-555555555555"
        val validC = "66666666-7777-4888-9999-aaaaaaaaaaaa"
        val text = listOf(
            "Check [Renewal draft](/prepared/$validA)",
            "Also $origin/prepared/$validB",
            "Ignore https://other.example/prepared/$validC",
            "Ignore http://nod.example/prepared/$validC",
            "Ignore /prepared/$validC?next=/vault",
            "Ignore /other/prepared/$validC",
            "Ignore /prepared/not-a-uuid",
        ).joinToString("\n")
        assertEquals(listOf(validA to "Renewal draft", validB to null), extractPreparedLinks(text, origin))

        val home = Home(
            origin = origin,
            messages = listOf(
                Message("m1", "assistant", text = "Open [Renewal draft](/prepared/$validA)", createdAt = "2026-12-15T10:00:00Z"),
                Message("m2", "assistant", text = "/prepared/$validC", createdAt = "2026-12-15T11:00:00Z", botId = "other"),
                Message("m3", "assistant", text = "/prepared/$validC", createdAt = "2026-12-15T11:00:00Z", turnId = "pay"),
            ),
            schedules = listOf(Schedule("sched-1", "Morning check", true)),
            runs = listOf(
                Run("sched-1", "succeeded", "2026-12-15T12:00:00Z", messageText = "Prepared $origin/prepared/$validB", title = "Morning check"),
                Run("other-sched", "succeeded", "2026-12-15T13:00:00Z", messageText = "/prepared/$validC", title = "Private bot"),
            ),
            verification = setOf("pay"),
        )
        val links = home.preparedLinks()
        assertEquals(listOf(validB, validA), links.map { it.id })
        assertEquals("Renewal draft", links.last().title)
        assertEquals("m1", links.last().messageId)
    }
}
