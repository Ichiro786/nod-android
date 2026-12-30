package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.components.NodCookie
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
import androidx.compose.ui.geometry.Rect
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
    openTask: (String, Rect?) -> Unit, prefill: (String) -> Unit, show: TaskSegment? = null, shown: () -> Unit = {},
) {
    var segment by rememberSaveable { mutableStateOf(show ?: TaskSegment.Today) }
    LaunchedEffect(show) { if (show != null) { segment = show; shown() } }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var scheduleId by rememberSaveable(home.botId) { mutableStateOf<String?>(null) }
    var editor by rememberSaveable(home.botId) { mutableStateOf<String?>(null) }
    var ideaDraft by remember(home.botId) { mutableStateOf<ScheduleDraft?>(null) }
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
            listOfNotNull(it.title, it.now, it.headline, it.delegation?.name).any { text -> text.contains(needle, true) }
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
    val action = rememberWorkAction()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // The button sits beside the pill when both fit, and above it on narrow phones.
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val beside = width in 408.dp..640.dp
    // The header's status pill hangs below the avatar while tasks run, so the list starts under it.
    val status by androidx.compose.animation.core.animateDpAsState(if (home.online && home.tasks.any { it.status == "working" }) 36.dp else 0.dp, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "Status room")
    val end = if (beside) 12.dp else padding.calculateEndPadding(LocalLayoutDirection.current)
    // While the screen leaves, the pill's clearance is already gone, so this can't go below the edge.
    val bottom = if (beside) (padding.calculateBottomPadding() - FabRise).coerceAtLeast(0.dp) else padding.calculateBottomPadding() + 16.dp

    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        WorkRefresh(home.refreshing, repository::refreshManually, padding, Modifier.fillMaxSize().hazeSource(haze)) {
            LazyColumn(Modifier.fillMaxSize().padding(top = status), contentPadding = padding.workContent(88),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        if (query.isBlank()) EmptyPanel("Nothing scheduled yet", "Nod can watch a page, send a daily brief or repeat any task.") else EmptyPanel("No schedules match your search")
                    }
                    if (schedules.isNotEmpty()) item {
                        val monthly = schedules.filter { it.enabled }.mapNotNull { it.monthlyUsd }.sum()
                        Text(listOfNotNull(counted(schedules.size, "schedule"), "about ${dollars(monthly)} a month".takeIf { monthly > 0 }).joinToString(" · "),
                            Modifier.padding(start = 4.dp, bottom = 4.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (action.error != null) item { WorkError(action.error) }
                    itemsIndexed(schedules, key = { _, row -> row.id }) { _, row ->
                        Surface({ scheduleId = row.id }, Modifier.fillMaxWidth().animateItem(), enabled = !stale,
                            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                            Row(Modifier.heightIn(min = 88.dp).padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                WorkShape(if (row.activeRun == null) "scheduled" else "working", flower = true)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                                    Text(row.timing().cadence(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    Text(scheduleStatus(row), color = if (row.activeRun != null) colors.tertiary else colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    val last = row.lastRun ?: home.runs.firstOrNull { it.scheduleId == row.id }
                                    Caption(listOfNotNull(row.monthlyUsd?.let { "${dollars(it)}/mo" } ?: "cost not known yet",
                                        last?.let { "last ${it.status.statusLabel().lowercase()} ${moment(it.createdAt)}" }).joinToString(" · "))
                                }
                                val revision = row.revision
                                Switch(row.enabled, { on ->
                                    haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                                    action.perform(if (on) "Couldn’t resume “${row.title}”." else "Couldn’t pause “${row.title}”.") { work.setScheduleEnabled(row.id, checkNotNull(revision), on) }
                                }, Modifier.semantics { contentDescription = if (row.enabled) "Pause ${row.title}" else "Resume ${row.title}" },
                                    enabled = !stale && !action.busy && revision != null && (row.enabled || !row.needsInstruction),
                                    thumbContent = { Icon(if (row.enabled) Icons.Default.Check else NodIcons.Pause, null, Modifier.size(SwitchDefaults.IconSize)) })
                            }
                        }
                    }
                    if (query.isBlank() && home.online) item(key = "ideas") {
                        val found = workRead(work, Unit, keep = "ideas") { work.ideas() }.value?.ideas?.filter { !it.sensitive }.orEmpty()
                        if (found.isNotEmpty()) Column(Modifier.padding(top = 12.dp)) {
                            Rail("Ideas from your messages", found.take(6), { it.title + it.timingLabel }, all = { ideas = true }.takeIf { found.size > 1 }) { idea ->
                                RailCard(idea.title, listOfNotNull(idea.timingLabel, idea.app).joinToString(" · "), "Set it up", mark = { WorkShape("idea") }) { prefill("Schedule ${idea.title} ${idea.timingLabel} ") }
                            }
                        }
                    }
                } else {
                    if (taskGroups.isEmpty() && updated != null) item {
                        when {
                            query.isNotBlank() -> EmptyPanel("No tasks match your search")
                            segment == TaskSegment.Today -> EmptyPanel("Nothing on today", "Tasks that are moving, waiting or finished today show up here.")
                            else -> EmptyPanel("No tasks yet", "Ask Nod to take care of something. It becomes a task you can follow here.")
                        }
                    }
                    taskGroups.entries.sortedBy { (status, _) -> taskOrder.indexOf(status).takeIf { it >= 0 } ?: taskOrder.size }
                        .forEach { (status, rows) ->
                            item {
                                Text("${status.statusLabel()}  ${rows.size}", Modifier.heightIn(min = 48.dp).padding(start = 4.dp, top = 12.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            itemsIndexed(rows, key = { _, row -> row.id }) { _, row ->
                                val spot = remember { GrowSpot() }
                                Surface({ openTask(row.id, spot.origin()) },
                                    Modifier.fillMaxWidth().animateItem().onPlaced(spot::place), enabled = !stale,
                                    shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                                    Row(Modifier.heightIn(min = 72.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        WorkShape(row.status)
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            row.delegation?.let { Text(it.name, style = MaterialTheme.typography.labelLarge, color = colors.primary) }
                                            Text(row.title, style = MaterialTheme.typography.titleMedium)
                                            val detail = row.headline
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
        androidx.compose.animation.AnimatedVisibility(fab, enter = androidx.compose.animation.fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = androidx.compose.animation.fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())) {
            Surface({ fab = false }, Modifier.fillMaxSize().frosted(haze, androidx.compose.ui.graphics.RectangleShape, scrim = true).semantics { contentDescription = "Close menu" },
                color = Color.Transparent) {}
        }
        if (home.online) FloatingActionButtonMenu(fab, {
            ToggleFloatingActionButton(fab, { fab = it }, containerColor = ToggleFloatingActionButtonDefaults.containerColor(colors.primaryContainer, colors.primary)) {
                val part = checkedProgress
                Icon(if (part > .5f) Icons.Default.Close else Icons.Default.Add, if (fab) "Close new work menu" else "New work",
                    with(ToggleFloatingActionButtonDefaults) { Modifier.animateIcon({ part }, iconColor(colors.onPrimaryContainer, colors.onPrimary)) })
            }
        // The menu keeps 16dp around its button for itself.
        }, Modifier.align(Alignment.BottomEnd).offset(x = 16.dp - end, y = 16.dp - bottom)) {
            FabOption("New task", NodIcons.Spark) { fab = false; prefill("") }
            FabOption("Watch a page", NodIcons.Globe) { fab = false; prefill("Schedule a watch for ") }
            FabOption("Daily brief", Icons.Default.DateRange) { fab = false; prefill("Schedule a daily brief ") }
            FabOption("New schedule", NodIcons.Clock) { fab = false; editor = "" }
        }
    }
    if (picked != null && editor == null) key(picked.id) {
        ScheduleInfo(picked, home, work, repository.models, { scheduleId = null }, { editor = picked.id })
    }
    editor?.let { id ->
        val saved = home.schedules.find { it.id == id }
        if (id.isEmpty() || saved != null) key(id) {
            ScheduleEditor(saved, home, repository, work, ideaDraft) { editor = null; ideaDraft = null }
        }
    }
    if (ideas) ScheduleIdeasSheet(home, work, { ideas = false }, choose = {
        ideas = false
        prefill("Schedule ${it.title} ${it.timingLabel} ")
    }, onCreate = { ideaDraft = it; ideas = false; editor = "" }, safeInput = repository::safeInput)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingActionButtonMenuScope.FabOption(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FloatingActionButtonMenuItem(action, { Text(label) }, { Icon(icon, null) }, containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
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
        status == "working" -> NodCookie
        status == "done" -> MaterialShapes.SoftBurst
        else -> MaterialShapes.Sunny
    }
    // [raised] stands on a card that already has the status tint.
    val (fill, ink) = if (raised) MaterialTheme.colorScheme.run { primaryContainer to onPrimaryContainer } else taskTint(status)
    val icon = when (status) {
        "needs_you" -> Icons.Default.Notifications
        "working", "running" -> NodIcons.Spark
        "done", "succeeded" -> Icons.Default.Check
        "idea" -> NodIcons.Bulb
        "cancelled", "failed", "interrupted" -> Icons.Default.Close
        else -> NodIcons.Clock
    }
    Box(Modifier.size(40.dp).background(fill, shape.toShape()), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = ink)
    }
}

@Composable internal fun StatusPill(status: String) {
    val (fill, ink) = taskTint(status)
    val label = if (status == "needs_you") "Your nod" else status.statusLabel()
    if (status == "queued") {
        QueuedPill(label, fill, ink)
        return
    }
    Text(label, Modifier.background(fill, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 4.dp),
        color = ink, style = MaterialTheme.typography.labelMedium)
}

@Composable internal fun Caption(text: String) {
    // The narrow space before AM/PM isn't in the mono face.
    Text(text.replace('\u202f', ' '), style = NodMono, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
