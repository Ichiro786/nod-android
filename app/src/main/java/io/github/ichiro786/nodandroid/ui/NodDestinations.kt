package io.github.ichiro786.nodandroid.ui

import androidx.activity.BackEventCompat
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/**
 * The only thing that decides which destination is on screen. The NavHost may keep several composed while the owner
 * jumps between tabs; this lets exactly one of them draw, be touched and be read out:
 *  - switching: the old one fades out completely, then the new one fades in, however often that is interrupted;
 *  - growing: a task opens as a solid container out of its row, so what is behind it is covered, never mixed in;
 *  - swiping back: the current screen is a solid card under the finger, with the previous one dimmed behind it.
 */
@Stable
/** What a destination lays out inside. */
internal class PlaceScope(val padding: PaddingValues)

/** The current entry's id and the room the chrome leaves it. */
internal val LocalChrome = compositionLocalOf<Pair<String?, PaddingValues>> { null to PaddingValues() }

internal class DestinationGate {
    private val rooms = HashMap<String, PlaceScope>()

    /** The chrome changes for the current screen only: one on its way out keeps the room it had, so it never re-lays out under the bars. */
    @Composable
    fun room(id: String): PlaceScope {
        val (current, padding) = LocalChrome.current
        val known = rooms[id]
        if (known != null && (current != id || known.padding == padding)) return known
        return PlaceScope(padding).also { rooms[id] = it }
    }

    private class Place(val shown: State<Float>, val target: State<Boolean>)

    private val places = mutableStateMapOf<String, Place>()

    /** The entry being dragged away by a back swipe. */
    private var swiped by mutableStateOf<String?>(null)
    private var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)

    /** The entry that grew out of a row, and that row in root coordinates. */
    private var grown by mutableStateOf<Pair<String, Rect>?>(null)
    private var growing by mutableStateOf(false)

    fun switching() { swiped = null; growing = false }

    fun swiping(from: NavBackStackEntry, swipeEdge: Int) { swiped = from.id; edge = swipeEdge; growing = false }

    /** Opens [entry] out of [row], or folds it back when it is already the grown one. */
    fun growing(entry: NavBackStackEntry, row: Rect? = null) {
        if (row != null) grown = entry.id to row
        swiped = null
        growing = grown?.first == entry.id
    }

    fun grewFrom(entry: NavBackStackEntry) = grown?.first == entry.id

    private val covering get() = places.size > 1 && (growing && grown?.first in places || swiped in places)

    /** The one destination that takes touches and is read out. While switching it is also the only one drawn. */
    private val front by derivedStateOf {
        val target = places.entries.firstOrNull { it.value.target.value }
        val leaving = swiped?.takeIf { it in places && it != target?.key }
        when {
            leaving != null -> leaving
            target == null -> places.entries.maxByOrNull { it.value.shown.value }?.key
            growing || opacity(target.value.shown.value) > 0f || places.size == 1 -> target.key
            else -> places.entries.maxByOrNull { it.value.shown.value }?.key
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun Destination(entry: NavBackStackEntry, scope: AnimatedContentScope, content: @Composable () -> Unit) {
        val id = entry.id
        val motion = MaterialTheme.motionScheme
        val spatial = growing && grown?.first == id
        val shown = scope.transition.animateFloat({ if (spatial) motion.defaultSpatialSpec() else motion.defaultEffectsSpec() }, label = "Destination") {
            if (it == EnterExitState.Visible) 1f else 0f
        }
        val target = rememberUpdatedState(scope.transition.targetState == EnterExitState.Visible)
        val place = remember(shown) { Place(shown, target) }
        DisposableEffect(id, place) {
            places[id] = place
            onDispose { if (places[id] === place) places.remove(id) }
        }
        val active by remember(id) { derivedStateOf { front == null || front == id } }
        val background = MaterialTheme.colorScheme.background
        val scrim = MaterialTheme.colorScheme.scrim
        val path = remember { Path() }
        Box(
            Modifier
                .graphicsLayer {
                    alpha = when {
                        id !in places -> if (places.isEmpty()) 1f else 0f
                        covering -> 1f
                        front == id -> if (places.size == 1) 1f else opacity(shown.value)
                        else -> 0f
                    }
                }
                .drawWithContent {
                    val part = shown.value
                    val row = grown?.takeIf { growing && it.first == id && places.size > 1 }?.second
                    when {
                        row != null -> {
                            // The container leaves the row at the row's own size, then opens to the whole screen.
                            val bounds = lerp(row, Rect(0f, 0f, size.width, size.height), part.coerceIn(0f, 1f))
                            path.rounded(bounds, 28.dp.toPx() * (1 - part).coerceIn(0f, 1f) + 1f)
                            clipPath(path) {
                                drawRect(background)
                                drawContext.canvas.save()
                                drawContext.canvas.translate(0f, bounds.top)
                                this@drawWithContent.drawContent()
                                drawContext.canvas.restore()
                                // The row's own surface gives way to the screen.
                                drawRect(background, alpha = (1f - part * 2.5f).coerceIn(0f, 1f))
                            }
                        }
                        swiped == id && places.size > 1 -> {
                            path.rounded(Rect(0f, 0f, size.width, size.height), 32.dp.toPx() * ((1 - part) * 8).coerceIn(0f, 1f))
                            clipPath(path) {
                                drawRect(background)
                                this@drawWithContent.drawContent()
                            }
                        }
                        // Leaving: stop at the header's edge, so the header can fade without uncovering what had scrolled under it.
                        !target.value && places.size > 1 && !covering -> clipRect(top = (rooms[id]?.padding?.calculateTopPadding() ?: 0.dp).toPx()) {
                            this@drawWithContent.drawContent()
                        }
                        else -> {
                            drawContent()
                            if (covering) drawRect(scrim, alpha = .32f * (1 - (if (growing) 1 - (grown?.let { places[it.first]?.shown?.value } ?: 0f) else part)).coerceIn(0f, 1f))
                        }
                    }
                }
                .then(if (active) Modifier else Modifier.clearAndSetSemantics { }.pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
                }),
        ) { content() }
    }

    /** +1 when the card leaves to the right, which is where a swipe from the left edge pushes it. */
    val direction get() = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
}

/** Each screen owns one half of a switch, so at every moment at most one is visible. The same curve both ways, so a reversal never jumps. */
internal fun opacity(shown: Float) = ((shown - .5f) * 2).coerceIn(0f, 1f)

private fun Path.rounded(rect: Rect, radius: Float) {
    reset()
    addRoundRect(RoundRect(rect, CornerRadius(radius)))
}

/** A NavHost destination that draws only when [gate] says so. */
internal inline fun <reified T : Any> NavGraphBuilder.place(gate: DestinationGate, noinline content: @Composable PlaceScope.(NavBackStackEntry) -> Unit) =
    composable<T> { entry -> gate.Destination(entry, this) { gate.room(entry.id).content(entry) } }
