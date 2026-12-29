package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.ui.components.NodAvatar
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.ichiro786.nodandroid.ui.components.nodShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import io.github.ichiro786.nodandroid.data.Connection
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.HttpFailure
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
internal fun local(value: String) = runCatching {
    dateTime.withZone(ZoneId.systemDefault()).format(Instant.parse(value))
}.getOrDefault("Time unavailable")

/** The time alone, for rows already grouped under their day. */
internal fun clock(value: String) = runCatching {
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(Instant.parse(value))
}.getOrDefault("Time unavailable")

/** Short enough for a card: the time today, otherwise the day. */
internal fun moment(value: String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val at = runCatching { Instant.parse(value).atZone(zone) }.getOrNull() ?: return ""
    val today = now.atZone(zone).toLocalDate()
    return when (at.toLocalDate()) {
        today -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(at)
        today.minusDays(1) -> "Yesterday"
        else -> DateTimeFormatter.ofPattern(if (at.year == today.year) "MMM d" else "MMM d, yyyy").format(at)
    }
}

/** The heading a day of photos sits under, or null for something with no date. */
internal fun dateHeading(ms: Long, today: java.time.LocalDate = java.time.LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
    if (ms <= 0) return null
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    return when {
        day >= today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        day > today.minusDays(7) -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())
        else -> DateTimeFormatter.ofPattern(if (day.year == today.year) "MMMM" else "MMMM yyyy").format(day)
    }
}

internal fun dollars(amount: Double) = NumberFormat.getCurrencyInstance(Locale.US).format(amount)
internal fun String.statusLabel() = when (this) {
    "needs_you" -> "Needs your nod"
    "cancelled", "interrupted" -> "Stopped"
    "running" -> "Working"
    "succeeded" -> "Done"
    else -> replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal class WorkAction(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    /** [explain] turns a failure into the exact blocker, when there is one. [label] covers the rest. */
    fun perform(label: String, explain: (Exception) -> String? = { null }, block: suspend () -> Unit) {
        if (busy) return
        error = null
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = explain(e) ?: when ((e as? HttpFailure)?.code) {
                    409 -> "Nod’s state changed. Review the latest update and try again."
                    413 -> "This export is too large to share from the phone."
                    else -> label
                }
            } finally {
                busy = false
            }
        }
    }
}

@Composable internal fun rememberWorkAction(): WorkAction {
    val scope = rememberCoroutineScope()
    return remember(scope) { WorkAction(scope) }
}

internal val LocalConnection = compositionLocalOf { Connection.Connected }

internal class WorkRead<T> {
    var value by mutableStateOf<T?>(null)
    var error by mutableStateOf(false)
    var retry by mutableIntStateOf(0)
}

/** Named reads kept for as long as this pairing is on screen, so going back to a screen shows it at once. */
internal val LocalReads = staticCompositionLocalOf<MutableMap<String, WorkRead<*>>> { mutableMapOf() }

/** Loads [load] and reloads when [refresh] changes. With [keep], the last result survives leaving the screen. */
@Composable internal fun <T> workRead(source: Any, refresh: Any?, keep: String? = null, load: suspend () -> T): WorkRead<T> {
    val reads = LocalReads.current
    @Suppress("UNCHECKED_CAST")
    val read = remember(source, keep, reads) {
        if (keep == null) WorkRead() else reads.getOrPut(keep) { WorkRead<T>() } as WorkRead<T>
    }
    val online = LocalConnection.current == Connection.Connected
    LaunchedEffect(source, refresh, read.retry, online) {
        read.error = false
        if (!online) return@LaunchedEffect
        try {
            read.value = load()
            read.error = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            read.error = true
        }
    }
    return read
}

@Composable internal fun WorkError(text: String?, retry: (() -> Unit)? = null) {
    if (text == null || (retry != null && LocalConnection.current != Connection.Connected)) return
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
            if (retry != null) FilledTonalButton(retry) { Text("Retry") }
        }
    }
}

@Composable internal fun WorkField(
    value: String, change: (String) -> Unit, label: String, enabled: Boolean = true,
    singleLine: Boolean = true, keyboard: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), enabled = enabled, label = { Text(label) },
        shape = MaterialTheme.shapes.medium, singleLine = singleLine,
        minLines = if (singleLine) 1 else 3, keyboardOptions = keyboard)
}

@Composable internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = groupShape(0, 1), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable internal fun PaddingValues.workContent(extraBottom: Int = 0): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction), top = calculateTopPadding(), end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + extraBottom.dp,
    )
}

