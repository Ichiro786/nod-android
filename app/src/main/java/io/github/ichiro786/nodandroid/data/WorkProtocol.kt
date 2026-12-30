package io.github.ichiro786.nodandroid.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable internal data class TaskRecord(val task: Task, val events: List<TaskEvent> = emptyList())
@Serializable internal data class TaskEvent(
    val id: String, val type: String, val summary: String, val site: String? = null, val createdAt: String,
    val runId: String? = null, val parentRunId: String? = null,
)
internal data class TaskEventRow(val event: TaskEvent, val count: Int) {
    /** A helper's work is nested under its parent run, as on the host's task page. */
    val helper get() = event.parentRunId != null
}
/** Consecutive identical tool events collapse into one row; steps and messages stay separate. */
internal fun List<TaskEvent>.grouped(): List<TaskEventRow> {
    val rows = ArrayList<TaskEventRow>()
    for (event in this) {
        val last = rows.lastOrNull()
        val same = last != null && event.type != "message" && event.type != "step" &&
            last.event.type == event.type && last.event.summary == event.summary &&
            last.event.site == event.site && last.event.parentRunId == event.parentRunId
        if (same) rows[rows.lastIndex] = TaskEventRow(last.event, last.count + 1)
        else rows += TaskEventRow(event, 1)
    }
    return rows
}
@Serializable internal data class BrowserNow(val currentBrowser: CurrentBrowser? = null)
@Serializable internal data class BrowserTakeoverRequest(
    val state: String = "none",
    val requestId: String? = null,
    val handoffMessageId: String? = null,
    val reason: String? = null,
)
@Serializable internal data class BrowserCursor(val x: Double? = null, val y: Double? = null, val visible: Boolean = true)
@Serializable internal data class BrowserRecentAction(
    val id: String = "",
    val kind: String = "",
    val label: String = "",
    val origin: String? = null,
    val at: String? = null,
)
/** The page Nod used last. [title] is the request behind it: the host does not say which task that was. */
@Serializable internal data class CurrentBrowser(
    val browserId: String = "",
    val title: String? = null,
    val status: String = "",
    val lastActivityAt: String? = null,
    val capabilities: List<String>? = null,
    val revision: Long? = null,
    val control: String? = null,
    val turnId: String? = null,
    val taskId: String? = null,
    val origin: String? = null,
    val privacy: String? = null,
    val handoffMessageId: String? = null,
    val takeoverRequest: BrowserTakeoverRequest? = null,
    val recentActions: List<BrowserRecentAction> = emptyList(),
    val cursor: BrowserCursor? = null,
    val paused: Boolean? = null,
)

/**
 * Whether the browser is certainly on this [task]. With one task running it can only be that one; with more, the
 * request has to match. When it can't be told, no view is shown rather than another task's page.
 */
internal fun CurrentBrowser.shows(task: Task, tasks: List<Task>, request: String?): Boolean {
    if (status != "running" || task.status != "working") return false
    val asked = title?.trim().orEmpty()
    return tasks.count { it.status == "working" } <= 1 || asked.isNotEmpty() && (task.title.trim() == asked || request?.trim()?.take(100) == asked)
}
@Serializable internal data class TaskWait(val who: String, val via: String)
@Serializable internal data class TaskCommands(val commands: List<WorkCommand>)
@Serializable internal data class WorkCommand(
    val id: String, val command: String, val state: String, val exitCode: Int? = null, val output: String? = null,
    val helper: Boolean = false, val startedAt: String? = null, val finishedAt: String? = null,
)
/** Same wording as the host's workspace command line. */
internal fun WorkCommand.statusLabel(): String = when (state) {
    "running" -> "Running"
    "interrupted" -> "Interrupted"
    "failed" -> "Failed"
    else -> exitCode?.let { "Exit $it" } ?: "Finished"
}
internal val WorkCommand.failed get() = state == "failed" || (exitCode != null && exitCode != 0)
internal val WorkCommand.emptyOutput get() =
    if (state == "running") "Output is saved when the command ends." else "No output was recorded."
