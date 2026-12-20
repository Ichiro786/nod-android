package io.github.ichiro786.nodandroid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListSyncTest {
    private val none = emptySet<String>()
    private val brief = Schedule("s1", "Morning brief", enabled = true, botId = "b")

    /** A sync that has fetched both lists once, at time 0. */
    private fun settled(schedules: List<Schedule> = listOf(brief)) = ListSync(maxTaskAgeMs = 60_000).apply {
        assertTrue(planTasks(none, 0))
        tasksFetched(none, 0)
        assertTrue(planRuns(schedules, none))
        runsFetched(schedules, none)
    }

    @Test fun hiddenTasksAreNotRefetchedEveryRefresh() {
        val sync = settled()
        assertFalse(sync.planTasks(none, 1_000))
        assertFalse(sync.planTasks(none, 59_999))
    }

    @Test fun hiddenTasksRefetchWhenStale() {
        assertTrue(settled().planTasks(none, 60_000))
    }

    @Test fun taskTurnChangesRefetchTasks() {
        val sync = settled()
        assertTrue(sync.planTasks(setOf("t1:running"), 1_000))
        sync.tasksFetched(setOf("t1:running"), 1_000)
        assertFalse(sync.planTasks(setOf("t1:running"), 2_000))
        assertTrue(sync.planTasks(setOf("t1:succeeded"), 3_000))
    }

    @Test fun watchedTasksRefetchEveryRefreshUntilTheLastWatcherLeaves() {
        val sync = settled()
        sync.watch(TasksList)
        sync.watch(TasksList)
        assertTrue(sync.planTasks(none, 1_000))
        sync.unwatch(TasksList)
        assertTrue(sync.watching(TasksList))
        assertTrue(sync.planTasks(none, 1_000))
        sync.unwatch(TasksList)
        assertFalse(sync.watching(TasksList))
        assertFalse(sync.planTasks(none, 1_000))
        // An extra unwatch never goes negative or starts watching.
        sync.unwatch(TasksList)
        assertFalse(sync.watching(TasksList))
    }

    @Test fun aForcedFetchIsUsedOnce() {
        val sync = settled()
        sync.forceAll()
        assertTrue(sync.planTasks(none, 1_000))
        assertFalse(sync.planTasks(none, 1_000))
        assertTrue(sync.planRuns(listOf(brief), none))
        assertFalse(sync.planRuns(listOf(brief), none))
    }

    @Test fun failedFetchesRetryOnTheNextRefresh() {
        val sync = settled()
        sync.forceAll()
        assertTrue(sync.planTasks(none, 1_000))
        sync.tasksFailed()
        assertTrue(sync.planTasks(none, 2_000))
        assertTrue(sync.planRuns(listOf(brief), none))
        sync.runsFailed()
        assertTrue(sync.planRuns(listOf(brief), none))
    }

    @Test fun runsFollowSchedulesAndScheduleTurns() {
        val sync = settled()
        assertFalse(sync.planRuns(listOf(brief), none))
        // A run updates the schedule's lastRun.
        val ran = brief.copy(lastRun = Run("s1", "succeeded", "2026-12-16T07:00:00Z", messageId = "m1"))
        assertTrue(sync.planRuns(listOf(ran), none))
        sync.runsFetched(listOf(ran), none)
        assertFalse(sync.planRuns(listOf(ran), none))
        // The onboarding brief is hidden from /schedules: only its schedule turn shows it ran.
        assertTrue(sync.planRuns(listOf(ran), setOf("r1:succeeded")))
    }

    @Test fun watchedScheduledRefetchesRuns() {
        val sync = settled()
        sync.watch(ScheduledList)
        assertTrue(sync.planRuns(listOf(brief), none))
        sync.unwatch(ScheduledList)
        assertFalse(sync.planRuns(listOf(brief), none))
    }

    @Test fun resetForgetsFetchesButKeepsWatchers() {
        val sync = settled()
        sync.watch(ScheduledList)
        sync.reset()
        assertTrue(sync.watching(ScheduledList))
        assertTrue(sync.planTasks(none, 1_000))
        assertTrue(sync.planRuns(listOf(brief), none))
    }

    @Test fun workSignatureKeepsOnlyThisChatsTurnsOfTheSource() {
        val turns = listOf(
            Turn("a", "running", botId = "b", source = "task"),
            Turn("b", "queued", botId = "other", source = "task"),
            Turn("c", "running", botId = "b", source = "user"),
            Turn("d", "succeeded", botId = "b", source = "schedule"),
        )
        assertEquals(setOf("a:running"), workSignature(turns, "b", "task"))
        assertEquals(setOf("d:succeeded"), workSignature(turns, "b", "schedule"))
        assertEquals(none, workSignature(turns, null, "task"))
    }
}
