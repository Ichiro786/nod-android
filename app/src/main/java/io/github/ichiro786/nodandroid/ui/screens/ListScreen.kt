package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import io.github.ichiro786.nodandroid.ui.GrowSpot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.components.frosted
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.LocalDate
import java.time.ZoneId

/** From the content clearance down to the pill: a 56dp button centred on it. */
private val FabRise = io.github.ichiro786.nodandroid.ui.navClearance(true) - 15.dp

internal enum class TaskSegment { Today, All, Scheduled }

private val taskOrder = listOf("needs_you", "working", "queued", "waiting", "scheduled", "failed", "cancelled", "done")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TasksScreen(
    home: Home, repository: NodRepository, work: WorkRepository, padding: PaddingValues,
    openTask: (String, TransformOrigin?) -> Unit, prefill: (String) -> Unit, show: TaskSegment? = null, shown: () -> Unit = {},
) {
    var segment by rememberSaveable { mutableStateOf(show ?: TaskSegment.Today) }
    LaunchedEffect(show) { if (show != null) { segment = show; shown() } }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var scheduleId by rememberSaveable(home.botId) { mutableStateOf<String?>(null) }
    var editor by rememberSaveable(home.botId) { mutableStateOf<String?>(null) }
    var ideas by rememberSaveable { mutableStateOf(false) }
    var fab by rememberSaveable { mutableStateOf(false) }
    val scheduled = segment == TaskSegment.Scheduled
    BackHandler(fab || scheduleId != null) {
        if (fab) fab = false else scheduleId = null
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val needle = query.trim()
    val taskGroups = home.tasks.filter {
        (segment != TaskSegment.Today || it.showsToday(today, zone)) &&
            listOfNotNull(it.title, it.now, it.result, it.delegation?.name).any { text -> text.contains(needle, true) }
    }.groupBy { it.status }
    val schedules = home.schedules.filter { it.title.contains(needle, true) }
    val listName = if (scheduled) "Scheduled" else "Tasks"
    val listError = listName in home.listErrors
    val updated = home.listUpdated[listName]
    val stale = !home.online || listError || listName in home.cached
    LaunchedEffect(home.online) { if (!home.online) fab = false }
    val picked = home.schedules.find { it.id == scheduleId }
    val colors = MaterialTheme.colorScheme
    val haze = rememberHazeState()
    // The button sits beside the pill when both fit, and above it on narrow phones.
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val beside = width in 408.dp..640.dp
    val end = if (beside) 12.dp else padding.calculateEndPadding(LocalLayoutDirection.current)
    // While the screen leaves, the pill's clearance is already gone, so this can't go below the edge.
    val bottom = if (beside) (padding.calculateBottomPadding() - FabRise).coerceAtLeast(0.dp) else padding.calculateBottomPadding() + 16.dp

    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        WorkRefresh(home.refreshing, repository::refreshManually, padding, Modifier.fillMaxSize().hazeSource(haze)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.workContent(88),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tasks", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        IconButton({ searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Default.Close else Icons.Default.Search,
                                if (searching) "Close search" else "Search tasks and schedules")
                        }
                    }
                }
                item { Box(Modifier.padding(top = 4.dp, bottom = 12.dp)) { NodSegments(TaskSegment.entries.map { it.name }, segment.ordinal) { segment = TaskSegment.entries[it] } } }
                if (searching) item { Box(Modifier.padding(bottom = 12.dp)) { TrustSearch(query, { query = it }, if (scheduled) "Search schedules" else "Search tasks") } }
                if (stale && updated != null) item {
                    Caption("Last updated · ${local(java.time.Instant.ofEpochMilli(updated).toString())}")
                }
                if (updated == null && !home.online && home.error != null) item {
                    EmptyPanel("No saved ${listName.lowercase()} on this phone.")
                } else if (updated == null && !listError) item {
                    WorkLoading()
                }
                if (listError && home.online) item { WorkError("Couldn’t refresh ${listName.lowercase()}.", repository::refreshManually) }
                if (scheduled) {
                    if (schedules.isEmpty() && updated != null) item {
                        EmptyPanel(if (query.isBlank()) "Nothing scheduled yet." else "No schedules match your search.")
                    }
                    itemsIndexed(schedules, key = { _, row -> row.id }) { index, row ->
                        Surface({ scheduleId = row.id }, Modifier.fillMaxWidth().animateItem(), enabled = !stale,
                            shape = groupShape(index, schedules.size), color = colors.surfaceContainer) {
                            Row(Modifier.heightIn(min = 72.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                WorkShape(if (row.activeRun == null) "scheduled" else "working", flower = true)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                                    Text(scheduleStatus(row), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    val last = row.lastRun ?: home.runs.firstOrNull { it.scheduleId == row.id }
                                    last?.let { Caption("Last · ${it.status.statusLabel()} · ${local(it.createdAt)}") }
                                }
                                row.monthlyUsd?.let { Caption("${dollars(it)}/mo") }
                            }
                        }
                    }
                } else {
                    if (taskGroups.isEmpty() && updated != null) item {
                        EmptyPanel(when {
                            query.isNotBlank() -> "No tasks match your search."
                            segment == TaskSegment.Today -> "No active tasks or updates today."
                            else -> "No tasks yet. Ask Nod to take care of something in Chat."
                        })
                    }
                    taskGroups.entries.sortedBy { (status, _) -> taskOrder.indexOf(status).takeIf { it >= 0 } ?: taskOrder.size }
                        .forEach { (status, rows) ->
                            item {
                                Text("${status.statusLabel()}  ${rows.size}", Modifier.heightIn(min = 48.dp).padding(start = 4.dp, top = 12.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                                val spot = remember { GrowSpot() }
                                Surface({ openTask(row.id, spot.origin()) },
                                    Modifier.fillMaxWidth().animateItem().onPlaced(spot::place), enabled = !stale,
                                    shape = groupShape(index, rows.size), color = colors.surfaceContainer) {
                                    Row(Modifier.heightIn(min = 72.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        WorkShape(row.status)
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            row.delegation?.let { Text(it.name, style = MaterialTheme.typography.labelLarge, color = colors.primary) }
                                            Text(row.title, style = MaterialTheme.typography.titleMedium)
                                            val detail = row.question ?: row.result.ifBlank { row.now }
                                            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium,
                                                color = colors.onSurfaceVariant)
                                        }
                                        StatusPill(row.status)
                                    }
                                }
                            }
                        }
                }
            }
        }
        if (scheduled && home.online) {
            if (fab) {
                Surface({ fab = false }, Modifier.fillMaxSize().frosted(haze, androidx.compose.ui.graphics.RectangleShape, scrim = true),
                    color = Color.Transparent) {}
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(end = end, bottom = bottom)
                .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fab) {
                    FabOption("Watch a page", Icons.Default.Search) { fab = false; prefill("Schedule a watch for ") }
                    FabOption("Daily brief", Icons.Default.DateRange) { fab = false; prefill("Schedule a daily brief ") }
                    FabOption("New schedule", Icons.Default.Add) { fab = false; editor = "" }
                    FabOption("Schedule ideas", Icons.Default.Star) { fab = false; ideas = true }
                    FabOption("Ask Nod to schedule", Icons.Default.Send) { fab = false; prefill("Schedule ") }
                }
                FloatingActionButton({ fab = !fab }, shape = MaterialTheme.shapes.large,
                    containerColor = if (fab) colors.primary else colors.primaryContainer,
                    contentColor = if (fab) colors.onPrimary else colors.onPrimaryContainer) {
                    Icon(if (fab) Icons.Default.Close else Icons.Default.Add, if (fab) "Close schedule menu" else "Open schedule menu")
                }
            }
        } else if (home.online) {
            FloatingActionButton({ prefill("") }, Modifier.align(Alignment.BottomEnd).padding(end = end, bottom = bottom),
                shape = MaterialTheme.shapes.large, containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer) {
                Icon(Icons.Default.Add, "Ask Nod to start a task")
            }
        }
    }
    if (picked != null && editor == null) key(picked.id) {
        ScheduleInfo(picked, home, work, repository.models, { scheduleId = null }, { editor = picked.id })
    }
    editor?.let { id ->
        val saved = home.schedules.find { it.id == id }
        if (id.isEmpty() || saved != null) key(id) {
            ScheduleEditor(saved, home, repository, work) { editor = null }
        }
    }
    if (ideas) ScheduleIdeasSheet(home, work, { ideas = false }) {
        ideas = false
        prefill("Schedule ${it.title} ${it.timingLabel} ")
    }
}