internal data class TokenBand(
    val threshold: Double, val input: Double, val output: Double,
    val cacheRead: Double, val cacheWrite: Double, val cacheWrite1h: Double,
)
@Serializable internal data class WorkUsage(
    val tasks: Map<String, WorkCost> = emptyMap(),
    val lanes: Map<String, WorkCost> = emptyMap(),
    val schedules: Map<String, WorkCost> = emptyMap(),
    val own: List<OwnWorkCost> = emptyList(),
)
@Serializable internal data class WorkCost(
    val agentUsd: Double = 0.0, val otherUsd: Double = 0.0,
    val input: Double = 0.0, val output: Double = 0.0,
    val cacheRead: Double = 0.0, val cacheWrite: Double = 0.0, val cacheWrite1h: Double = 0.0,
    val models: List<String> = emptyList(),
    val pricingSignatures: List<String?> = emptyList(),
    val tokensAbove: List<List<Double>> = emptyList(),
) {
    val total get() = agentUsd + otherUsd
    val totalInputTokens get() = input + cacheRead + cacheWrite
    val totalTokens get() = totalInputTokens + output
    val hasTokens get() = totalTokens > 0.0 || cacheWrite1h > 0.0
    val unpriced get() = hasTokens && agentUsd <= 0.0 && pricingSignatures.all { it == null }
    val tokenBands get() = tokensAbove.mapNotNull { row ->
        if (row.size < 6) null else TokenBand(row[0], row[1], row[2], row[3], row[4], row[5])
    }
}
@Serializable internal data class OwnWorkCost(
    val kind: String = "",
    val task: ModelSelection? = null,
    val schedule: ModelSelection? = null,
    val agentUsd: Double = 0.0, val otherUsd: Double = 0.0,
    val input: Double = 0.0, val output: Double = 0.0,
    val cacheRead: Double = 0.0, val cacheWrite: Double = 0.0, val cacheWrite1h: Double = 0.0,
    val models: List<String> = emptyList(),
    val pricingSignatures: List<String?> = emptyList(),
    val tokensAbove: List<List<Double>> = emptyList(),
) {
    val total get() = agentUsd + otherUsd
    val totalInputTokens get() = input + cacheRead + cacheWrite
    val totalTokens get() = totalInputTokens + output
    val hasTokens get() = totalTokens > 0.0 || cacheWrite1h > 0.0
    val unpriced get() = hasTokens && agentUsd <= 0.0 && pricingSignatures.all { it == null }
    val tokenBands get() = tokensAbove.mapNotNull { row ->
        if (row.size < 6) null else TokenBand(row[0], row[1], row[2], row[3], row[4], row[5])
    }
}

@Serializable internal data class ActiveRun(
    val turnId: String,
    val status: String,
    val runId: String? = null,
    val questionMessageId: String? = null,
)
@Serializable internal data class SchedulePreview(val nextRun: String? = null)
@Serializable internal data class ScheduleIdeas(val ideas: List<ScheduleIdea>)
@Serializable internal data class ScheduleIdea(val title: String, @kotlinx.serialization.SerialName("when") val timingLabel: String,
    val app: String? = null, val sensitive: Boolean = false,
)

internal enum class Frequency { Once, Daily, Weekdays, Weekends, Weekly, Monthly, Custom }

