package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Band = Stroke(53f)
private val Keyline = Stroke(65f)
private val Orbit = Stroke(13f, cap = StrokeCap.Round)
private val Hub = Offset(185f, 201f)
private val Satellite = Offset(316f, 74f)
private const val Tau = (PI * 2).toFloat()

/** The same 400-unit drawing as nod_mark.xml, with a light keyline on dark backgrounds.
 * Only the header and explicit previews need motion. No polygon rebuilding or frame reads in composition. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodAvatar(state: NodState, modifier: Modifier = Modifier, animated: Boolean = true) {
    val ink = colorResource(R.color.nod_ink)
    val pink = colorResource(R.color.nod_pink)
    val scheme = MaterialTheme.colorScheme
    val outline = scheme.surface.luminance() < .25f
    val motion = animated && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val seconds = remember(state, motion) { mutableFloatStateOf(0f) }
    val accent = remember(state, motion) { Animatable(0f) }
    val scale = if (motion) animateFloatAsState(when (state) {
        Asleep -> .88f
        Working, Listening -> .93f
        else -> 1f
    }, spatial, label = "Nod stance") else null
    if (motion) LaunchedEffect(state, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            when {
                state.needsClock() -> {
                    var last = withInfiniteAnimationFrameMillis { it }
                    val period = if (state == Asleep) 64L else 16L
                    while (true) withInfiniteAnimationFrameMillis { now ->
                        val dt = now - last
                        if (dt >= period) {
                            seconds.floatValue += dt.coerceAtMost(100) / 1000f
                            last = now
                        }
                    }
                }
                state == Idle -> while (true) {
                    delay(2800)
                    accent.animateTo(1f, tween(1050))
                    accent.animateTo(0f, tween(1250))
                }
                state == Done -> {
                    accent.snapTo(-.8f)
                    accent.animateTo(1f, spatial)
                    accent.animateTo(0f, spatial)
                }
                else -> accent.animateTo(0f, keyframes {
                    durationMillis = 410
                    -1f at 60; .75f at 135; -.45f at 205; .2f at 290
                })
            }
        }
    }
    Canvas(modifier.size(50.dp).semantics {
        contentDescription = "Nod, ${state.description}"
        if (state == NeedsYou) liveRegion = LiveRegionMode.Polite
    }) {
        val t = seconds.floatValue
        val beat = accent.value
        val wave = sin(t * Tau / 2.4f)
        val pulse = (1f - cos(t * Tau / 1.6f)) / 2
        val alpha = if (state == Asleep) .62f else 1f
        val unit = size.minDimension / 400f * (scale?.value ?: 1f) * (1 + beat * if (state == Done) .075f else .035f)
        val rise = when (state) {
            NeedsYou -> 16f * pulse * pulse * pulse
            Asleep -> 9f * sin(t * Tau / 5f)
            else -> 0f
        }
        withTransform({
            translate(center.x, center.y - rise * unit)
            scale(unit, unit, Offset.Zero)
            if (state == NodState.Error) rotate(beat * 10f, Offset.Zero)
            translate(-200f, -200f)
        }) {
            if (outline) drawCircle(Color.White, 133f, Hub, alpha * .88f, style = Keyline)
            drawCircle(ink, 133f, Hub, alpha, style = Band)
            when (state) {
                Working -> for (i in 0..2) {
                    drawArc(pink, t * 150f + i * 120, 40f + wave * 20, false,
                        Hub - Offset(133f, 133f), androidx.compose.ui.geometry.Size(266f, 266f), style = Orbit)
                }
                Listening -> for (i in 0..1) {
                    val p = (t / 1.45f + i * .5f) % 1f
                    drawCircle(pink, 19f + p * 85f, Hub, 1f - p, style = Orbit)
                }
                Speaking -> for (i in -2..2) {
                    val x = Hub.x + 30f * i
                    val h = 16f + (1 + sin(t * 10f + i * 1.6f)) * (28f - 7f * kotlin.math.abs(i))
                    drawLine(pink, Offset(x, Hub.y - h), Offset(x, Hub.y + h), 17f, StrokeCap.Round)
                }
                Done -> {
                    val color = if (outline) scheme.onSurface else scheme.tertiary
                    drawLine(color, Offset(130f, 200f), Offset(171f, 240f), 19f, StrokeCap.Round)
                    drawLine(color, Offset(171f, 240f), Offset(243f, 163f), 19f, StrokeCap.Round)
                }
                NodState.Error -> {
                    drawLine(scheme.error, Offset(185f, 144f), Offset(185f, 211f), 23f, StrokeCap.Round)
                    drawCircle(scheme.error, 13f, Offset(185f, 252f))
                }
                NeedsYou -> drawCircle(pink, 68f + 22f * pulse, Satellite, .25f * (1 - pulse))
                else -> Unit
            }
            val dot = when (state) {
                Thinking -> {
                    val angle = t * Tau / 3.2f + .28f * wave - .77f
                    Hub + Offset(155f * cos(angle), 155f * sin(angle))
                }
                Asleep -> Offset(287f + 6f * wave, 322f)
                else -> Satellite
            }
            val radius = when (state) {
                NeedsYou -> 58f + pulse * 9
                Listening -> 55f + 7f * wave
                Idle -> 55f + 4f * beat
                else -> 55f
            }
            drawCircle(pink, radius, dot, alpha)
        }
    }
}
