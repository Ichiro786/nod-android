package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun scheduleStatus(schedule: Schedule): String = when {
    schedule.activeRun != null -> schedule.activeRun.status.statusLabel()
    !schedule.enabled -> "Paused"
    schedule.nextRun != null -> "Next · ${upcoming(schedule.nextRun)}"
    else -> "No upcoming run"
}

/** "today 5:00 PM", "tomorrow 9:00 AM", "Fri 4:00 PM", then the date. */
internal fun upcoming(value: String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val at = runCatching { Instant.parse(value).atZone(zone) }.getOrNull() ?: return "time unavailable"
    val today = now.atZone(zone).toLocalDate()
    val time = java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).format(at)
    val day = at.toLocalDate()
    return when {
        day == today -> "today $time"
        day == today.plusDays(1) -> "tomorrow $time"
        day > today && day < today.plusDays(7) -> "${day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} $time"
        else -> "${java.time.format.DateTimeFormatter.ofPattern(if (day.year == today.year) "MMM d" else "MMM d, yyyy").format(day)} $time"
    }
}

/** How often it runs, in words: "Weekdays at 8:00 AM". */
internal fun ScheduleTiming.cadence(): String {
    val at = runCatching { java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).format(java.time.LocalTime.parse(time)) }.getOrDefault(time)
    val days = java.time.format.TextStyle.FULL
    return when (frequency) {
        Frequency.Once -> "Once, $date at $at"
        Frequency.Daily -> "Every day at $at"
        Frequency.Weekdays -> "Weekdays at $at"
        Frequency.Weekends -> "Weekends at $at"
        Frequency.Weekly -> "${day.toIntOrNull()?.let { java.time.DayOfWeek.of(if (it == 0) 7 else it).getDisplayName(days, java.util.Locale.getDefault()) + "s" } ?: "Weekly"} at $at"
        Frequency.Monthly -> "Monthly on day $day at $at"
        Frequency.Custom -> "Custom timing"
    }
}

