package io.github.ichiro786.nodandroid.data

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class PhoneAlertsTest {
    private val task = Task("id", "private", "done", "", "")

    @Test fun transitionsUseSeparateKeysWithoutContent() {
        val items = alerts(listOf(task, task), emptyList(), false)
        assertEquals(listOf(Alert("task:id:done", DONE, "id")), items)
        assertEquals(ERRORS, alerts(listOf(task.copy(status = "failed")), emptyList(), false).single().channel)
        assertTrue(alerts(listOf(task.copy(status = "working")), emptyList(), false).isEmpty())
    }

    @Test fun approvalDisappearsWhenResolved() {
        val a = Approval("a", "pending", "private")
        val m = Message("m", "assistant", approval = a)
        assertEquals("approval:a", alerts(emptyList(), listOf(m), false).single().key)
        assertTrue(alerts(emptyList(), listOf(m.copy(approval = a.copy(state = "done"))), false).isEmpty())
    }

    @Test fun overnightQuietHoursRespectZoneAndBoundary() {
        val p = PhonePreferences(timeZone = "Asia/Kolkata")
        assertTrue(p.quiet(Instant.parse("2026-12-19T16:30:00Z")))
        assertFalse(p.quiet(Instant.parse("2026-12-20T02:30:00Z")))
        assertFalse(p.copy(quietEnd = "22:00").quiet(Instant.parse("2026-12-19T16:30:00Z")))
    }
}
