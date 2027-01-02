package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ObservationBlock(
    title: String,
    observation: ScheduleObservation,
    onLinkError: (String) -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            StatusPill(
                if (observation.status == "verified") "Verified" else "Unavailable",
                warning = observation.status != "verified",
                quiet = observation.status == "verified",
            )
        }
        observation.value?.takeIf { it.isNotBlank() }?.let {
            SelectionContainer { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
        if (observation.summary.isNotBlank()) {
            Text(observation.summary, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Caption("Checked ${local(observation.checkedAt)}")
        val url = observation.sourceUrl.takeIf { httpsAddress(it) != null && !it.contains("nodpair:", ignoreCase = true) }
        if (url != null) {
            TextButton({
                if (!openModelLink(context, url)) onLinkError("Couldn’t open observation source.")
            }, Modifier.heightIn(min = 48.dp)) { Text("Open source") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RunRowCard(
    run: Run,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onLinkError: (String) -> Unit,
    showTitle: Boolean = false,
    origin: String? = null,
    online: Boolean = true,
    openMessage: ((String) -> Unit)? = null,
    openPrepared: ((String) -> Unit)? = null,
) {
    Panel {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(
                run.status.statusLabel(),
                warning = run.status == "failed" || run.modelFailed,
                quiet = run.quiet,
            )
            if (run.quiet) StatusPill("Quiet check", quiet = true)
            run.delivery?.label()?.takeIf { it.isNotBlank() }?.let { StatusPill(it, quiet = true) }
        }
        if (showTitle && run.title.isNotBlank()) {
            Text(run.title, style = MaterialTheme.typography.titleMedium)
        }
        val timingLine = listOfNotNull(
            run.scheduledFor?.takeIf { it.isNotBlank() && it != run.createdAt }?.let { "Due ${local(it)}" },
            "Started ${local(run.createdAt)}",
        ).joinToString(" · ")
        Caption(timingLine)
        run.costUsd?.let { Caption(dollars(it)) }
        if (run.modelFailed) {
            Text(
                "The model couldn’t finish this run",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        val error = run.error?.let(::plainFailure)
        val preview = if (run.modelFailed) error ?: run.messagePreview else run.messagePreview ?: error
        when {
            !preview.isNullOrBlank() -> Text(preview)
            run.quiet -> Text(
                "Finished quietly without sending a message.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        run.observation?.let { obs -> ObservationBlock("Observation", obs, onLinkError) }
        val text = run.messageText?.takeUnless { it == run.messagePreview }
        val jumpId = run.messageId?.takeIf(wireUuid::matches) ?: run.attachmentMessageId?.takeIf(wireUuid::matches)
        val prepared = remember(run.messageText, run.messagePreview, origin) {
            if (origin == null) emptyList()
            else extractPreparedLinks(listOfNotNull(run.messageText, run.messagePreview).joinToString("\n"), origin)
        }
        if (expanded && text != null) {
            SelectionContainer { Text(text) }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (text != null) {
                FilledTonalButton(onToggleExpand, Modifier.heightIn(min = 48.dp)) {
                    Text(if (expanded) "Hide result" else "Read result")
                }
            }
            if (openMessage != null && jumpId != null) {
                OutlinedButton({ openMessage(jumpId) }, Modifier.heightIn(min = 48.dp), enabled = online) {
                    Text(if (run.messageId == null && run.attachmentMessageId != null) "Open files in chat" else "Show in chat")
                }
            }
            if (openPrepared != null) {
                prepared.forEach { (id, label) ->
                    FilledTonalButton({ openPrepared(id) }, Modifier.heightIn(min = 48.dp)) {
                        Text(label ?: "Open prepared work")
                    }
                }
            }
        }
    }
}

@Composable
internal fun ScheduleInfo(
    schedule: Schedule,
    home: Home,
    work: WorkRepository,
    models: ModelsRepository?,
    close: () -> Unit,
    edit: () -> Unit,
    openMessage: ((String) -> Unit)? = null,
    openPrepared: ((String) -> Unit)? = null,
) {
    val history = workRead(work to schedule.id, home.refreshCount) { work.history(schedule.id) }
    val action = rememberWorkAction()
    val first = history.value
    var extra by remember(schedule.id, first?.nextCursor) { mutableStateOf<List<Run>>(emptyList()) }
    var cursor by remember(schedule.id, first?.nextCursor) { mutableStateOf<String?>(null) }
    var loadingMore by remember(schedule.id) { mutableStateOf(false) }
    var expanded by rememberSaveable(schedule.id) { mutableStateOf<String?>(null) }
    var stopTarget by remember { mutableStateOf<String?>(null) }
    var linkError by remember(schedule.id) { mutableStateOf<String?>(null) }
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
                    val watchCount = schedule.watch?.size ?: 0
                    if (watchCount > 0) {
                        Caption("Watching $watchCount connected ${if (watchCount == 1) "account" else "accounts"} to skip unchanged runs")
                    }
                    Text(schedule.prompt)
                    schedule.baselineObservation?.let { obs ->
                        HorizontalDivider()
                        ObservationBlock("Baseline observation", obs) { linkError = it }
                    }
                    if (schedule.needsInstruction) {
                        Text(
                            "Edit the instructions and save before resuming or running this schedule.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (active != null) {
                        Caption("Stop the active run before deleting this schedule.")
                    }
                    OutlinedButton({ deleting = true }, Modifier.heightIn(min = 48.dp), enabled = enabled && active == null) {
                        Text("Delete schedule")
                    }
                    if (models != null) {
                        FilledTonalButton({ picking = !picking; if (picking) models.load() }, Modifier.heightIn(min = 48.dp), enabled = enabled) {
                            Text("Change schedule model")
                        }
                        if (picking) {
                            val state by models.state.collectAsState()
                            val save: (ModelSelection?) -> Unit = { choice ->
                                action.perform("Couldn’t change model.") { work.scheduleModel(schedule.id, choice); picking = false }
                            }
                            FilledTonalButton({ save(null) }, Modifier.heightIn(min = 48.dp), enabled = enabled) { Text("Use default model") }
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkError(action.error)
                    WorkError(linkError)
                    if (active?.status == "waiting" && active.questionMessageId != null && openMessage != null && wireUuid.matches(active.questionMessageId)) {
                        Button(
                            { openMessage(active.questionMessageId) },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = home.online,
                        ) { Text("Review question in chat") }
                    }
                    WorkActions {
                        if (active != null) {
                            Button({ stopTarget = active.turnId }, Modifier.heightIn(min = 48.dp), enabled = enabled) { Text("Stop run") }
                        } else {
                            Button({
                                action.perform("Couldn’t start the run. Check its history before retrying.") {
                                    work.runNow(schedule.id, checkNotNull(revision))
                                    history.retry++
                                }
                            }, Modifier.heightIn(min = 48.dp), enabled = enabled && revision != null && !starting && !schedule.needsInstruction) {
                                Text(if (starting) "Run requested" else "Run now")
                            }
                        }
                        OutlinedButton(edit, Modifier.heightIn(min = 48.dp), enabled = enabled && revision != null) { Text("Edit") }
                        val expired = schedule.kind == "once" && runCatching {
                            schedule.runAt?.let { Instant.parse(it) <= Instant.now() } == true
                        }.getOrDefault(false)
                        if (schedule.enabled || !expired) FilledTonalButton({
                            action.perform("Couldn’t update this schedule.") {
                                work.setScheduleEnabled(schedule.id, checkNotNull(revision), !schedule.enabled)
                            }
                        }, Modifier.heightIn(min = 48.dp), enabled = enabled && revision != null && (schedule.enabled || !schedule.needsInstruction)) {
                            Text(if (schedule.enabled) "Pause" else "Resume")
                        }
                    }
                }
            }
            item { Text("Run history", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            if (history.error) item { WorkError("Couldn’t load run history.") { history.retry++ } }
            if (first == null && !history.error) item { WorkLoading() }
            if (first != null && rows.isEmpty()) item { EmptyPanel("This schedule hasn’t run yet.") }
            items(rows, key = { it.id }) { run ->
                RunRowCard(
                    run = run,
                    expanded = expanded == run.id,
                    onToggleExpand = { expanded = if (expanded == run.id) null else run.id },
                    onLinkError = { linkError = it },
                    origin = home.origin,
                    online = home.online,
                    openMessage = openMessage,
                    openPrepared = openPrepared,
                )
            }
            if (next != null) item {
                FilledTonalButton({
                    loadingMore = true
                    action.perform("Couldn’t load earlier runs.") {
                        try {
                            val page = work.history(schedule.id, next)
                            extra = (extra + page.runs).distinctBy { it.id }
                            cursor = page.nextCursor
                        } finally {
                            loadingMore = false
                        }
                    }
                }, Modifier.heightIn(min = 48.dp), enabled = enabled && !loadingMore) {
                    Text(if (loadingMore) "Loading…" else "Earlier runs")
                }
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
    var watched by remember { mutableStateOf(base?.watch.orEmpty()) }
    val library = repository.library
    val accounts = workRead(library ?: repository, home.online) { library?.apps().orEmpty() }
    var preview by remember { mutableStateOf<Pair<ScheduleTiming, String>?>(null) }
    val timing = ScheduleTiming(frequency, time, zone, date, day, cron)
    val action = rememberWorkAction()
    val now = Instant.now()
    val body = scheduleBody(title, prompt, base, timing, now, home.botId, watchIds = watched)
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
            val baseWatchCount = base?.watch?.size ?: 0
            if (frequency == Frequency.Once) {
                WorkField(date, { date = it }, "Date (YYYY-MM-DD)", enabled)
                if (baseWatchCount > 0) {
                    Text("Switching to Once removes the connected-account trigger.",
                        style = MaterialTheme.typography.bodySmall)
                }
            } else {
                val available = accounts.value.orEmpty().filter { it.connected && it.connectionId?.let(wireUuid::matches) == true }
                    .associateBy { checkNotNull(it.connectionId) }
                WorkError("Couldn’t refresh connected accounts.".takeIf { accounts.error }) { accounts.retry++ }
                if (available.isNotEmpty() || watched.isNotEmpty()) {
                    Caption("Skip unchanged runs · ${watched.size}/10 accounts. Nod checks for a change signal when you save.")
                    (available.keys + base?.watch.orEmpty()).forEach { id ->
                        val account = available[id]
                        SwitchRow(title = account?.name ?: "Unavailable account", detail = account?.accountName ?: account?.accountEmail ?: id,
                            checked = id in watched, enabled = enabled && (id in watched || (account != null && watched.size < 10)),
                            onChange = { selected -> watched = if (selected) watched + id else watched - id })
                    }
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
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled && !stale && (timingFields != null || base?.timing() == timing) &&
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
        OutlinedButton({ open = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) {
            Text("$label · $selected", Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            values.forEach { value -> DropdownMenuItem({ Text(value) }, { open = false; change(value) }) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleIdeasSheet(
    home: Home,
    work: WorkRepository,
    close: () -> Unit,
    choose: (ScheduleIdea) -> Unit,
    onCreate: ((ScheduleDraft) -> Unit)? = null,
    safeInput: (String) -> Boolean = { true },
) {
    val data = workRead(work, home.refreshCount) { work.ideas() }
    val allIdeas = data.value?.ideas.orEmpty()
    val ideas = if (data.value == null) null else allIdeas.filter { !it.sensitive && safeInput(it.title) }
    val hiddenSensitive = allIdeas.any { it.sensitive }
    WorkSheet("Schedule ideas", close) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Caption("Suggestions from recent chats when memory is on.")
            TextButton({ data.retry++ }, Modifier.heightIn(min = 48.dp), enabled = home.online) {
                Text("Refresh")
            }
        }
        WorkError("Couldn’t load ideas.".takeIf { data.error }) { data.retry++ }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ideas == null && !data.error) item { WorkLoading() }
            if (ideas?.isEmpty() == true) item {
                EmptyPanel(
                    "No schedule ideas to show.",
                    "Ideas appear after recurring requests show up in recent chats with memory enabled.",
                )
            }
            items(ideas.orEmpty(), key = { "${it.title}:${it.timingLabel}:${it.app.orEmpty()}" }) { idea ->
                Panel {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        idea.app?.takeIf { it.isNotBlank() }?.let { AppMark(it, it) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(idea.title, style = MaterialTheme.typography.titleMedium)
                            Caption(listOfNotNull(idea.timingLabel, idea.app).joinToString(" · "))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton({ choose(idea) }, Modifier.heightIn(min = 48.dp), enabled = home.online) {
                            Text("Discuss in Chat")
                        }
                        if (onCreate != null) {
                            OutlinedButton(
                                { onCreate(ScheduleDraft(idea.title, idea.title)) },
                                Modifier.heightIn(min = 48.dp),
                                enabled = home.online,
                            ) {
                                Text("Create schedule")
                            }
                        }
                    }
                }
            }
            if (hiddenSensitive) item {
                Caption("Sensitive schedule ideas stay on your computer.")
            }
        }
    }
}