@Composable
internal fun ScheduleInfo(schedule: Schedule, home: Home, work: WorkRepository, models: ModelsRepository?, close: () -> Unit, edit: () -> Unit) {
    val history = workRead(work to schedule.id, home.refreshCount) { work.history(schedule.id) }
    val action = rememberWorkAction()
    val first = history.value
    var extra by remember(schedule.id, first?.nextCursor) { mutableStateOf<List<Run>>(emptyList()) }
    var cursor by remember(schedule.id, first?.nextCursor) { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(schedule.id) { mutableStateOf<String?>(null) }
    var stopTarget by remember { mutableStateOf<String?>(null) }
    val rows = (first?.runs.orEmpty() + extra).distinctBy { it.id }
    val next = if (extra.isEmpty()) first?.nextCursor else cursor
    val enabled = home.online && !action.busy
    val revision = schedule.revision
    val active = schedule.activeRun
    val starting = schedule.id in home.startingSchedules
    val timing = schedule.timing()
    LaunchedEffect(active?.turnId) {
        if (stopTarget != active?.turnId) stopTarget = null
    }
    var deleting by remember(schedule.id) { mutableStateOf(false) }
    var picking by remember(schedule.id) { mutableStateOf(false) }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Delete this schedule?") },
        text = { Text("Future runs will be cancelled. This cannot be undone.") },
        confirmButton = { TextButton({
            deleting = false
            action.perform("Couldn’t delete schedule.") { work.deleteSchedule(schedule.id); close() }
        }, enabled = enabled && active == null) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
    WorkSheet(schedule.title, { if (!action.busy) close() }) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 620.dp), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Text(scheduleStatus(schedule), style = MaterialTheme.typography.titleMedium)
                    Caption(if (timing.frequency == Frequency.Custom) "${timing.cron} · ${timing.zone}" else "${timing.cadence()} · ${timing.zone}")
                    schedule.monthlyUsd?.let { Caption("${dollars(it)} estimated monthly") }
                    schedule.runUsd?.let { Caption("${dollars(it)} estimated per run") }
                    Text(schedule.prompt)
                    if (schedule.needsInstruction) Caption("Edit the instructions before resuming.")
                    OutlinedButton({ deleting = true }, enabled = enabled && active == null) { Text("Delete schedule") }
                    if (models != null) {
                        FilledTonalButton({ picking = !picking; if (picking) models.load() }, enabled = enabled) { Text("Change schedule model") }
                        if (picking) {
                            val state by models.state.collectAsState()
                            val save: (ModelSelection?) -> Unit = { choice ->
                                action.perform("Couldn’t change model.") { work.scheduleModel(schedule.id, choice); picking = false }
                            }
                            FilledTonalButton({ save(null) }, enabled = enabled) { Text("Use default model") }
                            state.snapshot?.let {
                                ModelPicker(it, ModelTarget.Chat, Modifier.heightIn(max = 400.dp), null, enabled,
                                    { save(it) }, {}, botChoice = schedule.model, taskPicker = true)
                            }
                            WorkError(state.error)
                        }
                    }
                }
            }
            item {
                Column {
                    WorkError(action.error)
                    WorkActions {
                        if (active != null) {
                            Button({ stopTarget = active.turnId }, enabled = enabled) { Text("Stop run") }
                        } else {
                            Button({
                                action.perform("Couldn’t start the run. Check its history before retrying.") {
                                    work.runNow(schedule.id, checkNotNull(revision))
                                    history.retry++
                                }
                            }, enabled = enabled && revision != null && !starting && !schedule.needsInstruction) {
                                Text(if (starting) "Run requested" else "Run now")
                            }
                        }
                        OutlinedButton(edit, enabled = enabled && revision != null) { Text("Edit") }
                        val expired = schedule.kind == "once" && runCatching {
                            schedule.runAt?.let { Instant.parse(it) <= Instant.now() } == true
                        }.getOrDefault(false)
                        if (schedule.enabled || !expired) FilledTonalButton({
                            action.perform("Couldn’t update this schedule.") {
                                work.setScheduleEnabled(schedule.id, checkNotNull(revision), !schedule.enabled)
                            }
                        }, enabled = enabled && revision != null && (schedule.enabled || !schedule.needsInstruction)) {
                            Text(if (schedule.enabled) "Pause" else "Resume")
                        }
                    }
                }
            }
            item { Text("Run history", style = MaterialTheme.typography.titleMedium) }
            if (history.error) item { WorkError("Couldn’t load run history.") { history.retry++ } }
            if (first == null && !history.error) item { WorkLoading() }
            if (first != null && rows.isEmpty()) item { EmptyPanel("This schedule hasn’t run yet.") }
            items(rows, key = { it.id }) { run ->
                Panel {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(run.status)
                        Caption(local(run.createdAt))
                    }
                    listOfNotNull(run.costUsd?.let(::dollars), run.delivery?.label()).takeIf { it.isNotEmpty() }
                        ?.let { Caption(it.joinToString(" · ")) }
                    if (run.modelFailed) Text("The model couldn’t finish this run", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error)
                    val preview = if (run.modelFailed) run.error ?: run.messagePreview else run.messagePreview ?: run.error
                    preview?.let { Text(it) }
                    val text = run.messageText?.takeUnless { it == run.messagePreview }
                    if (text != null) {
                        if (expanded == run.id) Text(text)
                        FilledTonalButton({ expanded = if (expanded == run.id) null else run.id }) {
                            Text(if (expanded == run.id) "Hide result" else "Read result")
                        }
                    }
                }
            }
            if (next != null) item {
                FilledTonalButton({
                    action.perform("Couldn’t load earlier runs.") {
                        val page = work.history(schedule.id, next)
                        extra = extra + page.runs
                        cursor = page.nextCursor
                    }
                }, enabled = enabled) { Text("Earlier runs") }
            }
        }
    }
    val target = stopTarget
    if (target != null && target == active?.turnId) AlertDialog(
        onDismissRequest = { if (!action.busy) stopTarget = null },
        title = { Text("Stop this run?") },
        text = { Column { Text("Other runs will follow the schedule."); WorkError(action.error) } },
        confirmButton = {
            FilledTonalButton({
                action.perform("Couldn’t stop this run.") {
                    work.stopRun(schedule.id, target)
                    stopTarget = null
                    history.retry++
                }
            }, enabled = enabled) { Text("Stop run") }
        },
        dismissButton = { TextButton({ stopTarget = null }, enabled = !action.busy) { Text("Cancel") } },
    )
}

