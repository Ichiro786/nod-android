@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.graphics.drawscope.Stroke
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
    models: ModelsRepository, health: ModelHealth,
    takeOver: (String) -> Unit, ask: () -> Unit, stop: () -> Unit,
    openTask: (String) -> Unit, openTasks: () -> Unit, openArtifacts: () -> Unit,
) {
    if (!state.visible) return
    val colors = MaterialTheme.colorScheme
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val leave = androidx.compose.animation.core.spring<Float>(dampingRatio = 1f, stiffness = 800f)
    val scope = rememberCoroutineScope()
    val progress = state.progress
    LaunchedEffect(state.closing) {
        if (state.closing) {
            progress.animateTo(0f, leave, initialVelocity = 0f)
            state.gone()
        } else progress.animateTo(1f, spatial)
    }
    PredictiveBackHandler(!state.closing) { events ->
        try {
            events.collect { progress.snapTo(sheetPreview(it.progress)) }
            state.close()
        } catch (e: CancellationException) {
            scope.launch { if (!state.closing && state.visible) progress.animateTo(1f, spatial) }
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
                { from.width / 2 + (with(density) { 32.dp.toPx() } - from.width / 2) * progress.value.coerceAtLeast(0f) })
        }
        Surface(Modifier.offset(with(density) { panel.left.toDp() }, top).size(width, height)
            .graphicsLayer {
                alpha = (progress.value / .15f).coerceIn(0f, 1f)
                this.shape = shape
                clip = true
            }
            .pointerInput(Unit) { detectTapGestures { } },
            color = colors.surfaceContainerLow, contentColor = colors.onSurface) {
            // Words wait until the panel is wide enough to hold them.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((progress.value - .45f) / .4f).coerceIn(0f, 1f) }) {
                SheetBody(state, home, work, models, health, takeOver, ask, stop, openTask, openTasks, openArtifacts)
            }
        }
        val avatarPx = with(density) { SheetAvatar.toPx() }
        val target = Offset(panel.center.x, panel.top + with(density) { 16.dp.toPx() } + avatarPx / 2)
        NodAvatar(avatar, Modifier.size(SheetAvatar).graphicsLayer {
            val inCall = state.flight.elapsed != null
            alpha = if (inCall) ((progress.value - .45f) / .4f).coerceIn(0f, 1f) else 1f
            val at = if (inCall) target else morphCenter(from.center, target, progress.value.coerceAtLeast(0f))
            translationX = at.x - avatarPx / 2
            translationY = at.y - avatarPx / 2
            scaleX = markScale(progress.value)
            scaleY = scaleX
        }.clearAndSetSemantics { }, clock = state.clock, drives = false, meter = LocalVoicePose.current.recording)
    }
}

@Composable
private fun SheetBody(
    state: AgentSheetState, home: Home, work: WorkRepository, models: ModelsRepository, health: ModelHealth,
    takeOver: (String) -> Unit, ask: () -> Unit, stop: () -> Unit,
    openTask: (String) -> Unit, openTasks: () -> Unit, openArtifacts: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val acts = remember(home.current, home.delegated) { home.agentActs() }
    val running = home.tasks.count { it.status == "working" }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(SheetAvatar + 8.dp)) {
            if (home.stoppable) FilledTonalButton(stop, Modifier.align(Alignment.CenterStart), enabled = "stop" !in home.submitting,
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)) {
                Text(if ("stop" in home.submitting) "Stopping…" else "Stop")
            }
            IconButton({ state.close() }, Modifier.align(Alignment.CenterEnd)) { Icon(Icons.Default.Close, "Close") }
        }
        Text(when {
            !home.online -> "Can’t reach your computer"
            home.handoffTurn != null -> "Waiting for you"
            home.replying -> acts.firstOrNull { it.now }?.label ?: "Working"
            running > 0 -> if (running == 1) "Working on a task" else "Working on $running tasks"
            else -> "Nothing running right now"
        }, Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
            color = colors.onSurface, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        val pager = rememberPagerState(state.tab.ordinal) { AgentTab.entries.size }
        val scope = rememberCoroutineScope()
        val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        NodSegments(AgentTab.entries.map { it.name }, pager.targetPage) { scope.launch { pager.animateScrollToPage(it, animationSpec = settle) } }
        HorizontalPager(pager, Modifier.weight(1f).padding(top = 12.dp), pageSpacing = 16.dp, key = { AgentTab.entries[it].name }) { page ->
            when (AgentTab.entries[page]) {
                // Watching costs the computer a capture a second, so only the page in view asks for one.
                AgentTab.Browser -> BrowserPane(home, work, watching = pager.settledPage == page, takeOver, ask)
                AgentTab.Work -> WorkPane(home, openTask, openTasks, openArtifacts)
                AgentTab.Activity -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (home.botId == null) item { ActivityModel(models, health) }
                    if (acts.isEmpty()) item {
                        Text(if (home.online) "Steps show here while Nod works on something you asked for in this chat."
                            else "Reconnect to see what Nod is doing in this chat.",
                            Modifier.fillMaxWidth().padding(24.dp), color = colors.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    items(acts, key = { it.id }) { ActRow(it, Modifier.animateItem()) }
                }
            }
        }
    }
}

