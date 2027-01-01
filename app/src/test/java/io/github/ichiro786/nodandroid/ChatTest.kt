package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ChatTest {
    @Test fun selectedChatOwnsEventsAndRequests() {
        val events = listOf(null, botUuid, "3b2e6110-0911-40c0-ade8-23abdb488acb").map { Event("delta", "t", "turn", botId = it, text = it ?: "main") }
        assertEquals(botUuid, Streams().appendFrame("t", events, botUuid).active.values.single().text)
        val home = Home(Connection.Connected, thread = "t", botId = botUuid)
        assertEquals(botUuid, home.withActivity(listOf(Step("1", "", botId = botUuid), Step("2", ""))).current.single().botId)
        val body = home.payload("hi", "id", "reply", listOf(Attachment("a", "file")))
        assertEquals(JsonPrimitive(botUuid), body["botId"])
        assertEquals("""["a"]""", body["attachmentIds"].toString())
        assertFalse("botId" in home.copy(botId = null).payload("hi", "id", null))
        assertFalse(home.canAnswer(Message(messageUuid, "assistant", answerChoicesPending = true)))
    }

    @Test fun presentationsFailIndependentlyOfMessages() {
        fun read(card: String) = Message("m", "assistant", "fallback", presentation = wire.parseToJsonElement(card),
            suggestions = Suggestions(listOf(Suggestion("Plan","Plan my day")))
        )
        for (bad in listOf("[]", """{"type":"future"}""", """{"type":"items","items":[false]}""")) {
            assertNull(read(bad).card())
            assertEquals("fallback", read(bad).text)
        }
        val message = read("""{"version":1,"type":"compare","title":"Plans","columns":["One",{"label":"Two"}],"rows":[{"label":"Seats","values":["1","2"]}]}""")
        assertEquals("Two", message.card()!!.columns.last().label)
        assertEquals("Plan my day", message.suggestions!!.tasks.single().request)
        // Card text is chat content: shown verbatim, never moved to the computer by its wording.
        assertFalse(read("""{"type":"facts","title":"Vault password"}""").computerOnly)
    }

    @Test fun slackRepliesNeedAnIdentifiableDestinationAndCompleteDraft() {
        val reply = Approval(approvalUuid, "pending", "Reply in thread", "Slack", "slack",
            listOf(Field("Channel", "#pricing")), "Here are the plans")
        assertTrue(reply.allowed)
        assertFalse(reply.copy(fields = null).allowed)
        assertFalse(reply.copy(app = "Other").allowed)
        assertFalse(reply.copy(bodyCut = true).allowed)
        assertFalse(reply.copy(body = "Use a saved sign-in").allowed)
        assertFalse(reply.copy(body = "Pay with Visa").allowed)
        assertFalse(reply.copy(body = null).allowed)
        assertFalse(reply.copy(fields = listOf(Field("Channel", "#pricing and 3 more"))).allowed)
        assertFalse(Approval(approvalUuid, "pending", "Create a schedule").allowed)
        val home = Home(Connection.Connected)
        val card = Message(messageUuid, "assistant", approval = reply, text = "Send this?")
        assertFalse(card.computerOnly)
        assertTrue(home.canAnswer(card))
        val conflict = card.copy(text = "Enter the verification code")
        assertTrue(conflict.computerOnly)
        assertFalse(home.canAnswer(conflict))
        assertTrue(Message(messageUuid, "assistant", approval = reply.copy(body = "Pay with Visa"), text = "Send this?").computerOnly)
    }

    @Test fun briefUsesDeliveredMessagesAndRespectsChatScope() {
        val run = Run("schedule", "succeeded", "", messageId = "brief")
        val schedule = Schedule("schedule", "Daily digest", true, lastRun = run, prompt = "Send my morning brief")
        val home = Home(schedules = listOf(schedule), runs = listOf(run.copy(messageId = "older")))
        assertEquals(setOf("brief", "older"), home.briefMessages())
        assertTrue(home.copy(botId = "another").briefMessages().isEmpty())
        assertTrue(home.copy(schedules = listOf(schedule.copy(prompt = "Compare tickets"))).briefMessages().isEmpty())
    }

    @Test fun rendersSafeRowsAndRejectsExternalImages() {
        fun rows(json: String) = Message("a", "assistant", presentation = wire.parseToJsonElement(
            """{"version":1,"title":"Results",$json}"""
        )).card()?.columns
        assertEquals("10 – 11", rows(""""type":"schedule","items":[{"title":"Call","start":"10","end":"11"}]""")!!.single().value)
        assertEquals("42", rows(""""type":"facts","stats":[{"label":"Days","value":"42"}]""")!!.single().value)
        // An external image is never loaded, but the card keeps its title rather than becoming "Open this on your computer".
        assertTrue(rows(""""type":"image","artifactId":"https://example.org/photo" """)!!.none { it.picture != null })
        val id = "01234567-1234-1234-1234-123456789012"
        assertEquals(id, rows(""""type":"image","artifactId":"$id","alt":"photo" """)!!.single().picture?.id)
        assertNull(rows(""""type":"items","items":[{"title":"Trip","image":"https://example.org/photo"}]""")!!.single().picture)
    }

    @Test fun botCreationDoesNotSendPatchOnlyFields() {
        val bot = Bot("b", "Scout", "Research", "Keep it short")
        assertEquals(setOf("name"), bot.copy(id = "").changes().keys)
        assertEquals(JsonPrimitive("Keep it short"), bot.changes()["instructions"])
        val choice = ModelSelection("account", "model", "medium")
        assertEquals(choice.payload(), bot.changes(choice)["model"])
        assertFalse("model" in bot.copy(model = choice.payload()).changes(choice))
    }
}
