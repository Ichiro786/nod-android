@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.picker

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.util.lerp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.components.frosted
import io.github.ichiro786.nodandroid.ui.screens.VaultActions
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Draws over the whole app, like the message popout, so the glass can blur the chat it came from. */
@Composable
internal fun PickerLayer(state: PickerState, haze: HazeState) {
    val request = state.request ?: return
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        key(request) { PickerSheet(state, request, haze) }
    }
}

/** The sheet's outline on its way from the plus button to the bottom of the screen. */
private class SheetShape(private val bounds: Rect, private val radius: Float, private val feet: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply {
            addRoundRect(RoundRect(bounds, CornerRadius(radius), CornerRadius(radius), CornerRadius(feet), CornerRadius(feet)))
        })
}

@Composable
private fun PickerSheet(state: PickerState, request: PickerRequest, haze: HazeState) {
    val context = LocalContext.current
    val media = LocalPhoneMedia.current ?: remember { DeviceMedia(context.applicationContext) }
    val library = remember(media) { PickerLibrary(media) }
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val spatial = motion.defaultSpatialSpec<Float>()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val opened = state.opened
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    var view by remember { mutableStateOf<Viewing?>(null) }
    var peek by remember { mutableStateOf<Viewing?>(null) }

    LaunchedEffect(state.closing) {
        if (state.closing) {
            focus.clearFocus()
            opened.animateTo(0f, motion.fastSpatialSpec())
            state.gone()
        } else opened.animateTo(1f, spatial)
    }
    // The finger owns the fold: letting go early springs the sheet open again.
    PredictiveBackHandler(!state.closing && view == null) { events ->
        try {
            events.collect { opened.snapTo(1f - .4f * it.progress) }
            state.close()
        } catch (e: CancellationException) {
            scope.launch { opened.animateTo(1f, spatial) }
            throw e
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = "Attach"; isTraversalGroup = true }) {
        val density = LocalDensity.current
        val height = constraints.maxHeight.toFloat()
        val width = constraints.maxWidth.toFloat()
        val expanded = with(density) { (bars.calculateTopPadding() + 8.dp).toPx() }.coerceAtMost((height - 1f).coerceAtLeast(0f))
        // Low screens (landscape, split screen) have no room for a half-open sheet.
        val collapsed = if (height < with(density) { 560.dp.toPx() }) expanded else height * .42f
        val fling = with(density) { 700.dp.toPx() }
        val top = remember(height, expanded) { Animatable(collapsed) }
        fun drag(delta: Float): Float {
            val next = (top.value + delta).coerceIn(expanded, height)
            val used = next - top.value
            // Undispatched: the next move, or the release, must start from where this one ended.
            if (used != 0f) scope.launch(start = CoroutineStart.UNDISPATCHED) { top.snapTo(next) }
            return used
        }
        suspend fun settle(velocity: Float) {
            val stop = settleAt(top.value, velocity, expanded, collapsed, height, fling)
            if (stop == height) {
                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                focus.clearFocus()
                state.request?.dismissed?.invoke(state.caption)
                top.animateTo(height, spring(stiffness = 700f, visibilityThreshold = 4f), velocity)
                opened.snapTo(0f)
                state.gone()
            } else top.animateTo(stop, spatial, velocity)
        }
        fun expand() { scope.launch { top.animateTo(expanded, spatial) } }
        val nested = remember(top) {
            object : NestedScrollConnection {
                private val moved get() = top.value != expanded && top.value != collapsed
                override fun onPreScroll(available: Offset, source: NestedScrollSource) =
                    if (source == NestedScrollSource.UserInput && available.y < 0 && top.value > expanded) Offset(0f, drag(available.y)) else Offset.Zero
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                    if (source == NestedScrollSource.UserInput && available.y > 0) Offset(0f, drag(available.y)) else Offset.Zero
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!moved) return Velocity.Zero
                    settle(available.y)
                    return available
                }
            }
        }

        Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.close() } }
            .semantics { onClick("Close") { state.close(); true } }) {
            val shown = opened.value.coerceIn(0f, 1f) * ((height - top.value) / (height - collapsed)).coerceIn(0f, 1f)
            drawRect(colors.scrim, alpha = .32f * shown)
        }

        val from = request.origin ?: Rect(width * .1f, height, width * .9f, height)
        fun bounds() = lerp(from, Rect(0f, top.value, width, height + 1f), opened.value.coerceAtLeast(0f)).let {
            Rect(it.left.coerceAtLeast(0f), it.top, it.right.coerceAtMost(width), it.bottom)
        }
        val corner = with(density) { 32.dp.toPx() }
        val hairline = colors.onSurface.copy(alpha = .10f)
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val part = opened.value.coerceIn(0f, 1f)
                    clip = true
                    shape = SheetShape(bounds(), lerp(from.height / 2, corner, part), lerp(from.height / 2, 0f, part))
                    // The button is there before and after the sheet, so the first and last frames hand over to it.
                    alpha = (part * 6).coerceAtMost(1f)
                }
                .frosted(haze, RectangleShape, scrim = true, sheet = true)
                .drawBehind {
                    val edge = bounds()
                    drawRoundRect(hairline, edge.topLeft, Size(edge.width, edge.height + corner), CornerRadius(corner), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                },
        ) {
            Column(
                Modifier.fillMaxWidth().height(with(density) { (height - expanded).toDp() })
                    .offset { IntOffset(0, top.value.roundToInt()) }
                    .graphicsLayer { alpha = ((opened.value - .45f) * 2.2f).coerceIn(0f, 1f) }
                    .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                    .nestedScroll(nested),
            ) {
                Column(Modifier.draggable(rememberDraggableState { drag(it) }, Orientation.Vertical, onDragStopped = { settle(it) })) {
                    Box(Modifier.fillMaxWidth().height(28.dp).semantics {
                        contentDescription = "Attachment sheet"
                        stateDescription = if (top.targetValue == expanded) "Expanded" else "Half open"
                        if (top.targetValue != expanded) expand("Expand") { expand(); true }
                        else collapse("Collapse") { scope.launch { top.animateTo(collapsed, spatial) }; true }
                        dismiss { state.close(); true }
                    }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp, 4.dp).background(colors.onSurfaceVariant.copy(alpha = .5f), CircleShape))
                    }
                    PickerHeader(state, request, library, ::expand)
                    request.chooseModel?.let { choose ->
                        TextButton({ state.close(); choose() }, Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            Text("Model and reasoning")
                            Spacer(Modifier.width(12.dp))
                            Text(request.modelName, Modifier.weight(1f), maxLines = 1,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                        }
                    }
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        NodSegments(PickerTab.entries.map { it.label }, state.tab.ordinal) { state.tab = PickerTab.entries[it]; focus.clearFocus() }
                    }
                }
                library.problem?.let { message ->
                    Surface(Modifier.padding(horizontal = 16.dp), shape = MaterialTheme.shapes.large, color = colors.errorContainer) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(message, Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium)
                            IconButton({ library.problem = null }) { Icon(Icons.Default.Close, "Dismiss picker error") }
                        }
                    }
                }
                PickerContent(state, library, request, Modifier.weight(1f), bars.calculateBottomPadding(),
                    expand = ::expand, open = { view = it }, peek = { peek = it })
            }
            PickerTray(state, Modifier.align(Alignment.BottomCenter).graphicsLayer {
                translationY = (top.value - collapsed).coerceAtLeast(0f)
                alpha = ((opened.value - .45f) * 2.2f).coerceIn(0f, 1f)
            }, library, request.accepts)
        }
        PeekLayer(peek, library)
        view?.let { shown -> key(shown) { PreviewLayer(shown, state, library) { view = null } } }
    }
}

