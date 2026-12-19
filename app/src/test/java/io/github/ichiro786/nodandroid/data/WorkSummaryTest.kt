package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class WorkSummaryTest {
    private val saved = Home(
        tasks = listOf(Task("1", "Buy", "queued", "", "", result = "private result")),
        schedules = listOf(Schedule("2", "Daily", true, prompt = "private prompt")),
        listUpdated = mapOf("Tasks" to 12L, "Scheduled" to 14L),
    ).summary()

    @Test fun restoresOnlySummariesAndTimestamps() {
        val json = wire.encodeToString(WorkSummary.serializer(), saved)
        assertFalse(json.contains("private"))
        val restored = Home().restore(wire.decodeFromString<WorkSummary>(json))
        assertEquals("Buy", restored.tasks.single().title)
        assertEquals("Daily", restored.schedules.single().title)
        assertEquals(saved.updated, restored.listUpdated)
        assertEquals(saved.updated.keys, restored.cached)
    }

    @Test fun neverMixesBotsOrOverwritesFreshData() {
        val other = Home(botId = "other")
        assertSame(other, other.restore(saved))
        val current = Home(listUpdated = mapOf("Tasks" to 16L))
        assertSame(current, current.restore(saved))
    }

    @Test fun cachedEmptyListIsDistinctFromMissingData() {
        val empty = Home(listUpdated = mapOf("Tasks" to 1L)).summary()
        val restored = Home().restore(empty)
        assertTrue("Tasks" in restored.cached)
        assertFalse("Scheduled" in restored.cached)
    }
}
