package io.github.ichiro786.nodandroid.ui.components

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class PopoutAction(val label: String, val icon: ImageVector, val warning: Boolean = false, val run: () -> Unit)

/** Quick reactions for a message: [current] is the owner's, [pick] toggles one and [all] opens the full picker. */
internal class PopoutReactions(val quick: List<String>, val current: String?, val pick: (String) -> Unit, val all: () -> Unit)

/** A message lifted out of the list: where it is ([bounds]) and where the finger is, both in root coordinates. */
internal class Popout(
    val id: String, val bounds: Rect, val finger: Offset, val mine: Boolean, val caption: String?,
    val reactions: PopoutReactions?, val actions: List<List<PopoutAction>>,
    val sidebar: Boolean = false,
)

/** One popout at a time. The lifted row records itself into [layer], so the copy on top is the row itself, not a redraw. */
@Stable
internal class PopoutState(val layer: GraphicsLayer) {
    var current by mutableStateOf<Popout?>(null)
        private set
    internal val progress = Animatable(0f)
    internal var closing by mutableStateOf(false)

    fun open(popout: Popout) { closing = false; current = popout }
    fun close(id: String? = null) { if (id == null || current?.id == id) closing = true }
    internal fun gone() { current = null; closing = false }
    fun holds(id: String) = current?.id == id
}

internal val LocalPopout = compositionLocalOf<PopoutState?> { null }

@Composable
internal fun rememberPopoutState(): PopoutState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { PopoutState(layer) }
}

/** The rest of the app falls out of focus while a message is lifted. Read in the layer block, so nothing recomposes. */
internal fun Modifier.behindPopout(state: PopoutState): Modifier = graphicsLayer {
    val radius = 16.dp.toPx() * state.progress.value.coerceIn(0f, 1f)
    renderEffect = if (radius > .5f && Build.VERSION.SDK_INT >= 31) BlurEffect(radius, radius) else null
}

/** Where the lifted message goes: as close to its own place as the reactions above and the menu below allow. */
internal fun popoutTop(own: Int, peek: Int, above: Int, below: Int, top: Int, bottom: Int): Int {
    val lowest = bottom - below - peek
    val highest = top + above
    return if (lowest <= highest) highest else own.coerceIn(highest, lowest)
}

/** The part of a message taller than its [peek] that stays visible: the part under the finger. */
internal fun peekStart(finger: Int, height: Int, peek: Int): Int =
    if (height <= peek) 0 else (finger - peek / 2).coerceIn(0, height - peek)