internal data class ScheduleTiming(
    val frequency: Frequency = Frequency.Daily,
    val time: String = "09:00",
    val zone: String = ZoneId.systemDefault().id,
    val date: String = "",
    val day: String = "1",
    val cron: String = "",
) {
    private fun timeZone() = runCatching { ZoneId.of(zone.trim()) }.getOrNull()
        ?.takeIf { it.id in ZoneId.getAvailableZoneIds() || it.id == "UTC" }
    private fun clock() = time.takeIf { it.matches(Regex("[0-9]{2}:[0-9]{2}")) }
        ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

    fun fields(now: Instant): JsonObject? {
        val zoneId = timeZone() ?: return null
        val once = frequency == Frequency.Once
        val at = if (once) occurrence(zoneId, requireFuture = now) ?: return null else null
        val expression = if (once) null else cronExpression() ?: return null
        return buildJsonObject {
            put("kind", if (once) "once" else "recurring")
            put("runAt", at?.toString())
            put("cron", expression)
            put("timeZone", zoneId.id)
        }
    }

    private fun cronExpression(): String? {
        if (frequency == Frequency.Custom) return cron.trim().takeIf { it.split(Regex("\\s+")).size == 5 }
        val clock = clock() ?: return null
        val days = when (frequency) {
            Frequency.Daily -> "* * *"
            Frequency.Weekdays -> "* * 1-5"
            Frequency.Weekends -> "* * 0,6"
            Frequency.Weekly -> "* * ${day.toIntOrNull()?.takeIf { it in 0..6 } ?: return null}"
            Frequency.Monthly -> "${day.toIntOrNull()?.takeIf { it in 1..31 } ?: return null} * *"
            else -> return null
        }
        return "${clock.minute} ${clock.hour} $days"
    }

    private fun occurrence(zoneId: ZoneId, requireFuture: Instant): Instant? {
        val clock = clock() ?: return null
        val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        val local = day.atTime(clock)
        val offset = zoneId.rules.getValidOffsets(local).singleOrNull() ?: return null
        return local.toInstant(offset).takeIf { it > requireFuture }
    }

    fun estimate(now: Instant): Instant? {
        val zoneId = timeZone() ?: return null
        if (frequency == Frequency.Once) return occurrence(zoneId, now)
        if (frequency == Frequency.Custom || cronExpression() == null) return null
        val clock = clock() ?: return null
        val today = ZonedDateTime.ofInstant(now, zoneId).toLocalDate()
        return (0L..62L).asSequence().map(today::plusDays).filter {
            when (frequency) {
                Frequency.Weekdays -> it.dayOfWeek.value <= 5
                Frequency.Weekends -> it.dayOfWeek.value >= 6
                Frequency.Weekly -> it.dayOfWeek.value % 7 == day.toIntOrNull()
                Frequency.Monthly -> it.dayOfMonth == day.toIntOrNull()
                else -> true
            }
        }.mapNotNull {
            val local = it.atTime(clock)
            zoneId.rules.getValidOffsets(local).firstOrNull()?.let(local::toInstant)
        }.firstOrNull { it > now }
    }
}

internal fun Schedule.timing(): ScheduleTiming {
    val at = runCatching { Instant.parse(checkNotNull(runAt)).atZone(ZoneId.of(timeZone)) }.getOrNull()
    if (kind == "once") return ScheduleTiming(
        Frequency.Once, at?.toLocalTime()?.toString()?.take(5) ?: "09:00", timeZone,
        at?.toLocalDate()?.toString().orEmpty(),
    )
    val parts = cron.orEmpty().trim().split(Regex("\\s+"))
    val minute = parts.getOrNull(0)?.toIntOrNull()
    val hour = parts.getOrNull(1)?.toIntOrNull()
    if (parts.size != 5 || minute !in 0..59 || hour !in 0..23 || parts[3] != "*") {
        return ScheduleTiming(Frequency.Custom, zone = timeZone, cron = cron.orEmpty())
    }
    val (monthDay, weekday) = parts[2] to parts[4]
    val frequency = when {
        monthDay != "*" -> if (monthDay.toIntOrNull() in 1..31 && weekday == "*") Frequency.Monthly else Frequency.Custom
        weekday == "*" -> Frequency.Daily
        weekday == "1-5" -> Frequency.Weekdays
        weekday in setOf("0,6", "6,0", "6-7") -> Frequency.Weekends
        weekday.toIntOrNull() in 0..7 -> Frequency.Weekly
        else -> Frequency.Custom
    }
    return ScheduleTiming(
        frequency, LocalTime.of(checkNotNull(hour), checkNotNull(minute)).toString(), timeZone,
        day = when (frequency) {
            Frequency.Weekly -> (weekday.toInt() % 7).toString()
            Frequency.Monthly -> monthDay
            else -> "1"
        }, cron = cron.orEmpty(),
    )
}

