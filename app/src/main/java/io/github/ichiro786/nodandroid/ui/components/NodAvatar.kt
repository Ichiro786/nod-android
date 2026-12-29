package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** The body while Nod works, in order: cookie, flower, blob, sunny, and round again. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val WorkShapes = listOf(NodCookie, MaterialShapes.Flower, MaterialShapes.SoftBurst, MaterialShapes.Sunny)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val WorkMorphs = WorkShapes.indices.map { Morph(WorkShapes[it], WorkShapes[(it + 1) % WorkShapes.size]) }

/** One beat for each shape, 3.6 s for the round. */
private const val BeatMs = 900f
private const val TurnPerMs = .03f

/**
 * Nod. The one drawing of the mark, at every size: header, timeline, drawer, setup and empty screens. [state] always
 * comes from the run-state owner ([io.github.ichiro786.nodandroid.data.Home.state]); nothing here decides what Nod is
 * doing. With [animated] false, or animations turned off on the phone, it holds the state's pose.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodAvatar(state: NodState, modifier: Modifier = Modifier, animated: Boolean = true) {
    val label = if (state == NeedsYou) "needs you" else state.name.lowercase()
    val dark = LocalNodDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, dark) { scheme.nodAvatarColors(dark) }
    val drift = scheme.onSurfaceVariant
    val motion = animated && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val transition = if (motion) updateTransition(state, label = "Nod") else null
    // One weight per pose. They share a spring, so they always add up to one and a change can be interrupted by the next.
    val weights = NodState.entries.map { pose ->
        transition?.animateFloat(transitionSpec = { spatial }, label = pose.name) { if (it == pose) 1f else 0f }
            ?: remember(state, pose) { mutableFloatStateOf(if (state == pose) 1f else 0f) }
    }
    val seconds = remember { mutableFloatStateOf(0f) }
    val turn = remember { Animatable(0f) }
    val beat = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    val breath = remember { Animatable(0f) }
    val lids = remember { Animatable(0f) }
    if (motion) {
        // The clock runs only for poses that keep moving, and stops with the screen. Sleep drifts too slowly to need every frame.
        LaunchedEffect(state) {
            if (!state.needsClock()) return@LaunchedEffect
            val every = if (state == Asleep) 40 else 0
            var last = withInfiniteAnimationFrameMillis { it }
            while (true) withInfiniteAnimationFrameMillis { now ->
                val passed = now - last
                if (passed >= every) { last = now; seconds.floatValue += passed.coerceAtMost(100) / 1000f }
            }
        }
        LaunchedEffect(state) {
            if (state == Thinking) {
                var last = withInfiniteAnimationFrameMillis { it }
                while (true) { val now = withInfiniteAnimationFrameMillis { it }; turn.snapTo((turn.value + (now - last).coerceAtMost(100) * TurnPerMs) % 360); last = now }
            }
            // Nine equal waves: the nearest wave looks the same as the start, so it settles instead of spinning back.
            else turn.animateTo((turn.value / (360f / NodWaves)).roundToInt() * (360f / NodWaves), spatial)
        }
        LaunchedEffect(state) {
            if (state == Working) {
                var last = withInfiniteAnimationFrameMillis { it }
                while (true) { val now = withInfiniteAnimationFrameMillis { it }; beat.snapTo((beat.value + (now - last).coerceAtMost(100) / BeatMs) % WorkShapes.size); last = now }
            } else beat.animateTo(if (beat.value > WorkShapes.size / 2f) WorkShapes.size.toFloat() else 0f, spatial)
        }
        LaunchedEffect(state) {
            pop.snapTo(1f)
            if (state == Done) pop.animateTo(1f, keyframes { durationMillis = 480; 1.12f at 140; .97f at 310 })
        }
        LaunchedEffect(state) {
            if (state != Idle) { breath.animateTo(0f, spatial); lids.snapTo(0f); return@LaunchedEffect }
            while (true) {
                delay(2_600)
                breath.animateTo(1f, tween(1_100, easing = FastOutSlowInEasing))
                breath.animateTo(0f, tween(1_400, easing = FastOutSlowInEasing))
                lids.animateTo(1f, tween(90))
                lids.animateTo(0f, tween(130))
            }
        }
    }
    val still = remember { Morph(NodCookie, NodCookie).toPath(0f, Path()) }
    val outline = remember { Path() }
    val line = remember { Path() }
    Canvas(modifier.size(50.dp).semantics {
        contentDescription = "Nod, $label"
        if (state == NeedsYou) liveRegion = LiveRegionMode.Polite
    }) {
        fun part(pose: NodState) = weights[pose.ordinal].value
        fun of(value: (Face) -> Float): Float {
            var sum = 0f
            for (index in Faces.indices) sum += value(Faces[index]) * weights[index].value
            return sum
        }
        val asleep = part(Asleep).coerceIn(0f, 1f)
        val waiting = part(NeedsYou)
        val done = part(Done)
        val phase = seconds.floatValue * (2 * PI / 3.6).toFloat()
        val wave = sin(phase)
        val pulse = (1f - cos(phase * 2)) / 2
        val bounce = pulse * pulse * pulse * waiting
        val unit = size.minDimension / 100 * pop.value * (1 + .045f * breath.value)
        val ink = lerp(colors.ink, colors.asleepInk, asleep)
        withTransform({
            translate(center.x, center.y - 5 * bounce * unit)
            scale(unit, unit, Offset.Zero)
        }) {
            val at = beat.value
            val index = floor(at).toInt()
            val body = if (at - index < .001f && index % WorkShapes.size == 0) still
                else WorkMorphs[index % WorkShapes.size].toPath(EaseInOutCubic.transform(at - index), outline)
            withTransform({
                rotate(turn.value + 5 * wave * part(Working), Offset.Zero)
                scale(94f, 94f, Offset.Zero)
                translate(-.5f, -.5f)
            }) { drawPath(body, lerp(colors.body, colors.asleep, asleep)) }

            val tall = of { it.eyeTall } * (1 - lids.value)
            val wide = of { it.eyeWide }
            val look = 2.4f * part(Thinking) * wave
            for (side in Sides) {
                val x = side * 11.5f + of { it.eyeX } + look
                val y = of { it.eyeY }
                if (tall > 1.2f) drawOval(ink, Offset(x - wide, y - tall), Size(2 * wide, 2 * tall))
                else {
                    val lid = of { it.lid }
                    line.rewind()
                    line.moveTo(x - 6, y)
                    line.quadraticTo(x, y + lid, x + 6, y)
                    drawPath(line, ink, style = EyeStroke)
                }
                if (waiting > .1f) drawCircle(colors.shine, 1.8f * waiting, Offset(x + 1.8f, y - 3))
            }
            val half = of { it.mouthHalf }
            val oh = of { it.oh }.coerceAtLeast(0f)
            val mouth = Offset(of { it.mouthX } + look / 2, of { it.mouthY })
            if (half > .5f) {
                line.rewind()
                line.moveTo(mouth.x - half, mouth.y)
                line.quadraticTo(mouth.x, mouth.y + of { it.curve }, mouth.x + half, mouth.y)
                line.quadraticTo(mouth.x, mouth.y + of { it.drop }, mouth.x - half, mouth.y)
                line.close()
                drawPath(line, ink)
                drawPath(line, ink, style = if (done > .5f) GrinStroke else EyeStroke)
            }
            if (oh > .05f) drawOval(ink, Offset(mouth.x - 4.1f * oh, mouth.y - 5 * oh), Size(8.2f * oh, 10 * oh))

            if (waiting > .1f) {
                val dot = Offset(34f, -29f)
                drawCircle(colors.ring, (9.8f + 1.2f * pulse) * waiting, dot)
                drawCircle(colors.alert, (7.2f + 1.2f * pulse) * waiting, dot)
            }
            if (asleep > .1f) {
                val x = 27f + 3 * wave
                val y = -40f - 5 * wave
                line.rewind()
                line.moveTo(x, y); line.relativeLineTo(10f, 0f); line.relativeLineTo(-10f, 11f); line.relativeLineTo(10f, 0f)
                drawPath(line, drift, alpha = asleep, style = ZStroke)
            }
            if (done > .1f) for (spark in Sparks) {
                val r = spark.second * done
                rotate(12f, spark.first) {
                    drawLine(colors.spark, spark.first - Offset(r, 0f), spark.first + Offset(r, 0f), 3.6f, StrokeCap.Round)
                    drawLine(colors.spark, spark.first - Offset(0f, r), spark.first + Offset(0f, r), 3.6f, StrokeCap.Round)
                }
            }
        }
    }
}

private val Faces = NodState.entries.map { it.face() }
private val Sides = floatArrayOf(-1f, 1f)
private val EyeStroke = Stroke(4.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val GrinStroke = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val ZStroke = Stroke(3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val Sparks = listOf(Offset(-42f, -34f) to 7f, Offset(43f, -27f) to 5f)
