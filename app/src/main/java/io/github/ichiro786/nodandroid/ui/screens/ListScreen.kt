package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.NodTab
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.components.NodTabIcon
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private fun local(value: String) = runCatching {
    dateTime.withZone(ZoneId.systemDefault()).format(Instant.parse(value))
}.getOrDefault("Time unavailable")

private enum class TaskSegment { Today, All, Scheduled }

private fun String.statusLabel() = when (this) {
    "needs_you" -> "Needs your nod"
    "cancelled" -> "Stopped"
    else -> replace('_', ' ').replaceFirstChar { it.uppercase() }
}

private val taskOrder = listOf("needs_you", "working", "queued", "waiting", "scheduled", "failed", "cancelled", "done")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ListScreen(tab: NodTab, home: Home, repository: NodRepository, padding: PaddingValues, create: () -> Unit = {}) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var segment by rememberSaveable { mutableStateOf(TaskSegment.Today) }
    val task = home.tasks.find { it.id == selected }
    val scheduled = tab == NodTab.Tasks && segment == TaskSegment.Scheduled
    BackHandler(task != null) { selected = null }
    fun visible(text: String) = if (home.verification.isNotEmpty() || sensitive.containsMatchIn(text)) desktop else text
    val colors = MaterialTheme.colorScheme
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val shownTasks = if (segment == TaskSegment.Today) home.tasks.filter { it.showsToday(today, zone) } else home.tasks
    val listName = if (scheduled) "Scheduled" else tab.title
    val error = listName in home.listErrors
    val empty = when {
        scheduled && home.schedules.isEmpty() -> "Nothing scheduled yet."
        tab == NodTab.Tasks && shownTasks.isEmpty() && segment == TaskSegment.Today -> "No active tasks or updates today."
        tab == NodTab.Tasks && shownTasks.isEmpty() -> "No tasks yet. Ask Nod to take care of something in Chat."
        tab == NodTab.Activity && home.activity.isEmpty() -> "Nod’s latest steps will appear here as it works."
        else -> null
    }
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        PullToRefreshBox(
            home.refreshing, repository::refresh,
            Modifier.widthIn(max = 640.dp).fillMaxSize().padding(top = padding.calculateTopPadding()),
        ) {
            key(task?.id) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = padding.calculateStartPadding(direction),
                        end = padding.calculateEndPadding(direction),
                        bottom = padding.calculateBottomPadding() + if (scheduled) 64.dp else 6.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        if (task != null) TextButton({ selected = null }) { Text("Back to tasks") }
                        Text(
                            task?.let { visible(it.title) } ?: tab.title,
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineLarge,
                        )
                    }
                    if (tab == NodTab.Tasks && task == null) item {
                        NodSegments(TaskSegment.entries.map { it.name }, segment.ordinal) { segment = TaskSegment.entries[it] }
                    }
                    if (tab == NodTab.Activity) item {
                        Text("Recent work", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
                    }
                    if (error) item {
                        Text("Couldn’t load ${listName.lowercase()}. Showing the last update.", color = colors.error)
                        TextButton(repository::refresh) { Text("Retry") }
                    }
                    if (task == null && empty != null && !home.refreshing && !error && home.online) item {
                        Panel { Text(empty) }
                    }
                    when {
                        task != null -> item { TaskDetail(task, ::visible) }
                        scheduled -> {
                            items(home.schedules, key = { it.id }) { schedule ->
                                Panel(Modifier.animateItem()) {
                                    Text(visible(schedule.title), style = MaterialTheme.typography.titleLarge)
                                    Text(when {
                                        !schedule.enabled -> "Paused"
                                        schedule.nextRun != null -> "Next · ${local(schedule.nextRun)}"
                                        else -> "No upcoming run"
                                    }, color = colors.tertiary)
                                    val last = schedule.lastRun ?: home.runs.firstOrNull { it.scheduleId == schedule.id }
                                    if (last != null) {
                                        Caption("Last · ${last.status.statusLabel()} · ${local(last.createdAt)}")
                                        last.messagePreview?.let { Text(visible(it)) }
                                    } else Caption("Hasn’t run yet")
                                }
                            }
                        }
                        tab == NodTab.Tasks -> {
                            shownTasks.groupBy { it.status }.entries
                                .sortedBy { taskOrder.indexOf(it.key).takeIf { index -> index >= 0 } ?: taskOrder.size }
                                .forEach { (status, tasks) ->
                                    item {
                                        Text(
                                            "${status.statusLabel()}  ${tasks.size}",
                                            Modifier.padding(start = 4.dp, top = 6.dp).semantics { heading() },
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                    items(tasks, key = { it.id }) { row ->
                                        Surface(
                                            { selected = row.id }, Modifier.animateItem().fillMaxWidth(),
                                            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer,
                                        ) {
                                            Row(
                                                Modifier.padding(16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val (fill, _) = taskTint(row.status)
                                                Box(Modifier.size(34.dp).background(fill, MaterialShapes.Cookie9Sided.toShape()))
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(visible(row.title), style = MaterialTheme.typography.titleMedium)
                                                    val detail = row.question ?: row.result.ifBlank { row.now }
                                                    if (detail.isNotBlank()) Text(visible(detail), color = colors.onSurfaceVariant)
                                                    Caption(local(row.updatedAt))
                                                }
                                                StatusPill(row.status)
                                            }
                                        }
                                    }
                                }
                        }
                        else -> items(home.activity) { item ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(42.dp).background(colors.tertiaryContainer, MaterialTheme.shapes.medium),
                                    contentAlignment = Alignment.Center,
                                ) { NodTabIcon(NodTab.Activity, colors.onTertiaryContainer) }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(visible(item.step ?: item.title ?: "Working"), style = MaterialTheme.typography.bodyLarge)
                                    if (item.step != null && item.title != null) Text(visible(item.title), color = colors.onSurfaceVariant)
                                    Caption(local(item.since))
                                }
                            }
                        }
                    }
                }
            }
            if (scheduled) {
                FloatingActionButton(
                    create, Modifier.align(Alignment.BottomEnd)
                        .padding(bottom = padding.calculateBottomPadding(), end = padding.calculateEndPadding(direction)),
                    shape = MaterialTheme.shapes.large,
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Icon(Icons.Default.Add, "New schedule in Chat")
                }
            }
        }
    }
}