@Composable
private fun FabOption(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Button(action, colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer)) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable internal fun taskTint(status: String): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (status) {
        "needs_you" -> colors.secondaryContainer to colors.onSecondaryContainer
        "working", "running", "queued" -> colors.tertiaryContainer to colors.onTertiaryContainer
        "cancelled", "failed" -> colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHighest to colors.onSurface
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun WorkShape(status: String, flower: Boolean = false, raised: Boolean = false) {
    val shape = when {
        flower -> MaterialShapes.Flower
        status == "working" -> MaterialShapes.Cookie9Sided
        status == "done" -> MaterialShapes.SoftBurst
        else -> MaterialShapes.Sunny
    }
    // [raised] stands on a card that already has the status tint.
    val (fill, ink) = if (raised) MaterialTheme.colorScheme.run { primaryContainer to onPrimaryContainer } else taskTint(status)
    val icon = when (status) {
        "needs_you" -> Icons.Default.Notifications
        "working", "running" -> io.github.ichiro786.nodandroid.ui.components.NodIcons.Spark
        "done", "succeeded" -> Icons.Default.Check
        "cancelled", "failed", "interrupted" -> Icons.Default.Close
        else -> io.github.ichiro786.nodandroid.ui.components.NodIcons.Clock
    }
    Box(Modifier.size(40.dp).background(fill, shape.toShape()), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = ink)
    }
}

@Composable internal fun StatusPill(status: String) {
    val (fill, ink) = taskTint(status)
    val label = if (status == "needs_you") "Your nod" else status.statusLabel()
    Text(label, Modifier.background(fill, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 4.dp),
        color = ink, style = MaterialTheme.typography.labelMedium)
}

@Composable internal fun Caption(text: String) {
    Text(text, style = NodMono, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
