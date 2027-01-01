package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Host JSON goes through the real decoder, then the same request builders used by chat and notifications. */
class CardSchemaTest {
    private val ask = """{"options":[{"id":"${optionUuid(0)}","label":"Yes"},{"id":"${optionUuid(1)}","label":"No"}],"multiple":false}"""
    private val approval = """{"id":"$approvalUuid","state":"pending","title":"Check Monid","app":"Monid","slug":"monid",
        "fields":[{"label":"Tool","value":"check_status"}],"body":"Check the workspace for new posts."}"""

    private fun read(fields: String, id: String = messageUuid) =
        wire.decodeFromString<Message>("""{"id":"$id","role":"assistant","text":"Shall I?","createdAt":"",$fields}""")

    private fun question(options: String = ask, more: String = "") =
        read(""""answerChoices":$options,"answerChoicesPending":true$more""")

    private fun home(vararg messages: Message) =
        Home(Connection.Connected, thread = optionUuid(8), messages = messages.toList())

    @Test fun validCardsBuildTheExactHostContract() {
        val card = question()
        val picked = checkNotNull(home(card).choiceRequest(card, listOf(optionUuid(1)), ""))
        assertEquals("messages", picked.path)
        assertEquals("No", picked.receipt)
        assertEquals(buildJsonObject { putJsonArray("choiceIds") { add(optionUuid(1)) } }, picked.body["questionAnswer"])

        val live = question(more = ""","interaction":{"id":"$interactionUuid","status":"open"}""")
        val selected = checkNotNull(home(live).choiceRequest(live, listOf(optionUuid(0)), ""))
        assertEquals("interactions/$interactionUuid/select", selected.path)
        assertEquals(buildJsonObject { putJsonArray("optionIds") { add(optionUuid(0)) } }, selected.body)
        val custom = checkNotNull(home(live).choiceRequest(live, emptyList(), "Later"))
        assertEquals("messages", custom.path)
        assertEquals(buildJsonObject { put("custom", true) }, custom.body["questionAnswer"])

        val tool = read(""""approval":$approval""")
        for (yes in listOf(true, false)) {
            val request = checkNotNull(home(tool).approvalRequest(tool, yes))
            assertEquals(buildJsonObject { put("approvalId", approvalUuid); put("approved", yes) }, request.body["approvalAnswer"])
            assertEquals(if (yes) "Approve" else "Decline", request.receipt)
        }
    }

    @Test fun malformedQuestionsRenderInertAndNeverSubmit() {
        val option = """{"id":"${optionUuid(0)}","label":"Yes"}"""
        val bad = listOf(
            "null", "[]", "\"Yes\"", "{}", """{"options":[$option]}""",
            """{"options":[$option],"multiple":"false"}""", """{"options":[$option],"multiple":null}""",
            """{"options":[$option,$option],"multiple":true}""",
            """{"options":[{"id":"yes","label":"Yes"}],"multiple":false}""",
            """{"options":[{"id":"${optionUuid(0)}"}],"multiple":false}""",
            """{"options":[{"id":"${optionUuid(0)}","label":" "}],"multiple":false}""",
            """{"options":[{"id":"${optionUuid(0)}","label":"${"x".repeat(121)}"}],"multiple":false}""",
            """{"options":[{"id":"${optionUuid(0)}","label":"Yes","cost":"9"}],"multiple":false}""",
            """{"options":[],"multiple":false}""",
            """{"options":[${List(7) { """{"id":"${optionUuid(it)}","label":"Option $it"}""" }.joinToString()}],"multiple":true}""",
        )
        for (raw in bad) {
            val card = question(raw)
            assertFalse(raw.take(120), card.openQuestion)
            assertNull(raw.take(120), home(card).choiceRequest(card, listOf(optionUuid(0)), ""))
            assertNull(raw.take(120), home(card).choiceRequest(card, emptyList(), "Something else"))
            assertTrue(card.alertActions().isEmpty())
        }
    }

    @Test fun closedOrMalformedInteractionsNeverFallBackToAMessage() {
        for (raw in listOf(
            """{"id":"nope","status":"open"}""", """{"id":"$interactionUuid","status":"future"}""",
            """{"id":"$interactionUuid","status":"open","validUntil":"2020-01-01T00:00:00Z"}""",
            """{"id":"$interactionUuid","status":"open","validUntil":"tomorrow"}""",
            """{"id":"$interactionUuid","status":"selected","selectedOptionIds":["${optionUuid(0)}"]}""",
            """{"id":"$interactionUuid"}""", "false", "null",
        )) {
            val card = question(more = ""","interaction":$raw""")
            assertNull(raw, home(card).choiceRequest(card, listOf(optionUuid(0)), ""))
            assertNull(raw, home(card).choiceRequest(card, emptyList(), "Custom"))
        }
    }

