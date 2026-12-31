package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    private val key = "a".repeat(43)
    private val link = "nodpair://v1?u=https%3A%2F%2Fhome.example%3A443&t=$key"

    @Test fun pairingReportsEachInvalidFieldWithoutEchoingCredentials() {
        val invalid = Pairing.validate("http://home.example", "short")
        assertNull(invalid.pair)
        assertNotNull(invalid.errors.address)
        assertNotNull(invalid.errors.token)
        assertNull(Pairing.validate("https://home.example", "short").errors.address)
        assertNull(Pairing.validate("https://home.example/path", key).errors.token)
        val exposed = Pairing.validate("https://$key.example", key)
        assertNull(exposed.pair)
        assertNotNull(exposed.errors.address)
        assertFalse(exposed.toString().contains(key))
    }

    @Test fun pairingProbeDistinguishesTokenAddressAndConnectionFailures() {
        assertNotNull(pairingProbeError(401).token)
        assertNotNull(pairingProbeError(403).address)
        assertNotNull(pairingProbeError(302).connection)
        assertNotNull(pairingProbeError(null).connection)
        assertNull(pairingProbeError(null).token)
        assertNull(pairingProbeError(null).address)
    }

    @Test fun todayUsesThePhonesCalendarDayAndSkipsUnparseableDates() {
        val day = LocalDate.parse("2026-12-15")
        val zone = ZoneId.of("America/Los_Angeles")
        val task = Task("1", "A task", "done", "", "2026-12-16T05:00:00Z")
        assertTrue(task.showsToday(day, zone))
        assertFalse(task.showsToday(day.plusDays(1), zone))
        assertFalse(task.copy(updatedAt = "unknown").showsToday(day, zone))
        for (status in listOf("needs_you", "working", "queued")) {
            assertTrue(task.copy(status = status).showsToday(day.plusDays(1), zone))
        }
    }

    @Test fun pairingRequiresJustAnHttpsOriginAndOneValidKey() {
        val pair = Pairing.parse(link)!!
        assertEquals("https://home.example", pair.origin)
        assertFalse(pair.toString().contains(key))
        assertNull(Pairing.parse("$link&t=$key"))
        assertNull(Pairing.parse(link.dropLast(1)))
        assertNull(Pairing.parse(link.replace("v1", "v2")))
        for (url in listOf("http://home", "https://x@y", "https://a/path", "https://a?query", "https://a#x", "https://a:65536")) {
            assertNull(Pairing.create(url, key))
        }
        assertNotNull(Pairing.create("https://home:4310/", key))
    }

    @Test fun chunksAppendUntilClosedAndNeverCrossChats() {
        val event = Event("delta", "main", "turn", "s", text = "Hi")
        val streams = Streams().append("main", event)
        assertEquals(streams, streams.append("different", event))
        assertEquals(streams, streams.append("main", event.copy(botId = "b")))
        assertEquals(streams, streams.append("main", event.copy(turnId = "other")))
        assertEquals("Hi!", streams.append("main", event.copy(text = "!")).active["s"]?.text)
        val closed = streams.append("main", event.copy(done = true))
        assertTrue(closed.append("main", event).active.isEmpty())
        assertTrue(streams.retire(listOf("s")).active.isEmpty())
    }

    private val mail = Approval(approvalUuid, "pending", "Send email", "Gmail", "gmail",
        fields = listOf(Field("To", "blocked@example.test")), body = "Synthetic body awaiting confirmation.")

    @Test fun delegatedDraftUsesItsOwningChatAndFullPreview() {
        // nod-v0.11.2 tests/approvals-application-cases.ts, server-owned draft confirmation.
        val message = wire.decodeFromString<Message>("""{"id":"$messageUuid","role":"assistant",
            "speakerBotId":"$botUuid","speakerName":"Ada","approval":{"id":"$approvalUuid","state":"pending",
            "app":"Gmail","slug":"gmail","title":"Save this draft","fields":[
            {"label":"To","value":"blocked@example.test"},{"label":"Subject","value":"Synthetic reviewed email"}],
            "body":"Synthetic body awaiting confirmation."}}""")
        assertEquals(ChatRow.Approval, message.row)
        assertTrue(Home(Connection.Connected).canAnswer(message))
        assertFalse(Home(Connection.Connected, botId = botUuid).canAnswer(message))
        assertTrue(mail.copy(app = "Outlook", slug = "outlook").allowed)
        assertFalse(mail.copy(app = "Outlook").allowed)
    }

    @Test fun approvalsRequireCompleteKnownDestinations() {
        assertFalse(mail.copy(fields = null).allowed)
        assertFalse(mail.copy(fields = emptyList()).allowed)
        assertFalse(mail.copy(fields = listOf(Field("Subject", "Hi"))).allowed)
        assertFalse(mail.copy(fields = mail.fields!! + Field("To", "other@example.test")).allowed)
        for (bad in listOf("", "unknown", "[redacted]", "a@b.test and 2 more", "a@b.test, missing")) {
            assertFalse(mail.copy(fields = listOf(Field("To", bad))).allowed)
        }
        assertFalse(mail.copy(state = "unknown").allowed)
        assertFalse(mail.copy(failure = "Failed").allowed)
        assertFalse(mail.copy(decline = "[redacted]").allowed)
        assertFalse(mail.copy(cardQuestion = "Use a saved sign-in?").allowed)
        for (bad in listOf(null, "", "Bearer abc", "sk-abcdefghijklmnop", "[redacted]", "note [truncated]")) {
            assertFalse(mail.copy(body = bad).allowed)
        }
    }

    @Test fun ambiguousAndSensitiveApprovalsStayOnDesktop() {
        assertTrue(mail.allowed)
        assertEquals("Send", mail.label(true))
        assertEquals("Cancel", mail.label(false))
        assertFalse(mail.copy(app = "", slug = "").allowed)
        assertFalse(mail.copy(body = "Your password").allowed)
        for (title in listOf("Use a saved sign-in", "Pay invoice", "Unlock vault", "Send card number", "Do something")) {
            assertFalse(mail.copy(title = title).allowed)
        }
    }

    @Test fun choiceTextIsCanonicalInServerOrder() {
        val choices = Choices(listOf(Option(optionUuid(0), " A ", "a"), Option(optionUuid(1), "B", " detail ")), true)
        assertEquals("A\nB: detail\nMore", choices.answer(listOf(optionUuid(1), optionUuid(0)), " More ")?.text)
        assertNull(choices.copy(multiple = false).answer(listOf(optionUuid(0)), "More"))
        assertNull(choices.answer(listOf(optionUuid(2)), ""))
    }

    @Test fun posePriority() {
        val all = Home(Connection.Connected, verification = setOf("v"), current = listOf(Step("t", "now", "Reading")), turns = setOf("t"), finished = true)
        assertEquals(NodState.Asleep, all.copy(connection = Connection.Offline).state)
        assertEquals(NodState.NeedsYou, all.state)
        assertEquals(NodState.Working, all.copy(verification = emptySet()).state)
        assertEquals(NodState.Thinking, all.copy(verification = emptySet(), current = emptyList()).state)
        assertEquals(NodState.Done, Home(Connection.Connected, finished = true).state)
        assertEquals(NodState.Idle, Home(Connection.Connected).state)
    }

    @Test fun pairingRejectsAmbiguousLinks() {
        assertNull(Pairing.parse("$link#fragment"))
        assertNull(Pairing.parse(link.replace("v1", "attacker@v1")))
        assertNull(Pairing.parse(link.replace("%3A443", "%3A")))
        assertEquals("https://home.example:4310", Pairing.parse("nodpair://v1?t=$key&u=https://HOME.example:4310/")?.origin)
    }

    @Test fun implicitThreadAndStreamUseCurrentTurn() {
        val delta = Event("delta", turnId = "abc", text = "Hi")
        val streams = Streams().append("thread", delta)
        assertEquals("Hi", streams.active["turn:abc"]?.text)
        assertTrue(streams.append("thread", delta.copy(done = true)).active.isEmpty())
        assertEquals(streams, streams.append("thread", delta.copy(turnId = "")))
    }

    @Test fun onlyPendingSafeCardsCanBeAnsweredOnce() {
        val message = Message(messageUuid, "assistant", approval = mail)
        val home = Home(Connection.Connected, messages = listOf(message))
        assertTrue(home.canAnswer(message))
        assertFalse(home.copy(submitting = setOf(messageUuid)).canAnswer(message))
        assertFalse(home.copy(answered = mapOf(messageUuid to "Send")).canAnswer(message))
        assertFalse(home.copy(connection = Connection.Offline).canAnswer(message))
        assertFalse(home.canAnswer(message.copy(approval = mail.copy(state = "done"))))
        assertFalse(home.canAnswer(message.copy(kind = "future")))
        assertFalse(home.canAnswer(message.copy(approval = mail.copy(title = "Use a saved sign-in"))))
        val payment = home.copy(verification = setOf("t"))
        // Chat stays open during a payment verification; only the code itself is kept off the phone.
        assertTrue(payment.canSend)
        assertTrue(payment.refusesCode("123"))
        assertFalse(payment.canAnswer(message))
        assertEquals(NodState.NeedsYou, payment.state)
    }

    @Test fun repositoryPoseTracksLiveActivityAndClosedQuestions() {
        val idle = Home(Connection.Connected)
        val question = Message(messageUuid, "assistant", answerChoices = Choices(listOf(Option(optionUuid(0), "A")), false),
            answerChoicesPending = true, interaction = Interaction(interactionUuid, "selected"))
        assertEquals(NodState.Idle, idle.copy(messages = listOf(question)).state)
        assertEquals(NodState.Thinking, idle.copy(turns = setOf("t")).state)
        assertEquals(NodState.Working, idle.withActivity(listOf(Step("t", "now"))).state)
        assertEquals(NodState.Done, idle.copy(finished = true).state)
        assertEquals(NodState.Asleep, idle.copy(connection = Connection.Offline).state)
    }

    @Test fun genericVerbsDoNotAuthorizePaymentsOrSecrets() {
        val action = mail
        for (title in listOf("Send money", "Create a wire transfer", "Send API key", "Send invoice", "Create something")) {
            assertFalse(action.copy(title = title).allowed)
        }
        assertFalse(action.copy(body = "API key for the deployment").allowed)
        assertFalse(action.copy(slug = "unknown").allowed)
        assertTrue(action.copy(title = "Reply to thread").allowed)
        assertEquals("Skip this step", action.copy(fields = null).label(false, task = true))
    }

    @Test fun unscopedPendingIdsAloneDoNotFlagMainChat() {
        val home = Home(Connection.Connected, pendingQuestions = setOf(messageUuid))
        assertFalse(home.needsYou)
        assertEquals(NodState.Idle, home.state)
    }

    @Test fun interactionOnlyForPureSelections() {
        val target = "6851639f-58da-4787-be1c-ff848b37d5a1"
        val options = Choices(listOf(Option(optionUuid(0), "A"), Option(optionUuid(1), "B")), true)
        val question = Message(messageUuid, "assistant", answerChoices = options, answerChoicesPending = true,
            interaction = Interaction(target, "open"))
        val pure = options.answer(listOf(optionUuid(1)), "")!!
        assertEquals(target, question.selectionTarget(pure))
        assertNull(question.copy(interaction = Interaction("i", "open")).selectionTarget(pure))
        assertNull(question.copy(interaction = null).selectionTarget(pure))
        assertNull(question.selectionTarget(options.answer(listOf(optionUuid(1)), "extra")!!))
        assertNull(question.selectionTarget(options.answer(emptyList(), "custom")!!))
    }

    @Test fun restoredAnswersLockAndRetainServerSelection() {
        val answer = Message(messageUuid, "assistant", answerChoicesPending = true,
            answerChoices = Choices(listOf(Option(optionUuid(1), "B")), true),
            choiceAnswer = ChoiceAnswer(listOf(optionUuid(1)), "my note"))
        assertFalse(answer.openQuestion)
        assertEquals(listOf(optionUuid(1)), answer.selectedIds)
        assertFalse(answer.copy(text = "Here is some Kotlin code").computerOnly)
        assertFalse(answer.copy(text = "Enter your one-time code").computerOnly)
    }

    @Test fun successfulTurnOnlyPopsOnceEvenIfItFinishedBetweenSnapshots() {
        val active = Home(Connection.Connected, thread = "main", turns = setOf("a"))
        assertFalse(active.justSucceeded(listOf(Turn("a", "cancelled"))))
        assertTrue(active.justSucceeded(listOf(Turn("a", "succeeded"))))
        val sent = active.copy(turns = emptySet(), outgoing = listOf(Message("id", "user")))
        val saved = listOf(Message("id", "user", turnId = "b"))
        assertTrue(sent.justSucceeded(listOf(Turn("b", "succeeded")), saved))
        assertFalse(sent.copy(outgoing = emptyList()).justSucceeded(listOf(Turn("b", "succeeded")), saved))
    }

    @Test fun frameBatchIgnoresLateAndCrossTurnChunks() {
        val first = Event("delta", "main", "a", "s", text = "One")
        val second = first.copy(turnId = "b", streamId = "other", text = "Two")
        val merged = Streams().appendFrame("main", listOf(
            first, second, first.copy(text = "!"), second.copy(turnId = "a"),
            second.copy(done = true), second,
        ))
        assertEquals(mapOf("s" to Stream("a", "One!")), merged.active)
    }

    @Test fun approvalRetryIdIsStableAndBoundToTheDecision() {
        val approval = Approval(approvalUuid, "pending", "Send email", "Gmail", "gmail")
        val key = approval.clientId(messageUuid, true)
        assertEquals(key, approval.copy().clientId(messageUuid, true))
        assertNotEquals(key, approval.clientId(messageUuid, false))
        assertNotEquals(key, approval.copy(id = interactionUuid).clientId(messageUuid, true))
        assertNotEquals(key, approval.clientId(botUuid, true))
    }
}
