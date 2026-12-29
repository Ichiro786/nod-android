package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.cadence
import io.github.ichiro786.nodandroid.ui.screens.upcoming
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WorkWordsTest {
    private val now = Instant.parse("2026-12-29T10:00:00Z")
    private val utc = ZoneId.of("UTC")
    private fun task(title: String, status: String = "working") = wire.decodeFromString<Task>(
        """{"id":"$title","title":"$title","status":"$status","now":"","createdAt":"2026-12-29T09:00:00Z","updatedAt":"2026-12-29T09:00:00Z"}""")

    @Test fun nextRunReadsLikeADay() {
        assertTrue(upcoming("2026-12-29T16:00:00Z", now, utc).startsWith("today "))
        assertTrue(upcoming("2026-12-30T16:00:00Z", now, utc).startsWith("tomorrow "))
        assertTrue(upcoming("2027-01-01T16:00:00Z", now, utc).startsWith("Fri "))
        assertTrue(upcoming("2027-02-01T16:00:00Z", now, utc).startsWith("Feb 1, 2027 "))
        assertEquals("time unavailable", upcoming("soon", now, utc))
    }

    @Test fun rhythmReadsInWords() {
        assertTrue(ScheduleTiming(Frequency.Weekdays, "08:00").cadence().startsWith("Weekdays at 8:00"))
        assertTrue(ScheduleTiming(Frequency.Weekly, "16:00", day = "5").cadence().startsWith("Fridays at"))
        assertTrue(ScheduleTiming(Frequency.Weekly, "16:00", day = "0").cadence().startsWith("Sundays at"))
        assertEquals("Custom timing", ScheduleTiming(Frequency.Custom, cron = "*/5 * * * *").cadence())
    }

    @Test fun liveViewNeedsProofItIsThisTask() {
        val mine = task("Book"); val other = task("Prep")
        val page = CurrentBrowser("b", "Find me a dentist", "running")
        assertTrue(page.shows(mine, listOf(mine), null))
        assertFalse(page.shows(mine, listOf(mine, other), null))
        assertTrue(page.shows(mine, listOf(mine, other), "Find me a dentist"))
        assertFalse(page.copy(status = "completed").shows(mine, listOf(mine), null))
        assertFalse(page.shows(task("Book", "done"), listOf(mine), null))
    }
}