internal fun scheduleBody(
    title: String,
    prompt: String,
    saved: Schedule?,
    timing: ScheduleTiming,
    now: Instant,
    botId: String? = null,
    clearWatch: Boolean = false,
    watchIds: List<String>? = null,
): JsonObject? {
    if (title.isBlank() || prompt.isBlank() || (saved != null && saved.revision == null)) return null
    val original = saved?.timing()
    val comparable = timing.fields(Instant.MIN)
    val sameTiming = original == timing || (comparable != null && comparable == original?.fields(Instant.MIN))
    val fields = if (sameTiming) null else timing.fields(now) ?: return null
    val watch = if (clearWatch) emptyList() else watchIds
    val changeWatch = timing.frequency != Frequency.Once && watch != null && watch != saved?.watch.orEmpty()
    if (changeWatch && watch != null && (watch.size > 10 || watch.distinct() != watch || watch.any { !wireUuid.matches(it) })) return null
    val body = buildJsonObject {
        if (saved?.title != title.trim()) put("title", title.trim())
        if (saved?.prompt != prompt.trim()) put("prompt", prompt.trim())
        fields?.forEach { (key, value) -> put(key, value) }
        if (changeWatch && watch != null) put("watch", if (watch.isEmpty()) JsonNull else JsonArray(watch.map(::JsonPrimitive)))
    }
    if (body.isEmpty()) return null
    return buildJsonObject {
        body.forEach { (key, value) -> put(key, value) }
        if (saved != null) put("expectedRevision", saved.revision)
        else botId?.let { put("botId", it) }
    }
}

