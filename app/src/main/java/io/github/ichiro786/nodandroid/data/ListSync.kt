package io.github.ichiro786.nodandroid.data

internal const val TasksList = "Tasks"
internal const val ScheduledList = "Scheduled"

/** Tasks a hidden screen may show at most this stale, as a backstop to the task-turn signal. */
internal const val TaskMaxAgeMs = 60_000L

/**
 * A chat's task or schedule-run work as seen in the state snapshot: each such turn and its status.
 * When it changes, a task moved on or a schedule ran (including the onboarding brief, which /schedules hides).
 */
internal fun workSignature(turns: List<Turn>, botId: String?, source: String): Set<String> =
    turns.filter { it.botId == botId && it.source == source }.mapTo(HashSet()) { "${it.id}:${it.status}" }

/**
 * Decides which side lists a refresh fetches.
 *
 * The repository uses the /schedule-runs half: that history is long and /schedules already says when it moved. It
 * still fetches /tasks every time, because a bot's delegated task can start needing you without a turn in this chat.
 *
 * The policy: /tasks is fetched while a screen shows it, when this chat's task turns change, when
 * it's older than [TaskMaxAgeMs] (Chat still counts tasks that need you), or when forced by the user or a change
 * the app made. /schedule-runs is fetched while Scheduled is shown, when /schedules (which carries each lastRun)
 * changes, when this chat's schedule turns change, or when forced. Not thread-safe: the repository uses it on Main.
 */
internal class ListSync(private val maxTaskAgeMs: Long = TaskMaxAgeMs) {
    private val watchers = HashMap<String, Int>()
    private val forced = HashSet<String>()
    private var tasksAt: Long? = null
    private var taskTurns: Set<String>? = null
    private var runsFor: List<Schedule>? = null
    private var scheduleTurns: Set<String>? = null

    /** A screen showing [list] started; pair with [unwatch]. Watched lists are fetched on every refresh. */
    fun watch(list: String) {
        watchers[list] = (watchers[list] ?: 0) + 1
    }

    fun unwatch(list: String) {
        val left = (watchers[list] ?: 0) - 1
        if (left > 0) watchers[list] = left else watchers.remove(list)
    }

    fun watching(list: String) = (watchers[list] ?: 0) > 0

    /** The next refresh fetches every list: a pull to refresh, a retry, or a change the app just made. */
    fun forceAll() {
        forced += TasksList
        forced += ScheduledList
    }

    /** A different chat or server: nothing fetched so far applies. Screens stay watched. */
    fun reset() {
        forced.clear()
        tasksAt = null
        taskTurns = null
        runsFor = null
        scheduleTurns = null
    }

    /** Whether this refresh fetches /tasks. Consumes a forced fetch. */
    fun planTasks(turns: Set<String>, now: Long): Boolean {
        val force = forced.remove(TasksList)
        val at = tasksAt
        return force || watching(TasksList) || at == null || turns != taskTurns || now - at >= maxTaskAgeMs
    }

    fun tasksFetched(turns: Set<String>, now: Long) {
        tasksAt = now
        taskTurns = turns
    }

    /** A failed fetch leaves tasks stale, so the next refresh tries again. */
    fun tasksFailed() {
        tasksAt = null
    }

    /** Whether this refresh fetches /schedule-runs, given the /schedules it just loaded. Consumes a forced fetch. */
    fun planRuns(schedules: List<Schedule>, turns: Set<String>): Boolean {
        val force = forced.remove(ScheduledList)
        return force || watching(ScheduledList) || runsFor == null || schedules != runsFor || turns != scheduleTurns
    }

    fun runsFetched(schedules: List<Schedule>, turns: Set<String>) {
        runsFor = schedules
        scheduleTurns = turns
    }

    fun runsFailed() {
        runsFor = null
    }
}
