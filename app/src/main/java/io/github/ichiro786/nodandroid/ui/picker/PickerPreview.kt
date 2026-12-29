@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.picker

import android.widget.VideoView
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ichiro786.nodandroid.data.MediaItem
import io.github.ichiro786.nodandroid.ui.screens.pressMorph
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Held down, a tile lifts out large enough to judge. Lifting the finger puts it back. */
@Composable
internal fun PeekLayer(viewing: Viewing?, library: PickerLibrary) {
    val motion = MaterialTheme.motionScheme
    val shown = remember { Animatable(0f) }
    var last by remember { mutableStateOf<Viewing?>(null) }
    if (viewing != null) last = viewing
    LaunchedEffect(viewing) {
        if (viewing != null) shown.animateTo(1f, motion.defaultSpatialSpec())
        else { shown.animateTo(0f, motion.fastSpatialSpec()); last = null }
    }
    val current = last ?: return
    val image = rememberThumbnail(current.item, library) ?: return
    val large = rememberPicture(current.item, library, 1280) ?: image
    val scrim = MaterialTheme.colorScheme.scrim
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }.drawBehind { drawRect(scrim, alpha = .4f * shown.value.coerceIn(0f, 1f)) }) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val scale = minOf(width * .86f / large.width, height * .62f / large.height)
        val target = Rect(Offset((width - large.width * scale) / 2, (height - large.height * scale) / 2), androidx.compose.ui.geometry.Size(large.width * scale, large.height * scale))
        Morphing(large, current.from, target) { shown.value }
    }
}

/** A picture on its way between a square tile and its own proportions: cropped at one end, whole at the other. */
@Composable
private fun Morphing(image: ImageBitmap, from: Rect, to: Rect, part: () -> Float) {
    val density = LocalDensity.current
    Image(image, null, Modifier.size(with(density) { to.width.toDp() }, with(density) { to.height.toDp() }).graphicsLayer {
        val now = lerp(from, to, part())
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
        scaleX = now.width / to.width
        scaleY = now.height / to.height
        translationX = now.left
        translationY = now.top
        clip = true
        shape = RoundedCornerShape(lerp(20.dp.toPx(), 28.dp.toPx(), part().coerceIn(0f, 1f)))
    }, contentScale = ContentScale.Crop)
}

@Composable
private fun rememberPicture(item: MediaItem, library: PickerLibrary, side: Int): ImageBitmap? =
    produceState<ImageBitmap?>(null, item.uri) { value = library.media.picture(item, side)?.asImageBitmap() }.value

/** Full screen: pinch or double-tap to zoom, swipe for the next, drag down or go back to return it to its tile. */
@Composable
internal fun PreviewLayer(viewing: Viewing, state: PickerState, library: PickerLibrary, close: () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val spatial = motion.defaultSpatialSpec<Float>()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    val pager = rememberPagerState(viewing.among.indexOfFirst { it.uri == viewing.item.uri }.coerceAtLeast(0)) { viewing.among.size }
    var zoomed by remember { mutableStateOf(false) }
    val item = viewing.among.getOrNull(pager.currentPage) ?: viewing.item
    LaunchedEffect(leaving) {
        if (leaving) { shown.animateTo(0f, motion.fastEffectsSpec()); close() } else shown.animateTo(1f, spatial)
    }
    PredictiveBackHandler(!leaving) { events ->
        try {
            events.collect { shown.snapTo(1f - .35f * it.progress) }
            leaving = true
        } catch (e: CancellationException) {
            scope.launch { shown.animateTo(1f, spatial) }
            throw e
        }
    }
    val threshold = with(LocalDensity.current) { 120.dp.toPx() }
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = "Preview"; isTraversalGroup = true }
        .drawBehind { drawRect(Color.Black, alpha = shown.value.coerceIn(0f, 1f) * (1 - kotlin.math.abs(fall.value) / size.height).coerceIn(0f, 1f)) }
        .pointerInput(Unit) { detectTapGestures { } }) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        HorizontalPager(pager, Modifier.fillMaxSize()
            .draggable(rememberDraggableState { scope.launch(start = CoroutineStart.UNDISPATCHED) { fall.snapTo(fall.value + it) } }, Orientation.Vertical, enabled = !zoomed && !leaving,
                onDragStopped = { velocity ->
                    if (fall.value > threshold || velocity > threshold * 8) { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate); leaving = true }
                    else fall.animateTo(0f, spatial, velocity)
                })
            .graphicsLayer {
                // Opens out of the tile that was tapped, and folds back towards it.
                val part = shown.value
                val scale = lerp((viewing.from.width / width).coerceIn(.1f, 1f), 1f, part) * (1 - (fall.value / height).coerceIn(0f, .3f))
                scaleX = scale; scaleY = scale
                translationX = lerp(viewing.from.center.x - width / 2, 0f, part)
                translationY = lerp(viewing.from.center.y - height / 2, 0f, part) + fall.value
                alpha = (part * 10).coerceIn(0f, 1f)
                clip = true
                shape = RoundedCornerShape(lerp(20.dp.toPx() / scale, 0f, part.coerceIn(0f, 1f)))
            }, pageSpacing = 16.dp, userScrollEnabled = !zoomed, key = { viewing.among[it].uri.toString() }) { page ->
            PreviewPage(viewing.among[page], library, page == pager.currentPage) { if (page == pager.currentPage) zoomed = it }
        }
        val chrome = Modifier.graphicsLayer { alpha = ((shown.value - .6f) * 2.5f).coerceIn(0f, 1f) * (1 - (kotlin.math.abs(fall.value) / threshold)).coerceIn(0f, 1f) }
        Row(chrome.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton({ leaving = true }, Modifier.size(48.dp)) { Icon(Icons.Default.Close, "Close preview") }
            Text(item.name, Modifier.weight(1f).padding(horizontal = 12.dp), color = Color.White, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        }
        val order = state.order(item)
        Row(chrome.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton({
                haptics.performHapticFeedback(if (state.toggle(item)) HapticFeedbackType.ToggleOn else HapticFeedbackType.Reject)
            }, shapes = pressMorph(), modifier = Modifier.heightIn(min = 56.dp).semantics { selected = order > 0 }) {
                OrderBadge(order)
                Text(if (order > 0) "Selected" else if (state.chosen.size >= (state.request?.room ?: 0)) "Message is full" else "Select", Modifier.padding(start = 8.dp))
            }
            if (state.chosen.isNotEmpty()) Button({ leaving = true }, shapes = pressMorph(), modifier = Modifier.heightIn(min = 56.dp)) { Text("Done") }
        }
    }
}

