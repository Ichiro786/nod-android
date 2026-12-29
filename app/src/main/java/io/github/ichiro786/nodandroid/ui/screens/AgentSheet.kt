@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** The host's own screen polls once a second (src/web/components/browser-screen.tsx), and only while it is looked at. */
private const val WatchEveryMs = 1_000L
private const val RetryEveryMs = 4_000L
private val SheetAvatar = 56.dp

private class MorphShape(private val rect: () -> Rect, private val corner: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = rect()
        val c = corner().coerceIn(0f, minOf(r.width, r.height) / 2)
        return Outline.Rounded(RoundRect(r, CornerRadius(c)))
    }
}

/** What Nod is doing, opened out of its avatar. The panel is laid out once at full size and only its outline moves. */
@Composable
internal fun AgentSheet(
    state: AgentSheetState, home: Home, work: WorkRepository, avatar: NodState,
    takeOver: (String) -> Unit, ask: () -> Unit, stop: () -> Unit,
) {
    if (!state.visible) return
    val colors = MaterialTheme.colorScheme
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val leave = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val scope = rememberCoroutineScope()
    val progress = state.progress
    LaunchedEffect(state.closing) {
        if (state.closing) {
            progress.animateTo(0f, leave)
            state.gone()
        } else progress.animateTo(1f, spatial)
    }
    PredictiveBackHandler(!state.closing) { events ->
        try {
            events.collect { progress.snapTo(1f - .3f * it.progress) }
            state.close()
        } catch (e: CancellationException) {
            scope.launch { progress.animateTo(1f, spatial) }
            throw e
        }
    }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = "What Nod is doing"; isTraversalGroup = true }) {
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.close() } }
            .semantics { onClick("Close") { state.close(); true } }) {
            drawRect(colors.scrim, alpha = (if (Build.VERSION.SDK_INT >= 31) .32f else .56f) * progress.value.coerceIn(0f, 1f))
        }
        val width = minOf(maxWidth - 16.dp, 624.dp)
        val top = insets.calculateTopPadding() + 8.dp
        val height = minOf(maxHeight - top - insets.calculateBottomPadding() - 16.dp, 680.dp)
        val panel = with(density) {
            Rect(Offset((maxWidth - width).toPx() / 2, top.toPx()), Size(width.toPx(), height.toPx()))
        }
        val from = state.origin.takeIf { it.width > 0 } ?: Rect(panel.topCenter, 1f)
        val shape = remember(panel, from) {
            MorphShape({ morphRect(from, panel, progress.value).translate(-panel.left, -panel.top) },
                { from.width / 2 + (with(density) { 32.dp.toPx() } - from.width / 2) * progress.value })
        }
        Box(Modifier.offset(with(density) { panel.left.toDp() }, top).size(width, height)
            .graphicsLayer { progress.value; this.shape = shape; clip = true }
            .background(colors.surfaceContainerLow)
            .pointerInput(Unit) { detectTapGestures { } }) {
            // Words wait until the panel is wide enough to hold them.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((progress.value - .45f) / .4f).coerceIn(0f, 1f) }) {
                SheetBody(state, home, work, takeOver, ask, stop)
            }
        }
        val avatarPx = with(density) { SheetAvatar.toPx() }
        val target = Offset(panel.center.x, panel.top + with(density) { 16.dp.toPx() } + avatarPx / 2)
        NodAvatar(avatar, Modifier.size(SheetAvatar).graphicsLayer {
            val at = morphCenter(from.center, target, progress.value)
            translationX = at.x - avatarPx / 2
            translationY = at.y - avatarPx / 2
            val start = from.width / avatarPx
            scaleX = start + (1f - start) * progress.value
            scaleY = scaleX
        }.clearAndSetSemantics { }, clock = state.clock, drives = false)
    }
}

