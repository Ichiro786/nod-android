package io.github.ichiro786.nodandroid.data

import java.time.Instant
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AnswerSafetyTest {
    private val choices = Choices(listOf(Option(optionUuid(0), "Yes")), true)
    private val uuid1 = "efb9bb41-5bf8-4583-b521-b814ea77394d"
    private val uuid2 = "1503a815-e942-4fcd-9502-82d4daa1447f"

    @Test fun customAnswersCannotClearHistory() {
        assertNull(choices.answer(emptyList(), "  /ClEaR\n"))
        assertNull(choices.answer(emptyList(), "\uFEFF/clear"))
        assertEquals("Explain /clear", choices.answer(emptyList(), "Explain /clear")?.text)
    }

    @Test fun limitIncludesChosenOptionsAndSeparators() {
        assertNotNull(choices.answer(listOf(optionUuid(0)), "x".repeat(99_996)))
        assertNull(choices.answer(listOf(optionUuid(0)), "x".repeat(99_997)))
    }

    @Test fun choicesRejectDuplicateOptionsAndDuplicateSelectionIds() {
        val dupOptions = Choices(listOf(Option(optionUuid(0), "One"), Option(optionUuid(0), "Two")), true)
        assertNull(dupOptions.answer(listOf(optionUuid(0)), ""))
        val multi = Choices(listOf(Option(optionUuid(0), "One"), Option(optionUuid(1), "Two")), true)
        assertNull(multi.answer(listOf(optionUuid(0), optionUuid(0)), ""))
        assertEquals(listOf(optionUuid(0), optionUuid(1)), multi.answer(listOf(optionUuid(0), optionUuid(1)), "")?.ids)
        val single = Choices(listOf(Option(optionUuid(0), "One"), Option(optionUuid(1), "Two")), false)
        assertNull(single.answer(listOf(optionUuid(0), optionUuid(1)), ""))
        assertNull(single.answer(listOf(optionUuid(0)), "note"))
        assertEquals("note", single.answer(emptyList(), "note")?.text)
    }

    @Test fun interactionExpiryAndStatusesMatchHostContract() {
        val now = Instant.parse("2026-12-30T06:00:00Z")
        val future = Interaction(uuid1, "open", validUntil = "2026-12-30T06:05:00Z")
        val atBoundary = Interaction(uuid1, "open", validUntil = "2026-12-30T06:00:00Z")
        val past = Interaction(uuid1, "open", validUntil = "2026-12-30T05:59:59+00:00")
        val malformed = Interaction(uuid1, "open", validUntil = "not-a-timestamp")
        assertTrue(future.isOpen(now))
        assertFalse(future.expired(now))
        assertFalse(atBoundary.isOpen(now))
        assertEquals("Expired", atBoundary.statusLabel(now))
        assertTrue(past.expired(now))
        assertFalse(past.isOpen(now))
        assertTrue(malformed.expired(now))
        assertEquals("Expired", malformed.statusLabel(now))
        assertEquals("Replaced by a newer step", Interaction(uuid1, "superseded").statusLabel(now))
        assertEquals("Dismissed", Interaction(uuid1, "cancelled").statusLabel(now))
        assertEquals("Selected", Interaction(uuid1, "selected").statusLabel(now))
        assertEquals("Done", Interaction(uuid1, "fulfilled").statusLabel(now))
        assertEquals("Closed", Interaction(uuid1, "unknown_future_state").statusLabel(now))

        val base = Message(messageUuid, "assistant", answerChoices = choices, answerChoicesPending = true)
        assertTrue(base.copy(interaction = future).isOpenQuestion(now))
        assertFalse(base.copy(interaction = past).isOpenQuestion(now))
        assertEquals(listOf(optionUuid(0)), base.copy(interaction = Interaction(uuid1, "selected", listOf(optionUuid(0)))).selectedIds)
        assertEquals(listOf(optionUuid(0)), base.copy(interaction = Interaction(uuid1, "fulfilled", listOf(optionUuid(0)))).selectedIds)
        assertTrue(base.copy(interaction = Interaction(uuid1, "expired", listOf(optionUuid(0)))).selectedIds.isEmpty())

        val pick = requireNotNull(choices.answer(listOf(optionUuid(0)), ""))
        val custom = requireNotNull(choices.answer(emptyList(), "other"))
        val live = base.copy(interaction = Interaction(uuid1, "open", validUntil = "2099-01-01T00:00:00Z"))
        assertEquals(uuid1, live.selectionTarget(pick))
        assertNull(live.selectionTarget(custom))
        assertNull(base.copy(interaction = Interaction("not-a-uuid", "open")).selectionTarget(pick))
        assertNull(base.copy(interaction = Interaction(uuid1, "open", validUntil = "2020-01-01T00:00:00Z")).selectionTarget(pick))
    }

    @Test fun approvalTargetsRequireStrictEmailAndChannelValidation() {
        val mail = Approval(uuid1, "pending", "Send email", "Gmail", "gmail",
            listOf(Field("To", "alice@example.com"), Field("Subject", "Trip")), "See you Friday.")
        assertTrue(mail.allowed)
        assertTrue(mail.copy(slug = "outlook", app = "Outlook").allowed)
        assertTrue(mail.copy(fields = listOf(Field("To", "alice@example.com, bob.smith+1@sub.example.co.uk"))).allowed)
        listOf(
            "alice@example..com", ".alice@example.com", "alice..b@example.com",
            "alice@-example.com", "alice@example.c", "alice@example.com, ",
            "Alice <alice@example.com>", "alice@example.com and 2 more",
        ).forEach { bad ->
            assertFalse(bad, mail.copy(fields = listOf(Field("To", bad))).allowed)
        }
        assertFalse(mail.copy(fields = listOf(Field("To", "alice@example.com"), Field("Channel", "#general"))).allowed)
        assertFalse(mail.copy(bodyCut = true).allowed)
        assertFalse(mail.copy(id = "bad id").allowed)
        assertFalse(mail.copy(body = "Hello\u0007world").allowed)
        assertFalse(mail.copy(body = "session_id=abc123").allowed)
        assertFalse(mail.copy(title = "Delete an email permanently").allowed)
        assertFalse(mail.copy(decline = "Don't pay").allowed)
        assertFalse(mail.copy(state = "done", failure = "boom").allowed)
        assertTrue(mail.copy(state = "expired", failure = "boom").allowed)
        assertTrue(mail.copy(state = "uncertain", failure = "boom").allowed)

        val slack = Approval(uuid1, "pending", "Post message", "Slack", "slack",
            listOf(Field("Channel", "#team-ops")), "Ready to ship.")
        assertTrue(slack.allowed)
        assertTrue(slack.copy(fields = listOf(Field("Channel", "C0123456789"))).allowed)
        listOf("#", "@", "..", ".", "#bad channel", "chan\nnel").forEach { bad ->
            assertFalse(bad, slack.copy(fields = listOf(Field("Channel", bad))).allowed)
        }
        assertFalse(safeApprovalText("hi\u0000there"))
        assertFalse(safeApprovalText("token: abc"))
    }

    private val monid = Approval(uuid1, "pending", "Check Monid", "Monid", "monid",
        listOf(Field("Tool", "check_status"), Field("App", "Monid")), "Check the workspace for new posts.")

    @Test fun completeToolApprovalsAreReviewableWithoutGuessingAnAction() {
        val card = Message(uuid2, "assistant", approval = monid)
        assertTrue(monid.allowed)
        assertEquals(ChatRow.Approval, card.row)
        assertTrue(Home(Connection.Connected).canAnswer(card))
        assertEquals("Approve", monid.label(true))
        assertEquals("Decline", monid.label(false))
        assertTrue(monid.copy(slug = "mcp-monid", fields = listOf(Field("Tool", "Check"))).allowed)
        assertTrue(monid.copy(fields = List(6) { Field("Detail $it", "Review") }).allowed)
        assertFalse(Home(Connection.Connected).canAnswer(card.copy(interaction = Interaction(uuid1, "expired"))))
        assertTrue(card.copy(text = "Sign in to continue").computerOnly)
        assertTrue(card.copy(answerChoices = choices).computerOnly)
    }

    @Test fun missingTruncatedOrAmbiguousToolProjectionsStayBlocked() {
        listOf(monid.copy(bodyCut = true), monid.copy(body = null), monid.copy(body = " "),
            monid.copy(body = "x".repeat(4001)), monid.copy(state = "unrecognized"),
            monid.copy(id = "bad/id"), monid.copy(id = ""), monid.copy(app = ""), monid.copy(slug = ""),
            monid.copy(title = "x".repeat(161)), monid.copy(app = "x".repeat(81)),
            monid.copy(fields = null), monid.copy(fields = emptyList()),
            monid.copy(fields = listOf(Field("Tool", "A"), Field("tool", "B"))),
            monid.copy(fields = listOf(Field("Tool\nAction", "Check"))),
            monid.copy(fields = listOf(Field("Tool", ""))),
            monid.copy(fields = listOf(Field("Tool", "v".repeat(1001)))),
            monid.copy(fields = List(7) { Field("Field $it", "Check") }),
            monid.copy(slug = "gmail"), monid.copy(app = "Slack"), monid.copy(app = "oUTLOOK"),
            monid.copy(slug = "Slack", app = "Slack")
        ).forEach { assertFalse(it.toString().take(160), it.allowed) }
    }

    @Test fun sensitiveToolMetadataNeverUnlocksAnApproval() {
        for (bad in listOf("Sign-in", "log_in", "OAuth", "verification code", "password", "Payment",
            "card number", "credit", "Transfer", "API_key", "Secret", "credential", "session_id=abc",
            "[redacted]", "[truncated]", "Nod and 2 more", "Bearer abc", "Ｓｉｇｎ in", "p\u200Bassword")) {
            assertFalse(bad, monid.copy(app = bad).allowed)
            assertFalse(bad, monid.copy(title = bad).allowed)
            assertFalse(bad, monid.copy(body = bad).allowed)
            assertFalse(bad, monid.copy(fields = listOf(Field(bad, "Check"))).allowed)
            assertFalse(bad, monid.copy(fields = listOf(Field("Tool", bad))).allowed)
            assertFalse(bad, monid.copy(cardQuestion = bad).allowed)
            assertFalse(bad, monid.copy(decline = bad).allowed)
        }
        assertFalse(monid.copy(slug = "mcp_payment").allowed)
    }

    @Test fun askedBecauseValidatesTrustCheckStatusAsHttpCode() {
        val failed = Approval(uuid1, "pending", "Send email", reason = "check_failed",
            trustCheck = buildJsonObject {
                put("errorClass", "ModelServiceError")
                put("status", 503)
                put("code", "decision_http")
            })
        assertEquals("The action check failed (ModelServiceError, HTTP 503, decision_http)", failed.askedBecause())
        val bogusStatus = failed.copy(trustCheck = buildJsonObject {
            put("errorClass", "Error")
            put("status", "200")
        })
        assertEquals("The action check failed (Error)", bogusStatus.askedBecause())
        val outOfRange = failed.copy(trustCheck = buildJsonObject {
            put("errorClass", "Error")
            put("status", 999)
        })
        assertEquals("The action check failed (Error)", outOfRange.askedBecause())
        val rejected = Approval(uuid1, "pending", "Send email", reason = "answer_rejected",
            trustCheck = buildJsonObject { put("rejection", "invalid_source") })
        assertEquals("The action check gave no usable answer (invalid_source)", rejected.askedBecause())
    }

    @Test fun presentationUrlsBlockPrivateAuthSensitiveAndAppPathsOnExternalFields() {
        assertEquals("https://example.com/page", previewableCardUrl("https://example.com/page#section"))
        assertEquals("https://example.com/page#section", actionCardUrl("https://example.com/page#section"))
        assertEquals("https://example.com/page", actionCardUrl("https://example.com/page#section=1"))
        assertNull(previewableCardUrl("https://example.com/confirm/order"))
        assertEquals("https://example.com/confirm/order", actionCardUrl("https://example.com/confirm/order"))
        assertNull(previewableCardUrl("https://example.com/page?code=123"))
        assertEquals("https://example.com/page?code=123", actionCardUrl("https://example.com/page?code=123"))
        assertNull(previewableCardUrl("/tasks"))
        assertEquals("/tasks", actionCardUrl("/tasks"))
        assertEquals("/usage", appPagePath("/trust"))
        assertEquals("/settings/memory", appPagePath("/memory"))
        assertEquals("/prepared/$uuid1", appPagePath("/prepared/$uuid1"))
        assertTrue(phoneAppRoute("/tasks"))
        assertTrue(phoneAppRoute("/trust"))
        assertTrue(phoneAppRoute("/apps"))
        assertTrue(phoneAppRoute("/vault"))
        assertTrue(phoneAppRoute("/settings/memory"))

        listOf(
            "http://example.com/",
            "https://user:pass@example.com/",
            "https://example.com:8443/",
            "https://example.com:80/",
            "https://example.com:/",
            "https://localhost/",
            "https://127.0.0.1/",
            "https://10.0.0.1/",
            "https://172.16.0.1/",
            "https://192.168.1.1/",
            "https://169.254.169.254/latest/meta-data/",
            "https://100.64.0.1/",
            "https://0177.0.0.1/",
            "https://2130706433/",
            "https://[::1]/",
            "https://[fe80::1]/",
            "https://[fc00::1]/",
            "https://[::ffff:127.0.0.1]/",
            "https://[64:ff9b::10.0.0.1]/",
            "https://[2001:db8::1]/",
            "https://[2002:7f00:1::]/",
            "https://[3fff::1]/",
            "https://intranet/",
            "https://nod.local/",
            "https://nod.internal/",
            "https://nod.example/",
            "https://auth.example.com/",
            "https://login.example.com/",
            "https://accounts.example.com/",
            "https://connect.composio.dev/",
            "https://example.com/oauth/authorize",
            "https://example.com/%6fauth/authorize",
            "https://example.com/vault",
            "https://example.com/payments/1",
            "https://example.com/api/artifacts/$uuid1",
            "https://example.com/page?access_token=abc",
            "https://example.com/page?api_key=abc",
            "https://example.com/page?x=" + "a".repeat(40),
            "https://example.com/page?jwt=eyJhbGciOiJIUzI1NiJ9.e30.sig",
            "https://example.com/" + "a".repeat(64),
            "https://example.com/page#access_token=abc",
            "https://example.com/" + "a".repeat(2049),
        ).forEach { bad ->
            assertFalse(bad, linkable(bad))
            assertNull(bad, previewableCardUrl(bad))
        }
        assertEquals("https://8.8.8.8/", previewableCardUrl("https://8.8.8.8/"))
        assertEquals("https://[2001:4860:4860::8888]/", previewableCardUrl("https://[2001:4860:4860::8888]/"))
    }

    @Test fun presentationCardsValidateAllFixturesAndSafetyRules() {
        val raw = javaClass.classLoader!!.getResourceAsStream("presentations-v0.11.2.json")!!
            .bufferedReader().use { it.readText() }
        val fixtures = wire.parseToJsonElement(raw).jsonArray
        assertEquals(16, fixtures.size)
        fixtures.forEach { element ->
            val card = Message("m", "assistant", presentation = element).card()
            assertNotNull("Expected card for $element", card)
        }
        assertNull(Message("m", "user", presentation = fixtures[0]).card())
        val bug = fixtures.first { it.jsonObject.text("type") == "bug-report" }
        val bugCard = Message("m", "assistant", presentation = bug).card()!!
        assertEquals("Keyboard covers chat", bugCard.body)
        assertTrue(bugCard.links.isEmpty())
        assertFalse(bugCard.toString().contains(uuid1))

        val acted = wire.parseToJsonElement("""{
            "version":1,"title":"Brief","sources":[],"type":"schedule-run",
            "scheduleId":"$uuid1","revision":2,"outcome":"failed","acted":true,"code":"model_offline","link":"server",
            "dueAt":"2026-12-16T08:00:00Z","startedAt":"2026-12-16T08:00:05Z",
            "skipped":[{"at":"2026-12-15T08:00:00Z","reason":"instruction"}],"timeZone":"UTC"
        }""")
        val runCard = Message("m", "assistant", presentation = acted).card()!!
        assertTrue(runCard.body!!.contains("outside Nod"))
        assertEquals("/settings/server", runCard.links.single().url)
        assertEquals("model_offline", runCard.fields.single { it.label == "Code" }.value)
        assertTrue(runCard.columns.single().value.contains("incomplete"))

        val draft = wire.parseToJsonElement("""{
            "version":1,"title":"Mail","sources":[],"type":"draft","status":"draft",
            "to":["a@example.com"],"body":"Hi","open":"/vault"
        }""")
        val draftCard = Message("m", "assistant", presentation = draft).card()!!
        assertEquals("Draft · not sent", draftCard.status)
        assertTrue(draftCard.links.isEmpty())

        val badApps = wire.parseToJsonElement("""{
            "version":1,"title":"Apps","sources":[],"type":"apps",
            "services":["gmail","../evil","BAD","gmail","slack","notion","linear"]
        }""")
        assertEquals(listOf("gmail", "slack", "notion"),
            Message("m", "assistant", presentation = badApps).card()!!.columns.map { it.service })

        val badRating = wire.parseToJsonElement("""{
            "version":1,"title":"Stay","sources":[],"type":"booking","status":"option","name":"Inn",
            "facts":[{"label":"Room","value":"1"}],
            "rating":{"value":6,"scale":5,"sourceLabel":"Reviews","url":"https://example.com/r"}
        }""")
        assertFalse(Message("m", "assistant", presentation = badRating).card()!!.columns.single().detail.contains("6/5"))

        val badUnknown = wire.parseToJsonElement("""{"version":2,"title":"<b>Hi</b>","action":"https://evil.example","items":[{"title":"Safe"},{"title":"<script>"}]}""")
        val fallback = Message("m", "assistant", presentation = badUnknown).card()!!
        assertEquals("Preview", fallback.title)
        assertTrue(fallback.links.isEmpty())
        assertEquals(listOf("Safe"), fallback.columns.map { it.label })

        assertFalse(Place("Bad", Double.NaN, 0.0).valid)
        assertFalse(Place("Bad", 91.0, 0.0).valid)
        assertTrue(Place("Cafe", 37.756, -122.421).valid)
    }

    @Test fun passBotRequiresTitleBodyUuidAndAssistantRole() {
        val valid = wire.parseToJsonElement("""{
            "version":1,"title":"Forward","sources":[],"type":"pass","botId":"$uuid2","body":"Check dates"
        }""")
        assertEquals(uuid2, Message("m", "assistant", presentation = valid).passBot())
        assertNull(Message("m", "user", presentation = valid).passBot())
        assertNull(Message("m", "assistant", presentation = valid, passed = true).passBot())
        val noTitle = wire.parseToJsonElement("""{
            "version":1,"title":" ","sources":[],"type":"pass","botId":"$uuid2","body":"Check dates"
        }""")
        assertNull(Message("m", "assistant", presentation = noTitle).passBot())
    }
}
