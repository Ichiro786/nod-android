package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.frosted

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TaskDetailScreen(
    id: String, home: Home, repository: NodRepository, work: WorkRepository, models: ModelsRepository,
    modelState: ModelsState, padding: PaddingValues, prefill: (String) -> Unit, openChat: () -> Unit,
    openBot: (String) -> Unit = {},
) {
    val record = workRead(work to id, home.refreshCount) { work.task(id) }
    val usage = workRead(work, home.refreshCount) { work.costs() }
    val full = record.value?.task
    val task = full ?: home.tasks.firstOrNull { it.id == id }
    var sheet by remember(id) { mutableStateOf<String?>(null) }
    var stop by remember(id) { mutableStateOf(false) }
    var title by remember(id) { mutableStateOf("") }
    val action = rememberWorkAction()
    val colors = MaterialTheme.colorScheme
    val haze = rememberHazeState()
    var draft by remember(id) { mutableStateOf<ScheduleDraft?>(null) }
    val enabled = home.online && !action.busy
    var all by remember(id) { mutableStateOf(false) }
    val frame = liveView(task, home, work)
    val canStop = task?.status in listOf("queued", "working", "needs_you", "waiting", "scheduled")

    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        WorkRefresh(home.refreshing, repository::refresh, padding, Modifier.fillMaxSize().hazeSource(haze)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.workContent(66),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (record.error) item { WorkError("Couldn’t load task details.") { record.retry++ } }
                if (action.error != null) item { WorkError(action.error) }
                if (task == null && !record.error) item { WorkLoading() }
                if (task != null) {
                    val completed = if (task.status == "done") task.steps.size else task.stepIndex.coerceIn(0, task.steps.size)
                    val closed = task.closed
                    item {
                        val timing = task.closedAt?.let { at ->
                            listOfNotNull(
                                "${if (task.status == "cancelled") "Stopped" else "Finished"} ${moment(at)}",
                                cancelReasonText(task.cancelReason)?.takeIf { task.result.isNotBlank() },
                            )
                        } ?: listOfNotNull("Started ${moment(task.createdAt)}")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(task.status)
                            Text((timing + listOfNotNull(task.delegation?.let { "with ${it.name}" },
                                "step ${(completed + 1).coerceAtMost(task.steps.size)} of ${task.steps.size}".takeIf { task.steps.isNotEmpty() && task.status != "done" })).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                    item { Text(task.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }
                    if (task.steps.isNotEmpty()) item {
                        val shown by androidx.compose.animation.core.animateFloatAsState(completed.toFloat() / task.steps.size, MaterialTheme.motionScheme.slowSpatialSpec(), label = "Steps done")
                        LinearWavyProgressIndicator(progress = { shown.coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = colors.tertiary, trackColor = colors.tertiaryContainer)
                    }
                    val waits = task.status == "needs_you" || task.browserHandoff
                    if (task.chatTarget() != null) item {
                        val show = {
                            action.perform("This conversation is no longer available.") {
                                repository.showTaskMessage(task)
                                openChat()
                            }
                        }
                        val label = when {
                            task.browserHandoff -> "Review browser request"
                            waits && task.questionMessageId != null -> "Review question in chat"
                            else -> "Show in chat"
                        }
                        if (waits) Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.secondaryContainer) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(task.question?.ifBlank { null } ?: "Nod is waiting for your answer.", style = MaterialTheme.typography.titleMedium)
                                Button(show, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled) { Text(label) }
                            }
                        } else OutlinedButton(show, enabled = enabled) { Text(label) }
                    }
                    if (frame != null) item(key = "live") {
                        Box(Modifier.animateItem()) { LiveViewCard(frame, record.value?.events.orEmpty().lastOrNull { it.site != null }?.site) }
                    }
                    if (task.steps.isNotEmpty()) items(task.steps.size, key = { "step:$it" }) { index ->
                        val done = index < completed
                        val active = task.status == "working" && index == completed
                        Row(Modifier.animateItem().heightIn(min = 40.dp).semantics(mergeDescendants = true) { stateDescription = if (done) "Done" else if (active) "Now" else "To do" },
                            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                                when {
                                    done -> Box(Modifier.size(28.dp).background(colors.tertiary, CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = colors.onTertiary)
                                    }
                                    active -> io.github.ichiro786.nodandroid.ui.components.NodAvatar(NodState.Working, Modifier.size(28.dp).clearAndSetSemantics { })
                                    else -> Box(Modifier.size(12.dp).border(2.dp, colors.outlineVariant, CircleShape))
                                }
                            }
                            Text(task.steps[index], color = if (done || active) colors.onSurface else colors.onSurfaceVariant,
                                style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                        }
                    }
                    item {
                        val cost = usage.value?.tasks?.get(id)
                        val acts = record.value?.events.orEmpty().count { it.type == "tool_complete" }
                        if (usage.error) WorkError("Couldn’t load task cost.") { usage.retry++ }
                        else if (usage.value != null) Caption(listOfNotNull(
                            cost?.let { if (task.status == "done") "Cost ${dollars(it.total)}" else "So far ${dollars(it.total)}" } ?: "No cost recorded in the last 30 days",
                            acts.takeIf { it > 0 }?.let { counted(it, "action") }).joinToString(" · "))
                    }
                    val descriptions = listOfNotNull(task.headline, task.now, task.result, task.doneWhen).filter(String::isNotBlank).distinct().filterNot { it in task.steps }
                    if (descriptions.isNotEmpty() || task.waitingFor.isNotEmpty() || task.nextCheck != null) item {
                        Panel {
                            descriptions.forEach { Text(it) }
                            task.waitingFor.forEach { Text("Waiting for ${it.who} · ${it.via}") }
                            task.nextCheck?.let { Caption("Next check · ${local(it)}") }
                        }
                    }
                    if (!closed && (task.revision ?: 0) > (task.appliedRevision ?: 0)) item { Caption("Owner update queued") }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            task.delegation?.let { delegation ->
                                val bot = task.botId
                                if (bot != null) OutlinedButton({ openBot(bot) }, enabled = enabled) {
                                    Text("Open ${delegation.name}")
                                }
                            }
                            if (task.status == "done") FilledTonalButton({
                                action.perform("Couldn’t prepare schedule.") {
                                    val result = work.draft(id)
                                    require(repository.safeInput(result.title) && repository.safeInput(result.prompt))
                                    draft = result
                                }
                            }, enabled = enabled, shapes = pressMorph()) { Text("Schedule this task") }
                            FilledTonalButton({ title = task.title; sheet = "Rename" }, enabled = enabled, shapes = pressMorph()) { Text("Rename") }
                            if (task.work != null) {
                                val choice = task.model ?: task.scheduleModel
                                FilledTonalButton({
                                    if (modelState.snapshot == null) models.load()
                                    sheet = "Model"
                                }, enabled = enabled, shapes = pressMorph()) { Text(modelState.snapshot?.describe(choice) ?: choice?.modelId ?: "Default model") }
                            }
                            FilledTonalButton({ sheet = "Commands" }, shapes = pressMorph()) { Text("Commands") }
                        }
                    }
                    val events = record.value?.events.orEmpty().filter { it.type != "message" }
                    val rows = events.asReversed().grouped()
                    if (rows.isNotEmpty()) item { SectionTitle("What Nod did", rows.size) }
                    val listed = if (all) rows else rows.take(6)
                    items(listed.size, key = { "${listed[it].event.type}:${listed[it].event.id}" }) { index ->
                        val row = listed[index]
                        val event = row.event
                        Surface(Modifier.fillMaxWidth().animateItem(), shape = groupShape(index, listed.size), color = if (event.type == "tool_failed") colors.errorContainer else colors.surfaceContainer) {
                            Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(buildString {
                                        if (row.helper) append("Helper · ")
                                        append(event.summary)
                                        if (row.count > 1) append(" ×${row.count}")
                                    })
                                    event.site?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                                }
                                Caption(moment(event.createdAt))
                            }
                        }
                    }
                    if (rows.size > 6) item { TextButton({ all = !all }) { Text(if (all) "Show less" else "View all (${rows.size})") } }
                }
            }
        }
        if (task != null) {
            Row(Modifier.align(Alignment.BottomCenter).padding(padding.dockContent(4)).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canStop) {
                    // Stop only: the host can't pause a task, so there is no pause button to press for nothing.
                    Box(Modifier.frosted(haze, CircleShape, sheet = true, blur = false).padding(4.dp)) {
                        FilledIconButton({ stop = true }, enabled = enabled, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)) {
                            Icon(NodIcons.Stop, "Stop this task")
                        }
                    }
                }
                Button({ prefill("About “${task.title}”: ") }, Modifier.weight(1f).heightIn(min = 56.dp),
                    enabled = home.canSend && repository.safeInput(task.title)) {
                    Icon(NodIcons.Chat, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ask Nod about this")
                }
            }
        }
    }
    if (stop) AlertDialog(
        onDismissRequest = { if (!action.busy) stop = false }, title = { Text("Stop this task?") },
        text = { Column { Text("Nod will stop working on this task."); WorkError(action.error) } },
        confirmButton = { TextButton({
            action.perform("Couldn’t stop the task.") { work.stopTask(id); stop = false }
        }, enabled = enabled && canStop) { Text("Stop task") } },
        dismissButton = { TextButton({ stop = false }, enabled = !action.busy) { Text("Cancel") } },
    )
    draft?.let { ScheduleEditor(null, home, repository, work, it) { draft = null } }
    when (sheet) {
        "Rename" -> WorkSheet("Rename task", { if (!action.busy) sheet = null }) {
            WorkField(title, { title = it }, "Task name", !action.busy)
            WorkError(action.error)
            Button({ action.perform("Couldn’t rename the task.") { work.renameTask(id, title); sheet = null } },
                Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = enabled && title.trim().length in 1..160 &&
                    repository.safeInput(title)) { Text("Save name") }
        }
        "Model" -> WorkSheet("Task model", { if (!action.busy) sheet = null }) {
            val snapshot = modelState.snapshot
            val save: (ModelSelection?) -> Unit = { choice ->
                action.perform("Couldn’t change the task model.") { work.taskModel(id, choice); sheet = null }
            }
            WorkError(action.error)
            when {
                snapshot != null -> {
                    FilledTonalButton({ save(null) }, enabled = enabled && task?.model != null) { Text("Use default model") }
                    ModelPicker(snapshot, ModelTarget.Chat, Modifier.heightIn(max = 540.dp), null, enabled,
                        { save(it) }, {}, botChoice = task?.model, taskPicker = true)
                }
                modelState.error != null -> WorkError(modelState.error, models::load)
                else -> WorkLoading()
            }
        }
        "Commands" -> WorkSheet("Workspace commands", { sheet = null }) {
            if (task == null) Text("This task is no longer available.") else {
                val commands = workRead(work to id, home.refreshCount) { work.commands(id) }
                WorkError("Couldn’t load workspace commands.".takeIf { commands.error }) { commands.retry++ }
                Caption("Nod runs these in its isolated workspace. You can view them here.")
                LazyColumn(Modifier.heightIn(max = 540.dp).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        commands.value?.commands?.isEmpty() == true -> item { Text("No commands recorded.") }
                        commands.value == null && !commands.error -> item { WorkLoading() }
                        else -> items(commands.value?.commands.orEmpty().asReversed(), key = { it.id }) { command ->
                            Panel {
                                Caption(command.command)
                                Text(listOfNotNull(command.statusLabel(), "Helper".takeIf { command.helper }).joinToString(" · "),
                                    color = if (command.failed) colors.error else colors.onSurfaceVariant)
                                val times = listOfNotNull(command.startedAt?.let { "Started ${moment(it)}" },
                                    command.finishedAt?.let { "Ended ${moment(it)}" })
                                if (times.isNotEmpty()) Caption(times.joinToString(" · "))
                                val output = command.output.orEmpty()
                                if (output.isNotBlank()) Caption(output) else Caption(command.emptyOutput)
                            }
                        }
                    }
                }
            }
        }
    }
}