@Composable
internal fun PopoutLayer(state: PopoutState) {
    val popout = state.current ?: return
    key(popout) { PopoutContent(state, popout) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PopoutContent(state: PopoutState, popout: Popout) {
    val colors = MaterialTheme.colorScheme
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val scope = rememberCoroutineScope()
    val progress = state.progress
    // Opening and closing drive the same value, so either can interrupt the other from wherever it is.
    LaunchedEffect(state.closing) {
        if (state.closing) {
            progress.animateTo(0f, effects)
            state.gone()
        } else progress.animateTo(1f, spatial)
    }
    PredictiveBackHandler(!state.closing) { events ->
        try {
            events.collect { progress.snapTo(1f - .45f * it.progress) }
            state.close()
        } catch (e: CancellationException) {
            scope.launch { progress.animateTo(1f, spatial) }
            throw e
        }
    }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    var drag by remember { mutableStateOf<Float?>(null) }
    val settle by animateFloatAsState(drag ?: 0f, spatial, label = "Settle options")
    val away = with(LocalDensity.current) { 56.dp.toPx() }
    // Sideways drag moves the whole group with the finger; past the detent it lets go, short of it it springs back.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val dismissDrag = Modifier.pointerInput(Unit) {
        var past = false
        detectHorizontalDragGestures(onDragStart = { drag = 0f; past = false },
            onDragEnd = { if (kotlin.math.abs(drag ?: 0f) > away) state.close(); drag = null },
            onDragCancel = { drag = null }) { _, amount ->
                val moved = (drag ?: 0f) + amount
                drag = moved
                if ((kotlin.math.abs(moved) > away) != past) {
                    past = !past
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.GestureThresholdActivate)
                }
            }
    }
    val optionsName = if (popout.sidebar) "Chat options" else "Message options"
    Box(Modifier.fillMaxSize().semantics { paneTitle = optionsName; isTraversalGroup = true }) {
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.close() } }
            .semantics { onClick(if (popout.sidebar) "Close chat options" else "Close message options") { state.close(); true } }) {
            drawRect(colors.scrim, alpha = (if (Build.VERSION.SDK_INT >= 31) .28f else .56f) * progress.value.coerceIn(0f, 1f))
        }
        Layout(content = {
            Canvas(Modifier.clearAndSetSemantics { }) {
                val shown = progress.value.coerceIn(0f, 1f)
                val room = 8.dp.toPx()
                // A backing for transparent areas of composite replies and lifted sidebar tiles.
                if (!popout.mine) drawRoundRect(colors.surfaceContainerLowest.takeIf { colors.surface.luminance() > .5f } ?: colors.surfaceContainerHigh,
                    Offset(-room, -room), Size(size.width + 2 * room, size.height + 2 * room),
                    CornerRadius(24.dp.toPx()), alpha = shown)
                val hidden = peekStart((popout.finger.y - popout.bounds.top).roundToInt(), popout.bounds.height.roundToInt(), size.height.roundToInt())
                drawContext.canvas.save()
                drawContext.canvas.clipRect(0f, 0f, size.width, size.height)
                translate(top = -hidden.toFloat()) { drawLayer(state.layer) }
                drawContext.canvas.restore()
            }
            Box { popout.reactions?.let { ReactionRow(it, state, dismissDrag) } }
            ActionMenu(popout, state, dismissDrag)
        }) { (message, row, menu), constraints ->
            val width = constraints.maxWidth
            val margin = 12.dp.roundToPx()
            val gap = 18.dp.roundToPx()
            val top = insets.calculateTopPadding().roundToPx() + margin
            val bottom = constraints.maxHeight - insets.calculateBottomPadding().roundToPx() - margin
            val reactions = row.measure(Constraints(maxWidth = width - 2 * margin))
            val options = menu.measure(Constraints(maxWidth = minOf(280.dp.roundToPx(), width - 2 * margin), maxHeight = (bottom - top) * 6 / 10))
            val above = if (reactions.height == 0) 0 else reactions.height + gap
            val below = options.height + gap
            val peek = minOf(popout.bounds.height.roundToInt(), maxOf(72.dp.roundToPx(), bottom - top - above - below))
            val lifted = message.measure(Constraints.fixed(popout.bounds.width.roundToInt().coerceAtLeast(1), peek.coerceAtLeast(1)))
            val hidden = peekStart((popout.finger.y - popout.bounds.top).roundToInt(), popout.bounds.height.roundToInt(), peek)
            val own = popout.bounds.top.roundToInt() + hidden
            val target = popoutTop(own, peek, above, below, top, bottom)
            layout(width, constraints.maxHeight) {
                val x = popout.bounds.left.roundToInt()
                lifted.placeWithLayer(x, own) {
                    val p = progress.value
                    translationX = (drag ?: settle)
                    translationY = (target - own) * p
                    val lift = 1f + .015f * p
                    scaleX = lift; scaleY = lift
                }
                val rowX = (popout.finger.x - reactions.width / 2f).roundToInt().coerceIn(margin, maxOf(margin, width - margin - reactions.width))
                reactions.placeWithLayer(rowX, target - gap - reactions.height) {
                    val p = progress.value
                    translationX = (drag ?: settle)
                    alpha = p.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(((popout.finger.x - rowX) / reactions.width.coerceAtLeast(1)).coerceIn(0f, 1f), 1f)
                    scaleX = lerp(.6f, 1f, p); scaleY = lerp(.6f, 1f, p)
                    translationY = (own - target) * (1 - p)
                }
                val menuX = when {
                    popout.sidebar -> (popout.finger.x - options.width / 2).roundToInt().coerceIn(margin, maxOf(margin, width - margin - options.width))
                    popout.mine -> width - margin - options.width
                    else -> margin + 6.dp.roundToPx()
                }
                options.placeWithLayer(menuX, target + peek + gap) {
                    val p = progress.value
                    translationX = (drag ?: settle)
                    alpha = p.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(((popout.finger.x - menuX) / options.width.coerceAtLeast(1)).coerceIn(0f, 1f), 0f)
                    scaleX = lerp(.8f, 1f, p); scaleY = lerp(.8f, 1f, p)
                    translationY = (own - target) * (1 - p)
                }
            }
        }
    }
}

@Composable
private fun ReactionRow(reactions: PopoutReactions, state: PopoutState, drag: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(drag, shape = CircleShape, color = colors.surfaceContainerHigh, shadowElevation = 2.dp) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            reactions.quick.forEachIndexed { index, emoji ->
                val active = emoji == reactions.current
                Box(Modifier.size(48.dp).graphicsLayer {
                    // Each emoji pops a touch after the one before it.
                    val own = ((state.progress.value - .08f * index) / (1f - .08f * index)).coerceAtLeast(0f)
                    scaleX = lerp(.4f, 1f, own); scaleY = lerp(.4f, 1f, own)
                }.clip(CircleShape).background(if (active) colors.primaryContainer else colors.surfaceContainerHigh)
                    .clickable(role = Role.Button) { state.close(); reactions.pick(emoji) }
                    .semantics {
                        contentDescription = if (active) "Remove $emoji reaction" else "React with $emoji"
                        selected = active
                    }, contentAlignment = Alignment.Center) {
                    Text(emoji, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.headlineSmall)
                }
            }
            FilledTonalIconButton({ state.close(); reactions.all() }, Modifier.size(48.dp).padding(4.dp)) { Icon(Icons.Default.Add, "All emoji") }
        }
    }
}

@Composable
private fun ActionMenu(popout: Popout, state: PopoutState, drag: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(drag.width(260.dp).clip(MaterialTheme.shapes.large).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        popout.actions.filter { it.isNotEmpty() }.forEachIndexed { index, group ->
            Surface(color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.extraSmall) {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    if (index == 0 && popout.caption != null) Text(popout.caption, Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    group.forEach { action ->
                        val ink = if (action.warning) colors.error else colors.onSurface
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { state.close(); action.run() }
                            .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Icon(action.icon, null, Modifier.size(20.dp), tint = if (action.warning) ink else colors.onSurfaceVariant)
                            Text(action.label, color = ink, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}


