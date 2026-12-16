package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.GrowSpot
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.components.frosted
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

private enum class TaskSegment { Today, All, Scheduled }

private val taskOrder = listOf("needs_you", "working", "queued", "waiting", "scheduled", "failed", "cancelled", "done")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TasksScreen(
    home: Home, repository: NodRepository, work: WorkRepository, padding: PaddingValues,
    sideBySide: Boolean, openTask: (String, TransformOrigin?) -> Unit, prefill: (String) -> Unit,
    requestScheduled: Boolean = false, requestHandled: () -> Unit = {},
) {
    var segment by rememberSaveable { mutableStateOf(TaskSegment.Today) }
    // A /tasks/scheduled link opens straight onto the Scheduled segment.
    LaunchedEffect(requestScheduled) {
        if (requestScheduled) {
            segment = TaskSegment.Scheduled
            requestHandled()
        }
    }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var scheduleId by rememberSaveable(home.botId) { mutableStateOf<String?>(null) }
    var editor by rememberSaveable(home.botId) { mutableStateOf<String?>(null) }
    var ideas by rememberSaveable { mutableStateOf(false) }
    var fab by rememberSaveable { mutableStateOf(false) }
    val scheduled = segment == TaskSegment.Scheduled
    // Predictive Back shrinks and fades the open schedule menu with the gesture; releasing closes it,
    // cancelling restores it. Schedule info is a modal sheet, which handles predictive Back in its own window.
    var menuBack by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = fab) { events ->
        try {
            events.collect { menuBack = it.progress }
            fab = false
        } catch (e: CancellationException) {
            menuBack = 0f
            throw e
        }
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val needle = query.trim()
    val taskGroups = home.tasks.filter {
        (segment != TaskSegment.Today || it.showsToday(today, zone)) &&
            listOf(it.title, it.now, it.result).any { text -> text.contains(needle, true) }
    }.groupBy { it.status }
    val schedules = home.schedules.filter { it.title.contains(needle, true) }
    val listName = if (scheduled) ScheduledList else TasksList
    val listError = listName in home.listErrors
    // Only the list on screen is refetched on every refresh; hidden ones follow ListSync's rules.
    DisposableEffect(repository, listName) {
        val stop = repository.watchList(listName)
        onDispose(stop)
    }
    // Empty means "nothing here" only once this list has loaded, so background refreshes never flash it.
    val listReady = listName in home.loadedLists || listError
    val picked = home.schedules.find { it.id == scheduleId }
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val haze = rememberHazeState()
    val end = padding.calculateEndPadding(LocalLayoutDirection.current)
    val bottom = padding.calculateBottomPadding() + if (sideBySide) (-72).dp else 4.dp

    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        PullToRefreshBox(home.userRefreshing, repository::pullRefresh,
            Modifier.fillMaxSize().hazeSource(haze).padding(top = padding.calculateTopPadding())) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.workContent(if (sideBySide) 8 else 68),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tasks", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        IconButton({ searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Default.Close else Icons.Default.Search,
                                if (searching) "Close search" else "Search tasks and schedules")
                        }
                    }
                }
                item { NodSegments(TaskSegment.entries.map { it.name }, segment.ordinal) { segment = TaskSegment.entries[it] } }
                if (searching) item { WorkField(query, { query = it }, if (scheduled) "Search schedules" else "Search tasks") }
                if (listError) item { WorkError("Couldn’t refresh ${listName.lowercase()}.", repository::pullRefresh) }
                if (scheduled) {
                    if (schedules.isEmpty() && listReady && (!listError || query.isNotBlank())) item {
                        Panel { Text(if (query.isBlank()) "Nothing scheduled yet." else "No schedules match your search.") }
                    }
                    items(schedules, key = { it.id }) { row ->
                        Surface({ scheduleId = row.id }, Modifier.fillMaxWidth().animateItem(),
                            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                    if (taskGroups.isEmpty() && listReady && !listError) item {
                        EmptyState(when {
                            query.isNotBlank() -> "No tasks match your search."
                            segment == TaskSegment.Today -> "No active tasks or updates today."
                            else -> "No tasks yet. Ask Nod to take care of something in Chat."
                        }, if (query.isNotBlank()) NodIcons.Search else NodIcons.Check)
                    }
                    taskGroups.entries.sortedBy { (status, _) -> taskOrder.indexOf(status).takeIf { it >= 0 } ?: taskOrder.size }
                        .forEach { (status, rows) ->
                            item {
                                Text("${status.statusLabel()}  ${rows.size}", Modifier.padding(start = 4.dp, top = 6.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            items(rows, key = { it.id }) { row ->
                                // The task grows out of this row when opened.
                                val spot = remember { GrowSpot() }
                                Surface({ openTask(row.id, spot.origin()) }, Modifier.fillMaxWidth().animateItem().onPlaced(spot::place),
                                    shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        WorkShape(row.status)
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        if (scheduled) {
            AnimatedVisibility(fab, Modifier.fillMaxSize(), enter = fadeIn(motion.defaultEffectsSpec()),
                exit = fadeOut(motion.fastEffectsSpec())) {
                Surface({ fab = false }, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - menuBack }
                    .frosted(haze, MaterialTheme.shapes.extraSmall), color = Color.Transparent) {}
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(end = end, bottom = bottom)
                .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedVisibility(fab,
                    enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec(), Alignment.Bottom),
                    exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec(), Alignment.Bottom)) {
                    Column(
                        Modifier.graphicsLayer {
                            val shrink = 1f - 0.1f * menuBack
                            scaleX = shrink
                            scaleY = shrink
                            alpha = 1f - menuBack
                            transformOrigin = TransformOrigin(1f, 1f)
                        },
                        horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FabOption("Watch a page", Icons.Default.Search) { fab = false; prefill("Schedule a watch for ") }
                        FabOption("Daily brief", Icons.Default.DateRange) { fab = false; prefill("Schedule a daily brief ") }
                        FabOption("New schedule", Icons.Default.Add) { fab = false; editor = "" }
                        FabOption("Schedule ideas", Icons.Default.Star) { fab = false; ideas = true }
                        FabOption("Ask Nod to schedule", Icons.Default.Send) { fab = false; prefill("Schedule ") }
                    }
                }
                FloatingActionButton({ menuBack = 0f; fab = !fab }, shape = MaterialTheme.shapes.large,
                    containerColor = if (fab) colors.primary else colors.primaryContainer,
                    contentColor = if (fab) colors.onPrimary else colors.onPrimaryContainer) {
                    Icon(if (fab) Icons.Default.Close else Icons.Default.Add, if (fab) "Close schedule menu" else "Open schedule menu")
                }
            }
        } else {
            FloatingActionButton({ prefill("") }, Modifier.align(Alignment.BottomEnd).padding(end = end, bottom = bottom),
                shape = MaterialTheme.shapes.large, containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer) {
                Icon(Icons.Default.Add, "Ask Nod to start a task")
            }
        }
    }
    if (picked != null && editor == null) key(picked.id) {
        ScheduleInfo(picked, home, work, { scheduleId = null }, { editor = picked.id })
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
        else -> colors.surfaceContainerHigh to colors.onSurface
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun WorkShape(status: String, flower: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val shape = when {
        flower -> MaterialShapes.Clover4Leaf
        status == "working" -> MaterialShapes.Cookie9Sided
        status == "done" -> MaterialShapes.SoftBurst
        else -> MaterialShapes.Sunny
    }
    val fill = if (status == "working") colors.primaryContainer else taskTint(status).first
    Box(Modifier.size(36.dp).background(fill, shape.toShape()))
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
