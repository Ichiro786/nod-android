package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.spendNotes
import io.github.ichiro786.nodandroid.ui.screens.toReview
import org.junit.Assert.*
import org.junit.Test

/** Reduced fixtures from nod-v0.11.4 src/shared/{contracts,trust,account,task-status}.ts, next to what v0.11.2 sends. */
class Host0114Test {
    private fun task(extra: String) = wire.decodeFromString<Task>(
        """{"id":"t","title":"Trip","status":"cancelled","now":"Cancelled","createdAt":"","updatedAt":""$extra}""")
    private fun run(extra: String) = wire.decodeFromString<Run>("""{"scheduleId":"s","status":"done","createdAt":""$extra}""")
    private fun approval(extra: String) = wire.decodeFromString<Approval>(
        """{"id":"a","state":"pending","title":"Send email"$extra}""")

    @Test fun aStoppedTaskSaysWhy() {
        assertEquals("You dismissed its question.", task(""","cancelReason":"question_dismissed"""").headline)
        assertEquals("Booked two rooms", task(""","cancelReason":"owner_stopped","result":"Booked two rooms"""").headline)
        // v0.11.2 has no field, and a stopped task from before the upgrade carries null.
        assertEquals("Cancelled", task("").headline)
        assertEquals("Cancelled", task(""","cancelReason":null""").headline)
        assertEquals("Cancelled", task(""","cancelReason":"added_later"""").headline)
        // A reopened task never keeps an old stop reason.
        assertEquals("Reading", task(""","cancelReason":"owner_stopped"""").copy(status = "working", now = "Reading").headline)
    }

    @Test fun anApprovalSaysWhyNodAsked() {
        assertEquals("One of your rules asks first", approval(""","reason":"rule"""").askedBecause())
        assertEquals("The action check failed (TimeoutError, HTTP 504, decision_http)", approval(
            ""","reason":"check_failed","trustCheck":{"errorClass":"TimeoutError","status":504,"code":"decision_http"}""").askedBecause())
        assertEquals("The action check gave no usable answer (out_of_range)", approval(
            ""","reason":"answer_rejected","trustCheck":{"rejection":"out_of_range"}""").askedBecause())
        assertNull(approval("").askedBecause())
        assertNull(approval(""","reason":"added_later"""").askedBecause())
        assertEquals("The action check failed", approval(""","reason":"check_failed","trustCheck":"odd"""").askedBecause())
        // Only code-shaped values are shown.
        assertEquals("The action check failed", approval(
            ""","reason":"check_failed","trustCheck":{"errorClass":"see https://x"}""").askedBecause())
    }

    @Test fun aReasonNeverMakesAnApprovalActionable() {
        assertFalse(approval(""","reason":"rule"""").allowed)
    }

    @Test fun aRunSaysWhereItsResultWent() {
        fun label(json: String) = run(""","delivery":$json""").delivery?.label()
        assertEquals("Sent to Telegram", label("""{"target":"telegram","result":"sent","reason":null}"""))
        assertEquals("Didn’t reach WhatsApp: the chat app’s reply window closed",
            label("""{"target":"whatsapp","result":"blocked","reason":"reply_window_closed"}"""))
        assertEquals("Didn’t reach Telegram", label("""{"target":"telegram","result":"blocked","reason":"added_later"}"""))
        assertEquals("Your chat app didn’t confirm delivery", label("""{"target":"web","result":"not_confirmed","reason":null}"""))
        assertEquals("Shown in Nod only", label("""{"target":"web","result":"not_routed","reason":null}"""))
        assertNull(label("""{"target":"web","result":"nothing_sent","reason":null}"""))
        assertNull(run("").delivery)
        assertNull(run(""","delivery":null""").delivery)
        assertTrue(run(""","modelFailed":true,"error":"HTTP 429"""").modelFailed)
        assertFalse(run("").modelFailed)
    }

    @Test fun spendingSplitsOnlyWhenTheServerReportsIt() {
        val old = wire.decodeFromString<TrustView>("""{"month":{"spentUsd":12,"backgroundUsd":4,"outside":[]},
            "preparation":{"monthlyUsd":5,"spentUsd":4,"reached":false}}""")
        assertEquals(emptyList<String>(), spendNotes(old))
        val now = wire.decodeFromString<TrustView>("""{"month":{"spentUsd":12,"proactiveUsd":4,"unpriced":true},
            "preparation":{"monthlyUsd":5,"spentUsd":5,"reached":true,"exhausted":true}}""")
        val notes = spendNotes(now)
        assertEquals(3, notes.size)
        assertTrue(notes[0], notes[0].contains("8") && notes[0].endsWith("proactive work"))
        assertEquals("Proactive work is paused until next month.", notes[1])
        assertTrue(notes[2].startsWith("Doesn’t include usage"))
    }

    @Test fun retentionIsUnknownOnAnOlderServer() {
        assertNull(wire.decodeFromString<OwnerSettings>("""{"usageData":false,"traces":false}""").toolOutputRetentionDays)
        assertEquals(30, wire.decodeFromString<OwnerSettings>(
            """{"usageData":false,"traces":false,"toolOutputRetentionDays":30}""").toolOutputRetentionDays)
    }

    @Test fun anActedScheduleCardStillParses() {
        val message = """{"type":"schedule-run","version":1,"title":"Invoice sweep","outcome":"failed","acted":true,
            "reason":"The model stopped answering"}"""
        val card = wire.parseToJsonElement(message) as kotlinx.serialization.json.JsonObject
        val shown = checkNotNull(Message("m", "assistant", presentation = card).card())
        assertTrue(shown.body.orEmpty().contains("may already have done something"))
        assertFalse(checkNotNull(Message("m", "assistant", presentation = kotlinx.serialization.json.JsonObject(card - "acted")).card())
            .body.orEmpty().contains("may already"))
    }

    @Test fun onlyUnconfirmedNotesAskForReview() {
        val view = wire.decodeFromString<MemoryView>("""{"saving":true,"sensitive":false,"notes":[
            {"path":"about/a","area":"about","text":"A","status":"tentative","updated":""},
            {"path":"about/b","area":"about","text":"B","status":"stated","updated":""},
            {"path":"about/c","area":"about","text":"C","status":"tentative","updated":""}],"archive":[],"skills":[],"addedSkills":[],"skillArchive":[]}""")
        assertEquals(listOf("A", "C"), view.toReview(emptySet()).map { it.text })
        assertEquals(listOf("C"), view.toReview(setOf("about/a")).map { it.text })
    }
}
