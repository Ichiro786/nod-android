@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val lineStroke = Stroke(4f, cap = StrokeCap.Round)

/**
 * Nod's colours, from the theme: the body is the light primary tone (primaryContainer in light, primary in dark, so
 * Nod stays a bright shape on dark and AMOLED backgrounds), features use its on-colour, and the needs-you dot uses
 * the error role. Material You recolours Nod with the rest of the app.
 */
@Immutable
internal data class NodAvatarColors(
    val body: Color, val asleep: Color, val ink: Color, val alert: Color, val ring: Color, val spark: Color,
)

internal fun ColorScheme.nodAvatarColors(dark: Boolean) = NodAvatarColors(
    body = if (dark) primary else primaryContainer,
    asleep = outline.copy(alpha = .75f),
    ink = if (dark) onPrimary else onPrimaryContainer,
    alert = error,
    ring = surface,
    spark = tertiary,
)

@Composable
private fun nodAvatarColors(): NodAvatarColors {
    val colors = MaterialTheme.colorScheme
    val dark = LocalNodDarkTheme.current
    return remember(colors, dark) { colors.nodAvatarColors(dark) }
}

/** The clock loops every 36 s: a whole number of every cycle below (3.6 s phase, 4 s blink, 0.9 s morph steps). */
private const val ClockLoopNanos = 36_000_000_000L

// The resting body, built once and shared by every avatar. Read-only after creation; drawn on the main thread only.
private val restingBody: Path by lazy {
    Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie9Sided).toPath(0f, Path())
}

/** Paths one avatar rewrites each frame instead of allocating new ones. */
private class NodPaths {
    val outline = Path()
    val leftEye = Path()
    val rightEye = Path()
    val mouth = Path()
    val z = Path()
}

/**
 * Whether [state] moves on its own and needs the frame clock: spin, morph, bounce, drifting Z. Idle and Done hold
 * still between transitions (Idle still blinks, Done still pops), so the header stops redrawing every frame.
 */
internal fun NodState.needsClock() = this != Idle && this != Done

/** The living header avatar. The frame clock runs only while [state] moves or a pose change is animating. */
@Composable
internal fun NodAvatar(state: NodState, modifier: Modifier = Modifier) {
    val label = if (state == NeedsYou) "needs you" else state.name.lowercase()
    val motion = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val transition = updateTransition(state, label = "Nod")
    @Composable
    fun weight(pose: NodState) = transition.animateFloat(
        transitionSpec = { spring(dampingRatio = .85f, stiffness = 260f) }, label = pose.name,
    ) { if (it == pose) 1f else 0f }

    val asleep by weight(Asleep)
    val waiting by weight(NeedsYou)
    val thinking by weight(Thinking)
    val working by weight(Working)
    val done by weight(Done)
    val idle by weight(Idle)
    val pop = remember { Animatable(1f) }
    LaunchedEffect(state, motion) {
        pop.snapTo(1f)
        if (motion && state == Done) pop.animateTo(1f, keyframes {
            durationMillis = 480
            1.14f at 140
            .96f at 310
        })
    }
    // Seconds into the 36 s loop. Paused (holding its value, so nothing jumps) while Nod rests.
    var clock by remember { mutableFloatStateOf(0f) }
    val live = motion && (state.needsClock() || transition.isRunning)
    LaunchedEffect(live) {
        if (!live) return@LaunchedEffect
        val from = (clock * 1e9f).toLong()
        val start = withFrameNanos { it }
        while (true) withFrameNanos { now -> clock = ((from + now - start) % ClockLoopNanos) / 1e9f }
    }
    // While Idle the clock is off, so the blink runs on its own: one 220 ms blink about every 4 s.
    val lid = remember { Animatable(0f) }
    LaunchedEffect(state, motion) {
        lid.snapTo(0f)
        if (!motion || state != Idle) return@LaunchedEffect
        while (true) {
            delay(3780)
            lid.animateTo(0f, keyframes {
                durationMillis = 220
                1f at 110
            })
        }
    }
    val morphs = remember {
        with(MaterialShapes) {
            listOf(Cookie9Sided, Flower, SoftBurst, Sunny, Cookie9Sided).zipWithNext { a, b -> Morph(a, b) }
        }
    }
    val paths = remember { NodPaths() }
    val palette = nodAvatarColors()
    Canvas(modifier.size(50.dp).semantics {
        contentDescription = "Nod, $label"
        if (state == NeedsYou) liveRegion = LiveRegionMode.Polite
    }) {
        val t = if (motion) clock else 0f
        val body = if (working > .001f && motion) {
            val segment = (t / .9f) % 4
            val index = segment.toInt().coerceIn(0, morphs.lastIndex)
            morphs[index].toPath(segment - index, paths.outline)
        } else restingBody
        val clockBlink = if (live) (1 - abs(t % 4 - 3.8f) / .11f).coerceAtLeast(0f) else 0f
        drawNod(t, maxOf(clockBlink, lid.value), pop.value, body, paths, palette, asleep, waiting, thinking, working, done, idle)
    }
}