@Composable
private fun taskTint(status: String): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (status) {
        "needs_you" -> colors.secondaryContainer to colors.onSecondaryContainer
        "working", "queued" -> colors.tertiaryContainer to colors.onTertiaryContainer
        "cancelled", "failed" -> colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHigh to colors.onSurface
    }
}

@Composable
private fun StatusPill(status: String) {
    val (fill, ink) = taskTint(status)
    val label = if (status == "needs_you") "Your nod" else status.statusLabel()
    Text(
        label, Modifier.background(fill, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 4.dp),
        color = ink, style = MaterialTheme.typography.labelMedium,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TaskDetail(task: Task, visible: (String) -> String) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(task.status)
            Caption("Started · ${local(task.createdAt)}")
        }
        listOfNotNull(task.doneWhen, task.now, task.question, task.result).filter { it.isNotBlank() }.distinct().forEach {
            Text(visible(it), style = MaterialTheme.typography.bodyLarge)
        }
        if (task.steps.isNotEmpty()) {
            val completed = if (task.status == "done") task.steps.size else task.stepIndex.coerceIn(0, task.steps.size)
            LinearWavyProgressIndicator(
                progress = { completed.toFloat() / task.steps.size }, modifier = Modifier.fillMaxWidth(),
                color = colors.tertiary, trackColor = colors.tertiaryContainer,
            )
            task.steps.forEachIndexed { index, step ->
                val done = index < completed
                val active = task.status == "working" && index == completed
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val fill = when {
                        done -> colors.tertiary
                        active -> colors.primaryContainer
                        else -> colors.outline
                    }
                    val shape = if (active) MaterialShapes.Cookie9Sided.toShape() else CircleShape
                    Box(Modifier.size(if (done || active) 24.dp else 10.dp).background(fill, shape), contentAlignment = Alignment.Center) {
                        if (done) Icon(Icons.Default.Check, "Done", Modifier.size(16.dp), tint = colors.onTertiary)
                    }
                    Text(visible(step), style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Caption("Updated · ${local(task.updatedAt)}")
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = NodMono, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
