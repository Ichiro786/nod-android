package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
) {
    val record = workRead(work to id, home.refreshCount) { work.task(id) }
    val usage = workRead(work, home.refreshCount) { work.costs() }
    val task = home.tasks.firstOrNull { it.id == id } ?: record.value?.task
    var sheet by remember(id) { mutableStateOf<String?>(null) }
    var stop by remember(id) { mutableStateOf(false) }
    var title by remember(id) { mutableStateOf("") }
    val action = rememberWorkAction()
    val colors = MaterialTheme.colorScheme
    val haze = rememberHazeState()
    var draft by remember(id) { mutableStateOf<ScheduleDraft?>(null) }
    val enabled = home.online && !action.busy
    val canStop = task?.status in listOf("queued", "working", "needs_you", "waiting", "scheduled")

    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        PullToRefreshBox(home.refreshing, repository::refresh,
            Modifier.fillMaxSize().hazeSource(haze).padding(top = padding.calculateTopPadding())) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.workContent(66),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (record.error) item { WorkError("Couldn’t load task details.") { record.retry++ } }
                if (action.error != null) item { WorkError(action.error) }
                if (task == null && !record.error) item { WorkLoading() }
                if (task != null) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(task.status)
                            Text("Started ${local(task.createdAt)}", style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant)
                        }
                    }
                    task.delegation?.let { delegate -> item { Caption("Delegated to ${delegate.name}") } }
                    item { Text(task.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }
                    val completed = if (task.status == "done") task.steps.size else task.stepIndex.coerceIn(0, task.steps.size)
                    if (task.chatTarget() != null) item {
                        FilledTonalButton({
                            action.perform("This conversation is no longer available.") {
                                repository.showTaskMessage(task)
                                openChat()
                            }
                        }, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                            Text(when {
                                task.browserHandoff -> "Review browser request"
                                task.questionMessageId != null -> "Review question in chat"
                                else -> "Show in chat"
                            })
                        }
                    }
                    if (task.steps.isNotEmpty()) {
                        item {
                            LinearWavyProgressIndicator(progress = { completed.toFloat() / task.steps.size },
                                Modifier.fillMaxWidth(), color = colors.tertiary, trackColor = colors.tertiaryContainer)
                        }
                        items(task.steps.size) { index ->
                            val done = index < completed
                            val active = task.status == "working" && index == completed
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                val fill = when {
                                    done -> colors.tertiary
                                    active -> colors.primaryContainer
                                    else -> colors.outlineVariant
                                }
                                val shape = if (active) MaterialShapes.Cookie9Sided.toShape() else CircleShape
                                Box(Modifier.size(24.dp).background(fill, shape), contentAlignment = Alignment.Center) {
                                    if (done) Icon(Icons.Default.Check, "Done", Modifier.size(16.dp), tint = colors.onTertiary)
                                }
                                Text(task.steps[index],
                                    style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    item {
                        val cost = usage.value?.tasks?.get(id)
                        if (cost != null) Caption("${dollars(cost.total)} · last 30 days")
                        if (usage.error) WorkError("Couldn’t load task cost.") { usage.retry++ }
                        if (cost == null && usage.value != null) Caption("No cost recorded in the last 30 days")
                    }
                    val descriptions = listOfNotNull(task.question, task.now, task.result, task.doneWhen).filter(String::isNotBlank).distinct()
                    if (descriptions.isNotEmpty() || task.waitingFor.isNotEmpty() || task.nextCheck != null) item {
                        Panel {
                            descriptions.forEach { Text(it) }
                            task.waitingFor.forEach { Text("Waiting for ${it.who} · ${it.via}") }
                            task.nextCheck?.let { Caption("Next check · ${local(it)}") }
                        }
                    }
                    item {
                        Panel {
                            if (task.status == "done") FilledTonalButton({
                                action.perform("Couldn’t prepare schedule.") {
                                    val result = work.draft(id)
                                    require(repository.safeInput(result.title) && repository.safeInput(result.prompt))
                                    draft = result
                                }
                            }, enabled = enabled) { Text("Schedule this task") }
                            if (task.work != null) {
                                val choice = task.model ?: task.scheduleModel
                                Text(modelState.snapshot?.describe(choice) ?: choice?.modelId ?: "Default model",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            WorkActions {
                                FilledTonalButton({ title = task.title; sheet = "Rename" }, enabled = enabled) { Text("Rename") }
                                if (task.work != null) FilledTonalButton({
                                    if (modelState.snapshot == null) models.load()
                                    sheet = "Model"
                                }, enabled = enabled) { Text("Change model") }
                                FilledTonalButton({ sheet = "Commands" }) { Text("Commands") }
                            }
                        }
                    }
                    val events = record.value?.events.orEmpty().filter { it.type != "message" }.asReversed()
                    if (events.isNotEmpty()) item { Text("Recent steps", style = MaterialTheme.typography.titleMedium) }
                    items(events, key = { "${it.type}:${it.id}" }) { event ->
                        Panel {
                            Text(event.summary)
                            event.site?.let { Text(it) }
                            Caption(local(event.createdAt))
                        }
                    }
                }
            }
        }
        if (task != null) {
            Row(Modifier.align(Alignment.BottomCenter).padding(padding.workContent(4)).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canStop) {
                    Box(Modifier.frosted(haze, CircleShape)) {
                        OutlinedButton({ stop = true }, enabled = enabled) { Text("Stop", color = colors.error) }
                    }
                }
                Button({ prefill("About “${task.title}”: ") }, Modifier.weight(1f).heightIn(min = 56.dp),
                    enabled = home.canSend && repository.safeInput(task.title)) {
                    Icon(Icons.Default.Send, null, Modifier.size(18.dp))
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
                LazyColumn(Modifier.heightIn(max = 540.dp).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        commands.value?.commands?.isEmpty() == true -> item { Text("No commands recorded.") }
                        commands.value == null && !commands.error -> item { WorkLoading() }
                        else -> items(commands.value?.commands.orEmpty().asReversed(), key = { it.id }) { command ->
                            Panel {
                                Caption(command.command)
                                Text(listOfNotNull(command.state.statusLabel(), command.exitCode?.let { "Exit $it" }).joinToString(" · "))
                                command.output?.takeIf { it.isNotBlank() }?.let { Caption(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}