@Composable
private fun ActivityModel(models: ModelsRepository, health: ModelHealth) {
    val current by models.state.collectAsState()
    val snapshot = current.snapshot
    val choice = snapshot?.selection
    val connection = snapshot?.connections?.find { it.id == choice?.connectionId }
    val record = if (connection != null && choice != null) health.of(connection, choice.modelId) else null
    val colors = MaterialTheme.colorScheme
    val (dot, status) = when {
        record?.failing() == true -> colors.error to "Last request failed"
        record?.broken == true -> colors.outline to "Not tried since an earlier failure"
        record?.okAt != null -> colors.tertiary to "Last request succeeded"
        else -> colors.outline to "No recent result"
    }
    var open by remember(models) { mutableStateOf(false) }
    Surface({ open = true }, Modifier.fillMaxWidth().semantics { stateDescription = status },
        shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Column(Modifier.weight(1f)) {
                Text("Model and reasoning", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(choice?.let { snapshot?.modelName(it) } ?: "Choose model", style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
    if (open) ModelSheet(models, health) { open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkPane(home: Home, openTask: (String) -> Unit, openTasks: () -> Unit, openArtifacts: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tasks = remember(home.tasks, home.botId) {
        home.tasks.filter { it.visibleIn(home.botId) }.let { all -> all.filter { it.status == "needs_you" } + railTasks(all) }.take(20)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (tasks.isEmpty()) item {
            Text(if (home.online) "No tasks from this chat yet." else "Reconnect to check for tasks in this chat.",
                Modifier.fillMaxWidth().padding(24.dp), color = colors.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        items(tasks, key = { it.id }) { task ->
            Surface({ openTask(task.id) }, Modifier.fillMaxWidth().animateItem(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorkShape(task.status)
                    Column(Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(task.headline.ifBlank { task.status.statusLabel() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(task.status.statusLabel(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item {
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(openTasks) { Text("All tasks") }
                FilledTonalButton(openArtifacts) { Text("Files and artifacts") }
            }
        }
    }
}

/** The page Nod is on and what it did there, in the chat while it happens. Tapping opens the live view. */
@Composable
internal fun BrowserCard(home: Home, open: () -> Unit, modifier: Modifier = Modifier) {
    val acts = remember(home.current, home.delegated) { home.agentActs().filter { it.kind == ActKind.Browser } }
    val now = acts.firstOrNull { it.now } ?: return
    val colors = MaterialTheme.colorScheme
    Surface(open, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp).animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(now.site ?: "Nod’s browser", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Watch", color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
            acts.filter { !it.now }.take(3).asReversed().forEach { act ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(8.dp).background(colors.tertiary, CircleShape))
                    Text(act.label + act.site?.takeIf { it != now.site }?.let { " · $it" }.orEmpty(), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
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
        BrowserControl.Paused -> colors.surfaceContainerHigh
        BrowserControl.Offered -> colors.tertiaryContainer
        BrowserControl.Owner -> colors.primary
    }, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Control")
    val ink = when (control) {
        BrowserControl.Idle -> colors.onSurfaceVariant
        BrowserControl.Nod -> colors.onSecondaryContainer
        BrowserControl.Paused -> colors.onSurface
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
internal fun RemoteCursorOverlay(cursor: ValidCursor, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val pctX = (cursor.x * 100).toInt().coerceIn(0, 100)
    val pctY = (cursor.y * 100).toInt().coerceIn(0, 100)
    Canvas(modifier.semantics { contentDescription = "Remote cursor at $pctX percent across, $pctY percent down" }) {
        val at = Offset(size.width * cursor.x, size.height * cursor.y)
        drawCircle(colors.surface, radius = 9.dp.toPx(), center = at)
        drawCircle(colors.onSurface, radius = 9.dp.toPx(), center = at, style = Stroke(width = 2.dp.toPx()))
        drawCircle(colors.primary, radius = 4.dp.toPx(), center = at)
    }
}

@Composable
private fun BrowserPane(home: Home, work: WorkRepository, watching: Boolean, takeOver: (String) -> Unit, ask: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val action = rememberWorkAction()
    if (watching) ProtectConnectionForm()
    var look by remember(work, watching) { mutableStateOf<BrowserLook?>(null) }
    var browser by remember(work, watching) { mutableStateOf<CurrentBrowser?>(null) }
    var lost by remember(work, watching) { mutableStateOf(false) }
    var controlNotice by remember(work, watching) { mutableStateOf<String?>(null) }
    var controlError by remember(work, watching) { mutableStateOf<String?>(null) }
    suspend fun refreshBrowserNow() {
        runCatching {
            val current = work.browser()
            val currentV1 = current?.validatedControlV1()
            val frame = when {
                current == null -> BrowserLook.Empty
                currentV1?.privacy == BrowserPrivacy.Private -> BrowserLook.Private
                else -> work.browserLook()
            }
            browser = current
            look = frame
            lost = false
        }
    }
    LaunchedEffect(work, home.online, watching) {
        if (!home.online) { look = null; browser = null }
        if (!home.online || !watching) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    val current = work.browser()
                    val v1 = current?.validatedControlV1()
                    val frame = when {
                        current == null -> BrowserLook.Empty
                        current.hasControlV1Capability && (v1?.privacy != BrowserPrivacy.Visible || v1.origin == null) -> BrowserLook.Private
                        else -> work.browserLook()
                    }
                    ensureActive()
                    browser = current
                    look = frame
                    lost = false
                } catch (_: Exception) {
                    ensureActive()
                    look = null
                    browser = null
                    lost = true
                }
                delay(if (look is BrowserLook.Page) WatchEveryMs else RetryEveryMs)
            }
        }
    }
    val hasV1 = browser?.hasControlV1Capability == true
    val v1 = browser?.validatedControlV1()
    val privacy = when {
        look is BrowserLook.Private -> BrowserPrivacy.Private
        v1 != null -> v1.privacy
        else -> BrowserPrivacy.Visible
    }
    val handoffOffer = home.handoffOffer
    val handoff = home.handoffTurn
    // Do not treat a pending/failed metadata read as legacy authorization.
    val canTakeControl = watching && !lost && look != null && privacy == BrowserPrivacy.Visible &&
        canTakeBrowserControl(browser, handoffOffer, handoff, home.online)
    val control = browserControl(browser, handoff, driving = false)
    val page = (look as? BrowserLook.Page)?.takeIf { privacy == BrowserPrivacy.Visible && browser?.acceptsPage(it) == true }
    val cursor = if (hasV1 && page?.live == true && privacy == BrowserPrivacy.Visible) validCursor(page.cursor, privacy, frameVisible = true) ?: v1?.cursor else null
    val siteText = when {
        privacy == BrowserPrivacy.Private -> "Private page"
        v1 != null -> v1.origin.orEmpty()
        else -> home.browsing?.site ?: browser?.title.orEmpty()
    }
    Column(Modifier.fillMaxSize().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlCue(control)
            Text(siteText, Modifier.weight(1f), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            if (page != null) {
                Box(Modifier.aspectRatio(page.image.width.toFloat() / page.image.height)) {
                    Image(page.image.asImageBitmap(), "What Nod’s browser shows", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    if (cursor != null) RemoteCursorOverlay(cursor, Modifier.fillMaxSize())
                }
            } else Text(when (val seen = look) {
                BrowserLook.Empty -> "The page appears here when Nod opens one."
                BrowserLook.Private -> "Hidden while something private is on the page."
                is BrowserLook.Unavailable -> seen.reason ?: "The page can’t be shown right now."
                else -> when {
                    privacy == BrowserPrivacy.Private -> "Hidden while something private is on the page."
                    !home.online -> "Reconnect to see Nod’s browser."
                    lost -> "Can’t reach Nod’s browser. Trying again."
                    else -> "Opening the page…"
                }
            }, Modifier.padding(24.dp), color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (page != null && !page.live) Text("Earlier picture", Modifier.align(Alignment.TopEnd).padding(12.dp)
                .background(colors.surface, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
        if (v1 != null && v1.recentActions.isNotEmpty() && privacy == BrowserPrivacy.Visible) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                v1.recentActions.take(3).forEach { act ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp).semantics(mergeDescendants = true) { },
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(act.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        act.site?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        WorkError(controlError ?: action.error)
        controlNotice?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        when {
            handoff != null -> {
                Button({ takeOver(handoff) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = canTakeControl) { Text("Take control") }
                if (hasV1 && !canTakeControl) Text(when {
                    v1 == null -> "Browser control details couldn’t be verified. Refresh before taking control."
                    privacy == BrowserPrivacy.Private -> "Takeover is blocked on private or payment pages."
                    v1.origin == null -> "Waiting for a verified origin before enabling control."
                    else -> "Waiting for your computer to confirm the handoff message."
                }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            control == BrowserControl.Nod || control == BrowserControl.Paused -> {
                val isPaused = v1?.paused == true || control == BrowserControl.Paused
                val takeoverPending = v1?.takeoverRequest?.state == "pending"
                val pauseAction = if (isPaused) BrowserControlAction.Resume else BrowserControlAction.Pause
                val canPauseResume = v1?.origin != null && privacy == BrowserPrivacy.Visible && home.online && !action.busy && v1.control == BrowserControl.Nod &&
                    (pauseAction == BrowserControlAction.Pause || privacy == BrowserPrivacy.Visible)
                val canRequestTakeover = v1?.origin != null && home.online && !action.busy && v1.control == BrowserControl.Nod &&
                    privacy == BrowserPrivacy.Visible && !takeoverPending && v1.takeoverRequest.state != "offered"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({
                        val currentV1 = v1 ?: return@FilledTonalButton
                        controlNotice = null
                        controlError = null
                        action.perform("Couldn’t change browser control.") {
                            when (val outcome = work.controlBrowser(currentV1, pauseAction)) {
                                is BrowserControlOutcome.Updated -> controlNotice = if (outcome.paused) "Browser paused." else "Browser resumed."
                                is BrowserControlOutcome.Private -> {
                                    look = BrowserLook.Private
                                    controlError = outcome.message ?: "Blocked while something private is on the page."
                                }
                                is BrowserControlOutcome.Conflict -> controlError = outcome.message ?: "The page changed before that request ran."
                            }
                            refreshBrowserNow()
                        }
                    }, Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                        if (v1 == null) stateDescription = "Unavailable until your computer supports $BrowserControlCapability"
                    }, enabled = canPauseResume) { Text(if (isPaused) "Resume" else "Pause") }
                    Button({
                        val currentV1 = v1 ?: return@Button
                        controlNotice = null
                        controlError = null
                        action.perform("Couldn’t request takeover.") {
                            when (val outcome = work.requestBrowserTakeover(currentV1)) {
                                is TakeoverOutcome.Pending -> controlNotice = "Waiting for Nod to pause the page…"
                                is TakeoverOutcome.Offered -> controlNotice = "Nod offered the page. Waiting to confirm handoff…"
                                is TakeoverOutcome.Private -> {
                                    look = BrowserLook.Private
                                    controlError = outcome.message ?: "Takeover is blocked on private or payment pages."
                                }
                                is TakeoverOutcome.Conflict -> controlError = outcome.message ?: when (outcome.state) {
                                    "denied" -> "Takeover request was declined."
                                    else -> "The page changed before Nod could hand it over."
                                }
                            }
                            refreshBrowserNow()
                        }
                    }, Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                        if (v1 == null) stateDescription = "Unavailable until your computer supports $BrowserControlCapability"
                    }, enabled = canRequestTakeover) { Text(if (takeoverPending) "Requested…" else "Request takeover") }
                }
                if (home.replying && control == BrowserControl.Nod) {
                    FilledTonalButton(ask, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = home.canQueue) { Text("Ask for the page") }
                }
                Text(when {
                    !hasV1 -> "Pause, resume and forced takeover need $BrowserControlCapability on your computer. Asking sends Nod a message instead."
                    v1 == null -> "Browser control details couldn’t be verified. Refresh before using these controls."
                    privacy == BrowserPrivacy.Private -> "Takeover is blocked on private or payment pages."
                    takeoverPending -> "Waiting for Nod to pause before handing the page over."
                    else -> "Pause freezes Nod’s actions. Takeover unlocks only once your computer confirms the handoff."
                }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            hasV1 && v1 == null -> Text("Browser control details couldn’t be verified. Refresh before taking control.",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
