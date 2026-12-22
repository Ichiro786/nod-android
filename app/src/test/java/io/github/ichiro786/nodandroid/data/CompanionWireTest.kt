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
}