internal enum class ActivityFilter(val label: String) { All("All"), Apps("App actions"), SignIns("Sign-ins"), Cards("Card uses") }
internal enum class ExportRangeMode(val label: String) {
    All("All activity"),
    ThisMonth("This month"),
    Last7Days("Last 7 days"),
    Last30Days("Last 30 days"),
    Custom("Custom range"),
}
internal data class ActivityExportRequest(val from: String? = null, val to: String? = null, val session: String? = null)
internal fun exportRange(
    mode: ExportRangeMode,
    today: LocalDate,
    monthStart: LocalDate? = null,
    customFrom: String = "",
    customTo: String = "",
    session: String = "",
): ActivityExportRequest? {
    val sessionId = session.trim().takeIf { it.isNotEmpty() }?.let { raw ->
        if (!wireUuid.matches(raw)) return null
        raw.lowercase()
    }
    return when (mode) {
        ExportRangeMode.All -> ActivityExportRequest(session = sessionId)
        ExportRangeMode.ThisMonth -> {
            val start = monthStart ?: today.withDayOfMonth(1)
            if (start > today) return null
            ActivityExportRequest(from = start.toString(), to = today.toString(), session = sessionId)
        }
        ExportRangeMode.Last7Days -> ActivityExportRequest(
            from = today.minusDays(6).toString(), to = today.toString(), session = sessionId,
        )
        ExportRangeMode.Last30Days -> ActivityExportRequest(
            from = today.minusDays(29).toString(), to = today.toString(), session = sessionId,
        )
        ExportRangeMode.Custom -> {
            val from = runCatching { LocalDate.parse(customFrom.trim()) }.getOrNull() ?: return null
            val to = runCatching { LocalDate.parse(customTo.trim()) }.getOrNull() ?: return null
            if (from > to) return null
            ActivityExportRequest(from = from.toString(), to = to.toString(), session = sessionId)
        }
    }
}
@Serializable internal data class LedgerCursor(val at: String, val id: String)
@Serializable internal data class SpendWeek(
    val things: Int = 0, val actions: Int = 0, val spentUsd: Double = 0.0, val planUsd: Double = 0.0,
)
@Serializable internal data class TrustView(
    /** Null when this Nod keeps no spending record. */
    val month: SpendMonth? = null, val limit: SpendLimit? = null, val taskUsd: Double? = null,
    val preparation: PreparationLimit? = null, val entries: List<LedgerEntry> = emptyList(), val next: LedgerCursor? = null,
    val week: SpendWeek? = null,
)
@Serializable internal data class SpendMonth(
    val spentUsd: Double, val forecastUsd: Double? = null, val planUsage: Boolean = false, val unpriced: Boolean = false,
    /** Null before v0.11.4. That release dropped backgroundUsd, which counted differently. */
    val proactiveUsd: Double? = null,
    val start: String? = null, val timeZone: String? = null,
    val days: Int? = null, val elapsedDays: Double? = null, val planUsd: Double? = null,
    val daily: List<Double> = emptyList(),
)
@Serializable internal data class SpendLimit(val monthlyUsd: Double, val reached: Boolean = false)
@Serializable internal data class PreparationLimit(
    val monthlyUsd: Double, val spentUsd: Double = 0.0, val reached: Boolean = false, val exhausted: Boolean = false,
    val reservedUsd: Double? = null,
)
@Serializable internal data class LedgerPage(val entries: List<LedgerEntry>, val next: LedgerCursor? = null)
@Serializable internal data class LedgerEntry(
    val id: String, val at: String, val title: String, val source: String, val costUsd: Double? = null,
    val actions: List<LedgerAction> = emptyList(), val error: String? = null, val pricing: String? = null,
    /** The reply this work ended in, or the message that asked for it. */
    val messageId: String? = null, val models: List<LedgerModel> = emptyList(),
    val channel: String? = null,
)
@Serializable internal data class LedgerModel(val provider: String? = null, val model: String? = null, val billing: String? = null)
@Serializable internal data class LedgerAction(
    val label: String, val target: String? = null, val because: LedgerReason? = null, val read: Boolean = false,
)
@Serializable internal data class LedgerReason(val kind: String, val text: String? = null, val whole: Boolean = false)
@Serializable internal data class LedgerCommand(val command: WorkCommand)
@Serializable internal data class LedgerSteps(val steps: List<LedgerStep>, val total: Int)
@Serializable internal data class LedgerStep(
    val at: String, val kind: String, val title: String, val detail: String? = null,
    val because: LedgerReason? = null, val costUsd: Double? = null, val failed: Boolean = false, val command: WorkCommand? = null,
    val helper: Boolean = false,
)
@Serializable internal data class VaultWeek(val signIns: Int = 0, val payments: Int = 0, val held: Int = 0)
@Serializable internal data class VaultPage(
    val entries: List<VaultUse>, val next: LedgerCursor? = null, val week: VaultWeek? = null,
)
@Serializable internal data class VaultUse(
    val id: String, val at: String, val action: String, val origin: String, val task: String, val reason: String,
    val itemKind: String? = null, val amount: VaultAmount? = null, val because: LedgerReason? = null,
    val itemId: String? = null,
) {
    val filter get() = when (action) {
        "card" -> ActivityFilter.Cards
        "sign_in", "session", "code" -> ActivityFilter.SignIns
        else -> ActivityFilter.All
    }
}
@Serializable internal data class VaultAmount(val minor: Long, val currency: String)

internal fun limitValue(raw: String): JsonElement? {
    if (raw.isBlank()) return JsonNull
    val amount = raw.trim().toBigDecimalOrNull()?.stripTrailingZeros() ?: return null
    if (amount < java.math.BigDecimal.ONE || amount.scale() > 2 || amount.toDouble() > 90_071_992_547_409.91) return null
    val dollars = amount.toDouble()
    if (java.math.BigDecimal.valueOf(dollars).compareTo(amount) != 0) return null
    return JsonPrimitive(dollars)
}