@Composable
private fun SheetBody(
    state: AgentSheetState, home: Home, work: WorkRepository, takeOver: (String) -> Unit, ask: () -> Unit, stop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val acts = remember(home.current, home.delegated) { home.agentActs() }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(SheetAvatar + 8.dp)) {
            if (home.stoppable) TextButton(stop, Modifier.align(Alignment.CenterStart), enabled = "stop" !in home.submitting) {
                Text(if ("stop" in home.submitting) "Stopping…" else "Stop")
            }
            IconButton({ state.close() }, Modifier.align(Alignment.CenterEnd)) { Icon(Icons.Default.Close, "Close") }
        }
        Text(when {
            !home.online -> "Can’t reach your computer"
            home.handoffTurn != null -> "Waiting for you"
            home.replying -> acts.firstOrNull { it.now }?.label ?: "Working"
            else -> "Nothing running in this chat"
        }, Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        NodSegments(listOf("Activity", "Browser"), if (state.browser) 1 else 0) { state.browser = it == 1 }
        Spacer(Modifier.height(12.dp))
        AnimatedContent(state.browser, Modifier.weight(1f), transitionSpec = { io.github.ichiro786.nodandroid.ui.chromeThrough() }, label = "Agent tab") { browser ->
            if (browser) BrowserPane(home, work, takeOver, ask)
            else if (acts.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Steps show here while Nod works on something you asked for in this chat.",
                    Modifier.padding(24.dp), color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(acts, key = { it.id }) { ActRow(it, Modifier.animateItem()) }
            }
        }
    }
}

@Composable
private fun ActRow(act: AgentAct, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
        .background(if (act.now) colors.secondaryContainer else colors.surfaceContainer)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val ink = if (act.now) colors.onSecondaryContainer else colors.onSurface
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            if (act.now) NodDots(colors.primary, dot = 4.5.dp)
            else Box(Modifier.size(8.dp).background(if (act.kind == ActKind.Browser) colors.tertiary else colors.outlineVariant, CircleShape))
        }
        Column(Modifier.weight(1f)) {
            Text(act.label, color = ink, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            act.site?.let { Text(it, color = if (act.now) ink else colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (act.now) Text("Now", color = ink, style = MaterialTheme.typography.labelMedium)
    }
}

/** Who has the page. Always on screen beside it, and never by colour alone. */
@Composable
internal fun ControlCue(control: BrowserControl, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(when (control) {
        BrowserControl.Idle -> colors.surfaceContainerHighest
        BrowserControl.Nod -> colors.secondaryContainer
        BrowserControl.Offered -> colors.tertiaryContainer
        BrowserControl.Owner -> colors.primary
    }, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Control")
    val ink = when (control) {
        BrowserControl.Idle -> colors.onSurfaceVariant
        BrowserControl.Nod -> colors.onSecondaryContainer
        BrowserControl.Offered -> colors.onTertiaryContainer
        BrowserControl.Owner -> colors.onPrimary
    }
    Row(modifier.background(fill, CircleShape).heightIn(min = 32.dp).padding(horizontal = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (control == BrowserControl.Nod) NodDots(ink, dot = 3.5.dp)
        Text(control.label, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun BrowserPane(home: Home, work: WorkRepository, takeOver: (String) -> Unit, ask: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val owner = LocalLifecycleOwner.current
    var look by remember(work) { mutableStateOf<BrowserLook?>(null) }
    var browser by remember(work) { mutableStateOf<CurrentBrowser?>(null) }
    var lost by remember(work) { mutableStateOf(false) }
    LaunchedEffect(work, home.online) {
        if (!home.online) { look = null; browser = null; return@LaunchedEffect }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    browser = work.browser()
                    look = if (browser == null) BrowserLook.Empty else work.browserLook()
                    lost = false
                } catch (_: Exception) {
                    ensureActive()
                    look = null
                    lost = true
                }
                delay(if (look is BrowserLook.Page) WatchEveryMs else RetryEveryMs)
            }
        }
    }
    val handoff = home.handoffTurn
    val control = browserControl(browser, handoff, driving = false)
    val page = look as? BrowserLook.Page
    Column(Modifier.fillMaxSize().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlCue(control)
            Text(home.browsing?.site ?: browser?.title.orEmpty(), Modifier.weight(1f), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            if (page != null) Image(page.image.asImageBitmap(), "What Nod’s browser shows", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Text(when (val seen = look) {
                BrowserLook.Empty -> "The page appears here when Nod opens one."
                BrowserLook.Private -> "Hidden while something private is on the page."
                is BrowserLook.Unavailable -> seen.reason ?: "The page can’t be shown right now."
                else -> if (!home.online || lost) "Can’t reach Nod’s browser. Trying again." else "Opening the page…"
            }, Modifier.padding(24.dp), color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (page != null && !page.live) Text("Earlier picture", Modifier.align(Alignment.TopEnd).padding(12.dp)
                .background(colors.surface, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
        when {
            handoff != null -> Button({ takeOver(handoff) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = home.online) { Text("Take control") }
            control == BrowserControl.Nod && home.replying -> {
                FilledTonalButton(ask, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = home.canQueue) { Text("Ask for the page") }
                Text("Sends Nod a message. You can take control once it hands the page over.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
