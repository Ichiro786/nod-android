package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ChatTruthTest {
    private val idle = Home(Connection.Connected)

    @Test fun repliesMentioningPaymentsCardsTokensOrKeysRenderVerbatim() {
        val replies = listOf(
            "Credit card interest is charged when you don't pay the full statement balance by the due date.",
            "Your card ending 4242 was declined last month; the bank said to retry the payment.",
            "Rotate the GitHub token and store it in the vault, not in the repo.",
            "Set OPENAI_API_KEY before you run the script. Never commit an API key or private key.",
            "Sign in to the dashboard, then open Billing → Checkout to see the invoice.",
        )
        for (text in replies) {
            val message = Message("m", "assistant", text, turnId = "t")
            assertFalse(text, message.computerOnly)
            assertEquals(text, ChatRow.Reply, message.row)
            assertEquals(text, message.replyText)
        }
        val streamed = Streams().append("", Event("delta", turnId = "t", text = replies[3]))
        assertEquals(replies[3], streamed.active.values.single().text)
    }

    @Test fun serverModelFailureIsPlainAndKeepsItsWordsInDetails() {
        val failure = "I couldn't finish this. Incorrect API key provided: sk-…abcd. You can find your API key in your account.\n\n" +
            "[Change the model or check its connection in Settings → Models](/settings/models)."
        val message = Message("f", "assistant", failure, turnId = "t", streamId = "model-failure:t")
        assertEquals(ChatRow.Reply, message.row)
        assertEquals(FailureKind.SignIn, message.failure()?.kind)
        assertEquals("Incorrect API key provided: sk-…abcd. You can find your API key in your account.", message.failure()?.details)
        assertFalse("sk-" in message.replyText)

        // A failed owner turn with no reply message surfaces the turn's own error text.
        val failed = Turn("t", "failed", error = "Model request failed: invalid API key", createdAt = "2026-12-15T10:00:00Z")
        val older = Turn("o", "succeeded", createdAt = "2026-12-15T09:00:00Z")
        assertEquals(failed, failedOwnerTurn(listOf(older, failed), emptyList(), emptySet()))
        assertNull(failedOwnerTurn(listOf(older, failed), listOf(message), emptySet()))
        val schedule = Turn("s", "failed", source = "schedule", error = "x", createdAt = "2026-12-15T11:00:00Z")
        assertEquals(failed, failedOwnerTurn(listOf(failed, schedule), emptyList(), emptySet()))
    }

    @Test fun decodesActivityOwnershipAndTurnErrors() {
        val snapshot = wire.decodeFromString<Snapshot>("""{"threadId":"th","messages":[],
            "turns":[{"id":"t","status":"failed","source":"user","error":"Invalid API key","createdAt":"2026-12-15T10:00:00Z","botId":null},
                     {"id":"s","status":"running","source":"schedule"}],
            "activity":[{"turnId":"s","since":"now","title":"Brief","background":true,"runId":"r","scheduleId":"sc","doing":"working"},
                        {"turnId":"k","since":"now","taskId":"task"},{"turnId":"u","since":"now","step":"Reading"}]}""")
        assertEquals("Invalid API key", snapshot.turns.first().error)
        assertFalse(snapshot.turns.last().owner)
        assertEquals(listOf(false, false, true), snapshot.activity.map { it.foreground })
        assertEquals(listOf("u"), idle.withActivity(snapshot.activity).current.map { it.turnId })
    }

    @Test fun onlyStructuredApprovalsAreComputerOnly() {
        val unknown = Message(messageUuid, "assistant", "Pay the invoice?", approval = Approval(approvalUuid, "pending", "Pay invoice", "Stripe", "stripe"))
        assertTrue(unknown.computerOnly)
        assertEquals(ChatRow.ComputerOnly, unknown.row)
        val mail = Message(messageUuid, "assistant", "Send the card details?", approval = Approval(approvalUuid, "pending", "Send email", "Gmail", "gmail",
            listOf(Field("To", "team@example.test")), "Here are the plans"))
        assertTrue(mail.computerOnly)
        assertEquals(ChatRow.ComputerOnly, mail.row)
        assertFalse(idle.canAnswer(mail))
        val ordinary = mail.copy(text = "Send the plans?")
        assertFalse(ordinary.computerOnly)
        assertEquals(ChatRow.Approval, ordinary.row)
        assertTrue(idle.canAnswer(ordinary))
    }

    @Test fun backgroundWorkDoesNotSetWorking() {
        val schedule = Step("s", "now", "Morning brief", background = true, runId = "r", scheduleId = "sc")
        val channel = Step("c", "now", "Slack reply", background = true)
        val task = Step("k", "now", "Research flights", taskId = "task-1")
        val run = Step("r", "now", "Weekly report", runId = "r2", scheduleId = "sc2")
        val busy = idle.withActivity(listOf(schedule, channel, task, run))
        assertFalse(busy.working)
        assertFalse(busy.stoppable)
        assertEquals(NodState.Idle, busy.state)
        assertTrue(busy.current.isEmpty())
        // The Activity log still records it.
        assertEquals(4, busy.activity.size)

        // Tasks working elsewhere and a background turn's stream don't count either.
        val tasks = idle.copy(tasks = listOf(Task("task-1", "Research", "working", "", "")))
        assertFalse(tasks.working)
        val streamed = busy.copy(streams = Streams().append("", Event("delta", turnId = "s", text = "Brief…")))
        assertFalse(streamed.working)
        assertTrue(streamed.canSend)

        // Schedule, event and task turns are not this chat's running turn; an owner turn is.
        val turns = listOf(Turn("s", "running", source = "schedule"), Turn("e", "running", source = "event"),
            Turn("k", "running", source = "task"), Turn("u", "running"))
        val background = backgroundTurns(turns, emptyList())
        assertEquals(setOf("u"), runningChatTurns(turns, background))
        // An owner turn routed to a task is marked by its activity and stops counting.
        assertEquals(emptySet<String>(), runningChatTurns(turns, background + backgroundTurns(turns, listOf(Step("u", "now", taskId = "t")))))

        val mine = idle.withActivity(listOf(Step("u", "now", "Reading your calendar"), schedule))
        assertTrue(mine.working)
        assertTrue(mine.stoppable)
        assertEquals("Reading your calendar", mine.step)
        assertEquals(NodState.Working, mine.state)
    }

    @Test fun composerStaysEnabledWithPendingComputerOnlyItems() {
        val restricted = Message(messageUuid, "assistant", "Approve on your computer",
            approval = Approval(approvalUuid, "pending", "Use a saved sign-in", "", ""))
        assertTrue(restricted.pending && restricted.computerOnly)
        val home = idle.copy(messages = listOf(restricted))
        assertTrue(home.canSend)
        assertFalse(home.canAnswer(restricted))
        val unsupported = home.copy(messages = listOf(Message(messageUuid, "assistant", kind = "future", answerChoicesPending = true,
            answerChoices = Choices(listOf(Option(optionUuid(0), "A")), false))))
        assertTrue(unsupported.canSend)

        // A pending payment keeps the composer open but never lets a security code through.
        val payment = home.copy(verification = setOf("t"))
        assertTrue(payment.canSend)
        for (code in listOf("123", "4 2 1 9", "cvc 7 7 1", "my code is 0042")) assertTrue(code, payment.refusesCode(code))
        for (text in listOf("hi", "cancel that payment", "what is my card's due date?")) assertFalse(text, payment.refusesCode(text))
        assertFalse(home.refusesCode("123"))

        // It locks only while this chat's own message is sending or its reply is streaming.
        val sending = home.copy(outgoing = listOf(Message("o", "user", "hi")))
        assertFalse(sending.canSend)
        assertTrue(sending.copy(failedSends = setOf("o")).canSend)
        assertFalse(home.copy(streams = Streams().append("", Event("delta", turnId = "u", text = "Hel"))).canSend)
        assertFalse(home.copy(connection = Connection.Offline).canSend)
    }
}