@Composable
internal fun ScheduleEditor(saved: Schedule?, home: Home, repository: NodRepository, work: WorkRepository, draft: ScheduleDraft? = null, close: () -> Unit) {
    // Freeze the edit revision when the sheet opens. A live refresh must never rebase a dirty draft.
    val base = remember { saved }
    val default = remember {
        base?.timing() ?: ScheduleTiming(date = LocalDate.now(ZoneId.systemDefault()).plusDays(1).toString())
    }
    var title by remember { mutableStateOf(draft?.title ?: base?.title.orEmpty()) }
    var prompt by remember { mutableStateOf(draft?.prompt ?: base?.prompt.orEmpty()) }
    var frequency by remember { mutableStateOf(default.frequency) }
    var time by remember { mutableStateOf(default.time) }
    var zone by remember { mutableStateOf(default.zone) }
    var date by remember { mutableStateOf(default.date) }
    var day by remember { mutableStateOf(default.day) }
    var cron by remember { mutableStateOf(default.cron) }
    var preview by remember { mutableStateOf<Pair<ScheduleTiming, String>?>(null) }
    val timing = ScheduleTiming(frequency, time, zone, date, day, cron)
    val action = rememberWorkAction()
    val now = Instant.now()
    val body = scheduleBody(title, prompt, base, timing, now, home.botId)
    val timingFields = timing.fields(now)
    val stale = base != null && base.revision != saved?.revision
    val safe = repository.safeInput(title) && repository.safeInput(prompt) &&
        home.verification.isEmpty()
    val enabled = !action.busy
    val mayPreviewRemotely = base != null && ((frequency == Frequency.Once) == (base.kind == "once"))
    WorkSheet(if (base == null) "New schedule" else "Edit schedule", { if (enabled) close() }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (draft?.omittedSensitive == true) Caption("Sensitive details were omitted.")
            if (draft?.hasAttachments == true) Caption("Attachments won’t carry over.")
            WorkField(title, { title = it }, "Name", enabled)
            WorkField(prompt, { prompt = it }, "What should Nod do?", enabled, singleLine = false)
            TimingMenu("Repeat", frequency.name, Frequency.entries.map { it.name }, enabled) {
                frequency = Frequency.valueOf(it)
                if (frequency == Frequency.Once && date.isBlank()) {
                    date = LocalDate.now(ZoneId.systemDefault()).plusDays(1).toString()
                }
                if (frequency == Frequency.Monthly && day.toIntOrNull() !in 1..31) day = "1"
                if (frequency == Frequency.Weekly && day.toIntOrNull() !in 0..6) day = "1"
            }
            if (frequency == Frequency.Once) {
                WorkField(date, { date = it }, "Date (YYYY-MM-DD)", enabled)
                if (!base?.watch.isNullOrEmpty()) {
                    Text("Switching to Once removes the connected-account trigger.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (frequency == Frequency.Custom) WorkField(cron, { cron = it }, "Cron (five fields)", enabled)
            else WorkField(time, { time = it }, "Time (24-hour HH:MM)", enabled)
            if (frequency == Frequency.Weekly) {
                val days = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
                TimingMenu("Day", days.getOrNull(day.toIntOrNull() ?: -1) ?: "Choose a day", days, enabled) { day = days.indexOf(it).toString() }
            }
            if (frequency == Frequency.Monthly) WorkField(day, { day = it }, "Day of month (1–31)", enabled)
            WorkField(zone, { zone = it }, "Time zone (e.g. Europe/London)", enabled)
            if (timingFields == null && base?.timing() != timing) {
                Text("Enter a valid time zone and timing. One-time schedules need a future time without a clock change.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (stale) WorkError("This schedule changed while you were editing. Reopen it to review the latest details.")
            WorkError(action.error)
            if (frequency == Frequency.Custom && !mayPreviewRemotely) {
                Text("Nod checks new custom timing when you save. Preview is available after saving.",
                    style = MaterialTheme.typography.bodySmall)
            } else OutlinedButton({
                action.perform("Couldn’t preview this timing. Check the schedule and time zone.") {
                    val label = when {
                        timingFields == null -> "No upcoming run"
                        mayPreviewRemotely -> work.preview(checkNotNull(base).id, timingFields).nextRun
                            ?.let { "Next run · ${local(it)}" } ?: "No upcoming run"
                        else -> timing.estimate(Instant.now())?.let { "Estimated next run · ${local(it.toString())}" }
                            ?: "No upcoming run found."
                    }
                    preview = timing to label
                }
            }, Modifier.fillMaxWidth(), enabled = enabled && !stale && (timingFields != null || base?.timing() == timing) &&
                (!mayPreviewRemotely || home.online)) { Text("Preview next run") }
            preview?.takeIf { it.first == timing }?.let { Caption(it.second) }
            Button({
                val payload = body ?: return@Button
                action.perform("Couldn’t save this schedule. Check the timing and try again.") {
                    work.saveSchedule(base?.id, payload)
                    close()
                }
            }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                enabled = enabled && home.online && safe && body != null && !stale) {
                Text(if (base == null) "Create schedule" else "Save schedule")
            }
        }
    }
}

@Composable
private fun TimingMenu(label: String, selected: String, values: List<String>, enabled: Boolean, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth(), enabled = enabled) {
            Text("$label · $selected", Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            values.forEach { value -> DropdownMenuItem({ Text(value) }, { open = false; change(value) }) }
        }
    }
}

@Composable
internal fun ScheduleIdeasSheet(home: Home, work: WorkRepository, close: () -> Unit, choose: (ScheduleIdea) -> Unit) {
    val data = workRead(work, Unit) { work.ideas() }
    val ideas = data.value?.ideas?.filter { !it.sensitive }
    WorkSheet("Schedule ideas", close) {
        WorkError("Couldn’t load ideas.".takeIf { data.error }) { data.retry++ }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ideas == null && !data.error) item { WorkLoading() }
            if (ideas?.isEmpty() == true) item { EmptyPanel("No schedule ideas to show.") }
            items(ideas.orEmpty()) { idea ->
                Panel {
                    Text(idea.title, style = MaterialTheme.typography.titleMedium)
                    Caption(listOfNotNull(idea.timingLabel, idea.app).joinToString(" · "))
                    FilledTonalButton({ choose(idea) }) { Text("Discuss in Chat") }
                }
            }
        }
    }
}