@Composable
private fun PreviewPage(item: MediaItem, library: PickerLibrary, active: Boolean, zoomed: (Boolean) -> Unit) {
    val thumb = rememberThumbnail(item, library)
    val side = LocalConfiguration.current.run { maxOf(screenWidthDp, screenHeightDp) * densityDpi / 160 }.coerceAtMost(3072)
    val image = rememberPicture(item, library, side) ?: thumb
    val scope = rememberCoroutineScope()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val scale = remember { Animatable(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) { playing = false; scale.snapTo(1f); pan = Offset.Zero } }
    LaunchedEffect(scale.value > 1.02f, active) { if (active) zoomed(scale.value > 1.02f) }
    fun held(next: Offset, zoom: Float, size: IntSize) = Offset(
        next.x.coerceIn(-size.width * (zoom - 1) / 2, size.width * (zoom - 1) / 2), next.y.coerceIn(-size.height * (zoom - 1) / 2, size.height * (zoom - 1) / 2))
    Box(Modifier.fillMaxSize().then(if (item.video) Modifier else Modifier
        .pointerInput(item.uri) {
            detectTapGestures(onDoubleTap = { at ->
                val next = if (scale.value > 1.1f) 1f else 2.5f
                val start = pan
                val end = if (next == 1f) Offset.Zero else held((Offset(size.width / 2f, size.height / 2f) - at) * (next - 1), next, size)
                val before = scale.value
                scope.launch { scale.animateTo(next, spatial) { pan = lerp(start, end, if (next == before) 1f else (value - before) / (next - before)) } }
            })
        }
        .pointerInput(item.uri) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.count { it.pressed }
                    // One finger belongs to the pager until the picture is zoomed in.
                    if (fingers > 1 || scale.value > 1.02f) {
                        val next = (scale.value * event.calculateZoom()).coerceIn(1f, 6f)
                        pan = held(pan + event.calculatePan(), next, size)
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { scale.snapTo(next) }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                if (scale.value < 1.02f) pan = Offset.Zero
            }
        }), contentAlignment = Alignment.Center) {
        if (playing) AndroidView({ context ->
            VideoView(context).apply {
                setOnErrorListener { _, _, _ -> playing = false; failed = true; true }
                setOnCompletionListener { playing = false }
                setVideoURI(item.uri)
                start()
            }
        }, onRelease = { it.stopPlayback() })
        else {
            image?.let { Image(it, item.name, Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale.value; scaleY = scale.value; translationX = pan.x; translationY = pan.y
            }, contentScale = ContentScale.Fit) }
            if (item.video) FilledIconButton({ failed = false; playing = true }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(72.dp)) {
                Icon(Icons.Default.PlayArrow, "Play video", Modifier.size(36.dp))
            }
            if (failed) Text("This phone can’t play it here. You can still send it.", Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp), color = Color.White)
        }
    }
}