@Composable
private fun PickerHeader(state: PickerState, request: PickerRequest, library: PickerLibrary, expand: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var albums by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val video = state.tab == PickerTab.Videos
    val grid = state.tab == PickerTab.Photos || video
    val shelf = library.shelf(video)
    val access = library.access(video)
    LaunchedEffect(state.tab) { if (searching) { searching = false; library.search("") } }
    val system = rememberSystemPicker(state, library)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(searching && grid, Modifier.weight(1f), transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
        }, label = "Picker heading") { search ->
            if (search) PickerSearch(library.query, "Search ${state.tab.label.lowercase()}", library::search)
            else Box {
                val title = when (state.tab) {
                    PickerTab.Files -> "Files"
                    PickerTab.Camera -> "Camera"
                    else -> shelf.album?.name ?: "Recent"
                }
                if (grid && shelf.albums.size > 1) TextButton({ albums = true }, colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                    modifier = Modifier.semantics { onClick("Choose an album") { albums = true; true } }) {
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Icon(Icons.Default.ArrowDropDown, null)
                } else Text(title, Modifier.padding(horizontal = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                DropdownMenu(albums, { albums = false }, shape = MaterialTheme.shapes.large) {
                    shelf.albums.forEach { album ->
                        DropdownMenuItem({ Text(album.name) }, { albums = false; library.choose(video, album) },
                            trailingIcon = { Text("${album.count}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium) })
                    }
                }
            }
        }
        // Search earns its place once scrolling stops being the quicker way.
        if (grid && access != MediaAccess.None && (searching || shelf.total > 60)) IconButton({
            searching = !searching
            if (searching) expand() else library.search("")
        }) { Icon(if (searching) Icons.Default.Close else Icons.Default.Search, if (searching) "Close search" else "Search") }
        Box {
            IconButton({ more = true }) { Icon(Icons.Default.MoreVert, "More options") }
            DropdownMenu(more, { more = false }, shape = MaterialTheme.shapes.large) {
                DropdownMenuItem({ Text("From Artifacts") }, { more = false; state.close(); request.artifacts() })
                DropdownMenuItem({ Text("Use Android’s photo picker") }, { more = false; system() })
                if (access != MediaAccess.None) DropdownMenuItem({ Text("Manage photo access") }, { more = false; library.manage() })
                request.trust?.let { trust -> VaultActions(trust, request.online, chat = true) { more = false; request.refresh() } }
                request.clearChat?.let { clear ->
                    HorizontalDivider()
                    DropdownMenuItem({ Text("Clear chat") }, { more = false; state.close(); clear() })
                }
            }
        }
        IconButton(state::close) { Icon(Icons.Default.Close, "Close") }
    }
}
