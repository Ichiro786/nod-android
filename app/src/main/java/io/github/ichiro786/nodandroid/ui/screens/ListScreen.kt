package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.NodTab
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun local(value: String) = runCatching {
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault()).format(Instant.parse(value))
}.getOrDefault("Time unavailable")

private fun String.statusLabel() = replace('_', ' ').replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListScreen(tab: NodTab, home: Home, repository: NodRepository, padding: PaddingValues, create: () -> Unit = {}) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val task = home.tasks.find { it.id == selected }
    BackHandler(task != null) { selected = null }
    fun visible(text: String) = if (home.verification.isNotEmpty() || sensitive.containsMatchIn(text)) desktop else text
    val colors = MaterialTheme.colorScheme
    val error = tab.title in home.listErrors
    val empty = when (tab) {
        NodTab.Tasks -> if (home.tasks.isEmpty()) "No tasks yet. Ask Nod to take care of something in Chat." else null
        NodTab.Scheduled -> if (home.schedules.isEmpty()) "Nothing scheduled. Tap + to plan your first check-in." else null
        else -> if (home.activity.isEmpty()) "All quiet. Nod’s latest steps will appear here." else null
    }
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        PullToRefreshBox(home.refreshing, repository::refresh, Modifier.widthIn(max = 640.dp).fillMaxSize()
            .padding(top = padding.calculateTopPadding())) {
            key(task?.id) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 84.dp,
                ), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        if (task != null) TextButton({ selected = null }) { Text("Back to tasks") }
                        Text(visible(task?.title ?: tab.title), style = MaterialTheme.typography.headlineLarge)
                    }
                    if (error) item {
                        Text("Couldn’t load ${tab.title.lowercase()}. Showing the last update.", color = colors.error)
                        TextButton(repository::refresh) { Text("Retry") }
                    }
                    if (empty != null && !home.refreshing && !error && home.online) item { Panel { Text(empty) } }
                    when {
                        task != null -> item { TaskDetail(task, ::visible) }
                        tab == NodTab.Tasks -> {
                            val order = listOf("needs_you", "working", "queued", "waiting", "scheduled", "failed", "cancelled", "done")
                            home.tasks.groupBy { it.status }.entries.sortedBy { order.indexOf(it.key) }.forEach { (status, tasks) ->
                                item { Text("${status.statusLabel()}  ·  ${tasks.size}", style = MaterialTheme.typography.titleMedium) }
                                items(tasks, key = { it.id }) { row ->
                                    Panel(Modifier.animateItem().clickable { selected = row.id }) {
                                        Text(visible(row.title), style = MaterialTheme.typography.titleLarge)
                                        Text(visible(row.question ?: row.result.ifBlank { row.now }))
                                        Caption(local(row.updatedAt))
                                    }
                                }
                            }
                        }
                        tab == NodTab.Scheduled -> {
                            items(home.schedules, key = { it.id }) { schedule ->
                                Panel(Modifier.animateItem()) {
                                    Text(visible(schedule.title), style = MaterialTheme.typography.titleLarge)
                                    Text(when {
                                        !schedule.enabled -> "Paused"
                                        schedule.nextRun != null -> "Next · ${local(schedule.nextRun)}"
                                        else -> "No upcoming run"
                                    }, color = colors.primary)
                                    val last = schedule.lastRun ?: home.runs.firstOrNull { it.scheduleId == schedule.id }
                                    if (last != null) {
                                        Caption("Last · ${last.status.statusLabel()} · ${local(last.createdAt)}")
                                        last.messagePreview?.let { Text(visible(it)) }
                                    } else Caption("Hasn’t run yet")
                                }
                            }
                        }
                        else -> items(home.activity) { item ->
                            Panel {
                                Text(visible(item.step ?: item.title ?: "Working"), style = MaterialTheme.typography.titleMedium)
                                if (item.step != null && item.title != null) Text(visible(item.title))
                                Caption(local(item.since))
                            }
                        }
                    }
                }
            }
            if (tab == NodTab.Scheduled) {
                FloatingActionButton(create, Modifier.align(Alignment.BottomEnd)
                    .padding(bottom = padding.calculateBottomPadding() + 8.dp, end = 16.dp)) {
                    Icon(Icons.Default.Add, "New schedule in Chat")
                }
            }
        }
    }
}

@Composable
private fun TaskDetail(task: Task, visible: (String) -> String) {
    Panel {
        Text(task.status.statusLabel(), color = MaterialTheme.colorScheme.primary)
        Caption("Started · ${local(task.createdAt)}")
        Caption("Updated · ${local(task.updatedAt)}")
        listOfNotNull(task.doneWhen, task.now, task.question, task.result).filter { it.isNotBlank() }.distinct().forEach { Text(visible(it)) }
        if (task.steps.isNotEmpty()) {
            val completed = if (task.status == "done") task.steps.size else task.stepIndex.coerceIn(0, task.steps.size)
            LinearProgressIndicator(progress = { completed.toFloat() / task.steps.size }, modifier = Modifier.fillMaxWidth())
            task.steps.forEachIndexed { index, step ->
                Text(visible(if (index < completed) "✓  $step" else "${index + 1}.  $step"))
            }
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