/**
 * Nod at rest, for message rows: the Idle pose drawn once. No transition, clock or effect, and no state read
 * while drawing, so a scrolling list of replies never redraws it.
 */
@Composable
internal fun NodAvatarStill(modifier: Modifier = Modifier) {
    val paths = remember { NodPaths() }
    val palette = nodAvatarColors()
    Canvas(modifier.size(50.dp).semantics { contentDescription = "Nod" }) {
        drawNod(t = 0f, blink = 0f, pop = 1f, body = restingBody, paths = paths, palette = palette,
            asleep = 0f, waiting = 0f, thinking = 0f, working = 0f, done = 0f, idle = 1f)
    }
}

/** Draws Nod for clock time [t] (seconds) and pose weights in 0..1. Allocates nothing per frame. */
private fun DrawScope.drawNod(
    t: Float, blink: Float, pop: Float, body: Path, paths: NodPaths, palette: NodAvatarColors,
    asleep: Float, waiting: Float, thinking: Float, working: Float, done: Float, idle: Float,
) {
    val phase = t * (2 * PI / 3.6).toFloat()
    val wave = sin(phase)
    val pulse = (1f - cos(phase * 2)) / 2
    val bounce = pulse * pulse * pulse * waiting
    val unit = size.minDimension / 100 * pop * (1 + idle * .0225f * (1 - cos(phase)))
    withTransform({
        translate(center.x, center.y - 5 * bounce * unit)
        scale(unit, unit, Offset.Zero)
    }) {
        val bounds = body.getBounds()
        val fit = 94f / maxOf(bounds.width, bounds.height)
        withTransform({
            rotate(40 * t * thinking + 6 * wave * working, Offset.Zero)
            scale(fit, fit, Offset.Zero)
            translate(-bounds.center.x, -bounds.center.y)
        }) {
            drawPath(body, lerp(palette.body, palette.asleep, asleep))
        }
        val ink = palette.ink

        val height = (7 + 3 * waiting - 2 * working - 7 * (asleep + done + blink * idle)).coerceAtLeast(0f)
        fun eye(side: Float, path: Path) {
            val x = side * 14 + 4 * thinking * wave
            val y = -7 - 5 * thinking
            val width = 4.5f + 2 * waiting
            if (height > 1) drawOval(ink, Offset(x - width, y - height), Size(2 * width, 2 * height))
            else drawPath(path.arc(x, y, 6f, 8 * (asleep - done)), ink, style = lineStroke)
            if (waiting > .1f) drawCircle(Color.White, 2.6f * waiting, Offset(x + 2, y - 4))
        }
        eye(-1f, paths.leftEye)
        eye(1f, paths.rightEye)
        val mouth = paths.mouth.arc(5 * thinking, 9f, 14 - 9 * thinking - 9 * waiting, 18 * idle + 26 * done)
        drawPath(mouth, ink, style = lineStroke)
        if (done > .1f) drawPath(mouth, ink, alpha = done.coerceIn(0f, 1f))
        if (waiting > .1f) {
            drawCircle(ink, 7 * waiting, Offset(0f, 12f))
            val dot = Offset(35f, -35f)
            drawCircle(palette.ring, (13 + 2 * pulse) * waiting, dot)
            drawCircle(palette.alert, (10 + 2 * pulse) * waiting, dot)
        }
        if (asleep > .1f) {
            val z = paths.z.apply {
                reset()
                moveTo(26f + 3 * wave, -42f - 5 * wave)
                relativeLineTo(12f, 0f)
                relativeLineTo(-12f, 13f)
                relativeLineTo(12f, 0f)
            }
            drawPath(z, ink, alpha = asleep.coerceIn(0f, 1f), style = lineStroke)
        }
        if (done > .1f) {
            fun sparkle(at: Offset, radius: Float) {
                rotate(12f, at) {
                    val r = radius * done
                    drawLine(palette.spark, at - Offset(r, 0f), at + Offset(r, 0f), 4f, StrokeCap.Round)
                    drawLine(palette.spark, at - Offset(0f, r), at + Offset(0f, r), 4f, StrokeCap.Round)
                }
            }
            sparkle(Offset(-35f, -31f), 10f)
            sparkle(Offset(38f, -23f), 7f)
        }
    }
}

/** Rewrites this path as a shallow arc centred on ([x], [y]). */
private fun Path.arc(x: Float, y: Float, half: Float, bend: Float) = apply {
    reset()
    moveTo(x - half, y)
    quadraticTo(x, y + bend, x + half, y)
}
