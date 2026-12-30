package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class WorkTest {
    @Test fun recurringSchedulesSendOnlyValidDistinctAccountIds() {
        val id = "00000000-0000-4000-8000-000000000001"
        fun body(vararg ids: String) = scheduleBody("Inbox", "Summarize", null,
            ScheduleTiming(Frequency.Weekdays, "09:00", "UTC"), Instant.EPOCH, watchIds = ids.toList())
        assertEquals(JsonArray(listOf(JsonPrimitive(id))), body(id)?.get("watch"))
        assertNull(body(id, id))
        assertNull(body("invalid"))
        assertNull(body()?.get("watch"))
    }
    @Test fun weekdaysPreviewSkipsWeekendInScheduleTimeZone() {
        val timing = ScheduleTiming(Frequency.Weekdays, "09:00", "America/New_York")
        val now = Instant.parse("2026-12-18T15:00:00Z")
        assertEquals("0 9 * * 1-5", timing.fields(now)?.get("cron")?.jsonPrimitive?.content)
        assertEquals(Instant.parse("2026-12-21T14:00:00Z"), timing.estimate(now))
    }

    @Test fun onceRejectsNonexistentClockTimeAndSerializesUnambiguousInstant() {
        val now = Instant.parse("2026-02-01T00:00:00Z")
        val timing = ScheduleTiming(Frequency.Once, "02:30", "America/New_York", date = "2026-03-08")
        assertNull(timing.fields(now))
        assertNull(timing.copy(date = "2026-11-01", time = "01:30").fields(now))
        val fields = timing.copy(time = "03:30").fields(now)!!
        assertEquals(JsonPrimitive("2026-03-08T07:30:00Z"), fields["runAt"])
        assertEquals(JsonNull, fields["cron"])
    }

    @Test fun savedCustomTimingIsPreservedAndEditCarriesRevision() {
        val schedule = Schedule("id", "Check news", true, prompt = "Read updates",
            cron = "0 8,18 * * *", timeZone = "Europe/London", revision = 7)
        val timing = schedule.timing()
        assertEquals(Frequency.Custom, timing.frequency)
        val unchanged = scheduleBody("News", schedule.prompt, schedule, timing,
            Instant.parse("2026-12-15T00:00:00Z"))!!
        assertEquals(setOf("title", "expectedRevision"), unchanged.keys)
        assertEquals(JsonPrimitive(7), unchanged["expectedRevision"])
        assertNull(scheduleBody(schedule.title, schedule.prompt, schedule, timing.copy(date = "2026-12-17"),
            Instant.parse("2026-12-15T00:00:00Z")))
    }

    @Test fun onlyRecordedCardUsesAndSignInsMatchThoseFilters() {
        val use = VaultUse("id", "2026-12-15T10:00:00Z", "card", "shop", "Buy lamp", "payment")
        assertEquals(ActivityFilter.Cards, use.filter)
        assertEquals(ActivityFilter.SignIns, use.copy(action = "session").filter)
        assertEquals(ActivityFilter.All, use.copy(action = "held", itemKind = "card").filter)
    }

    @Test fun limitsAllowClearingAndRejectFractionalCents() {
        assertEquals(JsonNull, limitValue(""))
        assertEquals(JsonPrimitive(25.5), limitValue("25.50"))
        assertNull(limitValue("1.005"))
        assertNull(limitValue("0.99"))
    }
    @Test fun savedPastOneOffCanBeRenamedWithoutRescheduling() {
        val schedule = Schedule("id", "Check", false, prompt = "Read updates", kind = "once",
            runAt = "2026-12-14T10:00:03Z", revision = 2)
        val now = Instant.parse("2026-12-15T00:00:00Z")
        val payload = scheduleBody("Check again", schedule.prompt, schedule, schedule.timing(), now)!!
        assertFalse("runAt" in payload)
        assertNull(scheduleBody("Check", schedule.prompt, schedule.copy(revision = null), schedule.timing(), now))
    }

    @Test fun clearingWatchSendsNullOnlyForRecurringWatchedSchedules() {
        val now = Instant.parse("2026-12-15T00:00:00Z")
        val watched = Schedule("id", "Inbox digest", true, prompt = "Summarize mail",
            cron = "0 9 * * *", timeZone = "UTC", revision = 4, watch = listOf("conn-1"))
        val timing = watched.timing()

        assertNull(scheduleBody(watched.title, watched.prompt, watched, timing, now, clearWatch = false))
        val cleared = scheduleBody(watched.title, watched.prompt, watched, timing, now, clearWatch = true)!!
        assertEquals(setOf("watch", "expectedRevision"), cleared.keys)
        assertEquals(JsonNull, cleared["watch"])
        assertEquals(JsonPrimitive(4), cleared["expectedRevision"])

        val onceTiming = ScheduleTiming(Frequency.Once, "10:00", "UTC", date = "2026-12-20")
        val switchedToOnce = scheduleBody(watched.title, watched.prompt, watched, onceTiming, now, clearWatch = true)!!
        assertFalse("watch" in switchedToOnce)

        assertNull(scheduleBody(watched.title, watched.prompt, watched.copy(watch = null), timing, now, clearWatch = true))
    }

}
