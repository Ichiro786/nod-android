package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class TaskDetailTest {
    @Test fun decodesTaskDetailEventsDelegationAndRevision() {
        val record = wire.decodeFromString<TaskRecord>("""{
            "task":{"id":"t","title":"Book","status":"working","createdAt":"2026-12-29T09:00:00Z",
                "updatedAt":"2026-12-29T09:01:00Z","closedAt":null,"revision":4,"appliedRevision":3,
                "delegation":{"messageId":"m","resultId":null,"name":"Travel","parentId":"p"},
                "botId":"b"},
            "events":[
                {"id":"e1","type":"tool_complete","summary":"Read page","site":"shop.example","runId":"r1",
                    "parentRunId":"p1","createdAt":"2026-12-29T09:00:30Z"},
                {"id":"e2","type":"step","summary":"Book it","site":null,"runId":null,"parentRunId":null,
                    "createdAt":"2026-12-29T09:00:40Z"}]
        }""")
        assertEquals("Travel", record.task.delegation?.name)
        assertEquals("p", record.task.delegation?.parentId)
        assertNull(record.task.delegation?.resultId)
        assertEquals(4, record.task.revision)
        assertEquals(3, record.task.appliedRevision)
        assertFalse(record.task.closed)
        assertEquals("p1", record.events.first().parentRunId)
        assertEquals("r1", record.events.first().runId)
    }

    @Test fun groupsConsecutiveToolEventsButKeepsStepsAndHelpersApart() {
        val events = listOf(
            TaskEvent("1", "tool_complete", "Read page", "shop.example", "1", parentRunId = null),
            TaskEvent("2", "tool_complete", "Read page", "shop.example", "2", parentRunId = null),
            TaskEvent("3", "tool_complete", "Read page", "shop.example", "3", parentRunId = "p"),
            TaskEvent("4", "tool_complete", "Read page", "shop.example", "4", parentRunId = "p"),
            TaskEvent("5", "step", "Book it", null, "5"),
            TaskEvent("6", "step", "Book it", null, "6"),
            TaskEvent("7", "tool_complete", "Read page", "shop.example", "7", parentRunId = "p"),
        )
        val rows = events.grouped()
        assertEquals(listOf(2, 2, 1, 1, 1), rows.map { it.count })
        assertEquals(listOf(false, true, false, false, true), rows.map { it.helper })
        assertEquals("2", rows.first().event.id)
    }

    @Test fun commandLabelsMatchTheHostAndExplainMissingOutput() {
        val running = WorkCommand("1", "ls", "running", startedAt = "2026-12-29T09:00:00Z")
        assertEquals("Running", running.statusLabel())
        assertEquals("Output is saved when the command ends.", running.emptyOutput)
        assertFalse(running.failed)
        val interrupted = WorkCommand("2", "ls", "interrupted")
        assertEquals("Interrupted", interrupted.statusLabel())
        assertEquals("No output was recorded.", interrupted.emptyOutput)
        val exited = WorkCommand("3", "false", "finished", exitCode = 1)
        assertEquals("Exit 1", exited.statusLabel())
        assertTrue(exited.failed)
        assertTrue(WorkCommand("4", "x", "failed").failed)
        assertEquals("Finished", WorkCommand("5", "x", "finished", exitCode = null).statusLabel())
        assertEquals("Exit 0", WorkCommand("6", "x", "finished", exitCode = 0).statusLabel())
        assertFalse(WorkCommand("6", "x", "finished", exitCode = 0).failed)
    }

    @Test fun headlineCoversClosedFailedAndWaitingTasksWithoutInventingText() {
        fun task(status: String, result: String = "", now: String = "", cancel: String? = null) =
            Task("t", "Book", status, "", "", result = result, now = now, cancelReason = cancel)
        assertEquals("Finished without a result.", task("done").headline)
        assertEquals("Booked", task("done", result = "Booked").headline)
        assertEquals("You stopped this task.", task("cancelled", cancel = "owner_stopped").headline)
        assertEquals("Still reading", task("working", now = "Still reading").headline)
        assertEquals("This task failed. Reply to continue, or stop the task.", task("failed").headline)
        assertTrue(task("needs_you").headline.isNotBlank())
    }

    @Test fun taskRenameTrimsAndRejectsTheHostsLimits() {
        assertEquals("Book a room", taskRename("  Book a room  "))
        assertThrows(IllegalArgumentException::class.java) { taskRename("   ") }
        assertThrows(IllegalArgumentException::class.java) { taskRename("x".repeat(161)) }
        assertEquals(160, taskRename("x".repeat(160)).length)
    }

    @Test fun suggestionKeepsSourceAndRepeatDetails() {
        val suggestions = wire.decodeFromString<Suggestions>("""{
            "intro":"A few ideas","offer":true,"apps":["gmail"],
            "tasks":[
                {"id":"a","title":"Check mail","source":"gmail","kind":"ongoing","daily":true,
                    "pitch":"check your mail","origin":"learned","request":"Check mail every morning"},
                {"id":"b","title":"Research","source":"web","origin":"common"}]
        }""")
        assertTrue(suggestions.offer)
        assertEquals(listOf("gmail"), suggestions.apps)
        assertEquals("gmail · Repeats", suggestions.tasks[0].detail)
        assertEquals("Check mail every morning", suggestions.tasks[0].request)
        assertTrue(suggestions.tasks[0].repeats)
        assertEquals("", suggestions.tasks[1].detail)
        assertFalse(suggestions.tasks[1].repeats)
    }
}