    @Test fun invalidSelectionsAndStaleCardsNeverSubmit() {
        val card = question()
        val current = home(card)
        assertNull(current.choiceRequest(card, listOf(optionUuid(5)), ""))
        assertNull(current.choiceRequest(card, listOf(optionUuid(0), optionUuid(1)), ""))
        assertNull(current.choiceRequest(card, emptyList(), "/clear"))
        assertNull(current.choiceRequest(card, emptyList(), "x".repeat(MessageTextLimit + 1)))
        assertNull(current.choiceRequest(card.copy(text = "Edited"), listOf(optionUuid(0)), ""))
        assertNull(home(card, card).choiceRequest(card, listOf(optionUuid(0)), ""))
        assertNull(current.copy(hidden = setOf(card.id)).choiceRequest(card, listOf(optionUuid(0)), ""))
        assertNull(current.copy(connection = Connection.Offline).choiceRequest(card, listOf(optionUuid(0)), ""))
        assertNull(current.copy(verification = setOf("turn")).choiceRequest(card, listOf(optionUuid(0)), ""))
    }

    @Test fun malformedOrSensitiveApprovalsStayOnTheComputer() {
        val changes = listOf(
            "\"state\":\"pending\"" to "\"state\":null",
            "\"slug\":\"monid\"" to "\"slug\":\"monid\",\"bodyCut\":true",
            "\"slug\":\"monid\"" to "\"slug\":\"monid\",\"bodyCut\":\"false\"",
            "\"slug\":\"monid\"" to "\"slug\":\"monid\",\"arguments\":{\"amount\":5}",
            "\"slug\":\"monid\"" to "\"slug\":\"monid\",\"reason\":\"brand_new_reason\"",
            "\"value\":\"check_status\"" to "\"value\":{}",
            "\"value\":\"check_status\"" to "\"value\":null",
            "check_status" to "enter the login code",
            "for new posts." to "and pay the invoice.",
            "for new posts." to "with your password.",
        )
        for ((before, after) in changes) {
            assertTrue(before in approval)
            val raw = approval.replace(before, after)
            val card = read(""""approval":$raw""")
            assertEquals(after, ChatRow.ComputerOnly, card.row)
            assertNull(after, home(card).approvalRequest(card, true))
            assertNull(after, home(card).approvalRequest(card, false))
            assertTrue(after, card.alertActions().isEmpty())
        }
    }

    private fun bare(title: String = "Check Monid", text: String = "Can Nod check Monid for new posts?", more: String = "") =
        wire.decodeFromString<Message>("""{"id":"$messageUuid","role":"assistant","text":"$text","createdAt":"",
            "approval":{"id":"$approvalUuid","state":"pending","title":"$title","app":"","slug":""$more}}""")

    // src/server/action-presentation.ts: approvalTitle clears app and slug for mcp__ and approvalContent sends nothing.
    @Test fun realMcpReadQuestionIsAnsweredOnThePhone() {
        for (title in listOf("Check Monid", "List projects", "Search issues", "Look up a customer")) {
            val card = bare(title, more = ""","decline":"Not now","reason":"unrequested"""")
            assertEquals(title, ChatRow.Approval, card.row)
            assertEquals("Approve", checkNotNull(home(card).approvalRequest(card, true)).receipt)
            val alert = alerts(emptyList(), listOf(card), false).single()
            assertEquals("Can Nod check Monid for new posts?", alert.body)
            assertEquals(listOf(AlertAction.Approve, AlertAction.Decline), alert.actions)
        }
    }

    @Test fun sameEmptyProjectionForAnythingElseStaysOnTheComputer() {
        val blocked = listOf("Use a saved sign-in", "Change spending limits", "Continue in Nod’s browser", "Delete a bot",
            "Send a bug report to the Nod team", "Change your rules", "Create page", "Run an action", "Monid",
            "Check out", "Check in for a flight", "Check Monid and post a reply", "Check Monid, reply", "Find someone to call",
            "Read the vault", "Check bank balance", "Check access token", "View deleted items",
            "List my bike on eBay", "Check Monid by posting a reply", "Find a table by booking it").map { bare(it) } +
            listOf("", " ", "Check Monid with your saved sign-in?", "Check it in your signed-in Chrome (monid.ai)?",
                "Check Monid with your password?", "Check Monid for \$5?", "Check Monid and delete old posts?",
                "Check Monid with your saved session?", "Can Nod check Monid by sending a message?",
                "Can Nod check Monid, updating your profile?").map { bare(text = it) } +
            listOf(""","bodyCut":true""", ""","fields":[]""", ""","body":"Check it"""",
                ""","cardQuestion":"Pay for Monid?"""").map { bare(more = it) }
        for (card in blocked) {
            assertEquals(card.toString().take(200), ChatRow.ComputerOnly, card.row)
            assertNull(home(card).approvalRequest(card, true))
            assertTrue(card.alertActions().isEmpty())
        }
    }

    @Test fun oneBrokenMessageDoesNotHideItsSiblings() {
        val page = wire.decodeFromString<Page>("""{"hasMore":false,"messages":[
            {"id":"$messageUuid","role":"assistant","text":"Broken","createdAt":"","answerChoices":5,"answerChoicesPending":true},
            7,
            {"id":"$approvalUuid","role":"assistant","text":"Still here","createdAt":""}]}""")
        assertEquals(3, page.messages.size)
        assertEquals("Broken", page.messages[0].text)
        assertEquals(ChatRow.Unsupported, page.messages[1].row)
        assertEquals("Still here", page.messages[2].text)
        assertEquals(ChatRow.Reply, page.messages[2].row)
    }
}