/** The same clearance without the header, for controls pinned above the navigation. */
@Composable internal fun PaddingValues.dockContent(extraBottom: Int = 0): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(start = calculateStartPadding(direction), end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + extraBottom.dp)
}

/** Pull to refresh for a list that scrolls beneath the floating header: the indicator lands below it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun WorkRefresh(
    refreshing: Boolean, refresh: () -> Unit, padding: PaddingValues, modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) { if (!refreshing) pulled = false }
    // Background refreshes stay quiet: only a pull shows the indicator.
    PullToRefreshBox(refreshing && pulled, { pulled = true; refresh() }, modifier, state, indicator = {
        PullToRefreshDefaults.LoadingIndicator(state, refreshing && pulled,
            Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()))
    }, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WorkSheet(
    title: String, close: () -> Unit, secure: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
        shape = NodSheetShape,
        containerColor = if (secure) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
            content()
        }
    }
}

internal fun groupShape(index: Int, count: Int): androidx.compose.ui.graphics.Shape {
    val top = if (index == 0) 24.dp else 6.dp
    val bottom = if (index == count - 1) 24.dp else 6.dp
    return androidx.compose.foundation.shape.RoundedCornerShape(top, top, bottom, bottom)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun WorkLoading() {
    // Offline there is nothing to wait for: a bar that never ends would be a lie.
    if (LocalConnection.current != Connection.Connected) {
        Text("This lives on your computer. It loads when Nod is back.", Modifier.fillMaxWidth().padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        return
    }
    LinearWavyProgressIndicator(Modifier.fillMaxWidth().height(8.dp))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun EmptyPanel(title: String, detail: String? = null) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(Modifier.size(96.dp).clearAndSetSemantics { }, shape = MaterialShapes.Flower.toShape(), color = colors.tertiaryContainer) {
            Box(contentAlignment = Alignment.Center) { NodAvatar(NodState.Idle, Modifier.size(52.dp)) }
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (detail != null) Text(detail, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun WorkBadge(icon: ImageVector, description: String? = null) {
    Surface(Modifier.size(40.dp), shape = nodShape(),
        color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description, Modifier.size(20.dp)) }
    }
}

@Composable internal fun WorkActions(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

/** Three dancing dots in a pill for work still queued, with the status as its accessible label. */
@Composable internal fun QueuedPill(
    label: String = "Task queued",
    fill: Color = MaterialTheme.colorScheme.tertiaryContainer,
    ink: Color = MaterialTheme.colorScheme.onTertiaryContainer,
    modifier: Modifier = Modifier,
) {
    val animation = rememberInfiniteTransition(label = "Queued dots")
    val offsets = List(3) { index ->
        animation.animateFloat(
            initialValue = 0f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 850
                    1f at 180
                    0f at 380
                },
                initialStartOffset = StartOffset(index * 110),
            ),
            label = "Queued dot ${index + 1}",
        )
    }
    Surface(shape = MaterialTheme.shapes.extraSmall, color = fill,
        modifier = modifier.clearAndSetSemantics { contentDescription = label }) {
        Canvas(Modifier.padding(horizontal = 10.dp, vertical = 7.dp).size(width = 18.dp, height = 8.dp)) {
            offsets.forEachIndexed { index, offset ->
                drawCircle(
                    color = ink,
                    radius = 1.75.dp.toPx(),
                    center = Offset((2.dp + 6.dp * index).toPx(), center.y - 2.5.dp.toPx() * offset.value),
                )
            }
        }
    }
}

@Composable internal fun StatusPill(label: String, warning: Boolean = false, quiet: Boolean = false) {
    val c = MaterialTheme.colorScheme
    if (label.equals("Queued", ignoreCase = true) || label.equals("Task queued", ignoreCase = true)) {
        QueuedPill(
            label = label,
            fill = if (warning) c.errorContainer else if (quiet) c.surfaceContainerHighest else c.tertiaryContainer,
            ink = if (warning) c.onErrorContainer else if (quiet) c.onSurface else c.onTertiaryContainer,
        )
        return
    }
    Surface(shape = MaterialTheme.shapes.medium, color = if (warning) c.errorContainer else if (quiet) c.surfaceContainerHighest else c.tertiaryContainer) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

// Clip the stack once so conditional rows can appear or disappear without tracking indices.
internal val innerShape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)

@Composable internal fun GroupedSection(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large),
        verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}
