package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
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
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val Band = Stroke(53f)
private val Orbit = Stroke(13f, cap = StrokeCap.Round)
private val Comet = Stroke(22f, cap = StrokeCap.Round)
private val DoneStart = Offset(130f, 200f)
private val DoneMid = Offset(171f, 240f)
private val DoneEnd = Offset(243f, 163f)

/** The same 400-unit ring and pink dot drawing as nod_mark.xml, with a theme-adaptive ring (white on dark/AMOLED,
 * black ink on light) and no backing disc. All 9 poses morph smoothly through shared spring/effect transitions.
 * Only the header and explicit previews need motion. No polygon rebuilding or frame reads in composition. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodAvatar(
    state: NodState, modifier: Modifier = Modifier, animated: Boolean = true,
    clock: NodAvatarClock = remember { NodAvatarClock() },
    /** False follows a [clock] another avatar already runs, so the two are one mark in two places. */
    drives: Boolean = true,
    meter: VoiceMeter? = null,
) {
    val lightInk = colorResource(R.color.nod_ink)
    val pink = colorResource(R.color.nod_pink)
    val scheme = MaterialTheme.colorScheme
    val darkSurface = LocalNodDarkTheme.current || scheme.surface.luminance() < .25f
    val targetRing = nodRingColor(darkSurface, lightInk)
    val motion = animated && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val colorEffects = MaterialTheme.motionScheme.defaultEffectsSpec<androidx.compose.ui.graphics.Color>()
    val animatedRing = if (motion) animateColorAsState(targetRing, colorEffects, label = "Nod ring") else null
    val transition = if (motion) updateTransition(state, label = "Nod") else null
    // Shared springs keep spatial weights summing to one across interrupted transitions; fades avoid opacity overshoot.
    val weights = NodState.entries.map { pose ->
        transition?.animateFloat(transitionSpec = { spatial }, label = "${pose.name} weight") { if (it == pose) 1f else 0f }
            ?: remember(state, pose) { mutableFloatStateOf(if (state == pose) 1f else 0f) }
    }
    val fades = NodState.entries.map { pose ->
        transition?.animateFloat(transitionSpec = { effects }, label = "${pose.name} fade") { if (it == pose) 1f else 0f }
            ?: remember(state, pose) { mutableFloatStateOf(if (state == pose) 1f else 0f) }
    }
    val weightBuffer = remember { FloatArray(NodState.entries.size) }
    val fadeBuffer = remember { FloatArray(NodState.entries.size) }
    val motor = clock.motor
    val seconds = clock.seconds
    val angle = clock.angle
    SideEffect { clock.place(state) }
    if (!motion && drives) SideEffect { motor.rest(state); angle.floatValue = motor.angle }
    val accent = remember { Animatable(0f) }
    if (motion) LaunchedEffect(state, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // A pose with a resting place only needs frames until the dot has coasted there.
            if (drives && !state.needsClock()) {
                var last = withFrameMillis { it }
                motor.step(state, 0f)
                while (!motor.settled(state)) withFrameMillis { now ->
                    motor.step(state, (now - last) / 1000f)
                    angle.floatValue = motor.angle
                    last = now
                }
            }
        }
    }
    if (motion) LaunchedEffect(state, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            when {
                state.needsClock() && !drives -> accent.animateTo(0f, spatial)
                state.needsClock() -> coroutineScope {
                    launch { accent.animateTo(0f, spatial) }
                    var last = withInfiniteAnimationFrameMillis { it }
                    // Asleep only drifts, so it runs at a quarter of the frames. Everything else follows the display.
                    val period = if (state == Asleep) 64L else 1L
                    while (true) withInfiniteAnimationFrameMillis { now ->
                        val dt = now - last
                        if (dt >= period) {
                            val step = dt.coerceAtMost(100) / 1000f
                            seconds.floatValue += step
                            motor.step(state, step, sin(seconds.floatValue * NodTau / 2.4f))
                            angle.floatValue = motor.angle
                            last = now
                        }
                    }
                }
                state == Idle -> {
                    accent.animateTo(0f, spatial)
                    while (true) {
                        delay(2800)
                        accent.animateTo(1f, tween(1050))
                        accent.animateTo(0f, tween(1250))
                    }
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
    Canvas(modifier.size(HeaderMark).semantics {
        contentDescription = "Nod, ${state.description}"
        if (state == NeedsYou) liveRegion = LiveRegionMode.Polite
    }) {
        val entries = NodState.entries
        for (i in entries.indices) {
            weightBuffer[i] = weights[i].value
            fadeBuffer[i] = fades[i].value.coerceIn(0f, 1f)
        }
        val t = if (motion) seconds.floatValue else 0f
        val beat = if (motion) accent.value else 0f
        val wave = sin(t * NodTau / 2.4f)
        val pulse = if (motion) heartbeat(t) else .35f
        val ring = animatedRing?.value ?: targetRing
        val alpha = blendPoseScalar(fadeBuffer) { it.poseAlpha() }.coerceIn(0f, 1f)
        val stance = blendPoseScalar(weightBuffer) { it.poseScale() }
        val beatScale = fadeBuffer[Done.ordinal] * beat * .075f + fadeBuffer[Idle.ordinal] * beat * .035f
        val unit = size.minDimension / 400f * stance * (1 + beatScale)
        val rise = blendRise(weightBuffer, t, pulse)
        val errorTurn = fadeBuffer[NodState.Error.ordinal] * beat * 10f
        val dotRadius = blendDotRadius(weightBuffer, state, wave)
        val dot = dotOffset(dotRadius, angle.floatValue)
        val centring = blendCentring(weightBuffer)
        val radius = blendDotSize(weightBuffer, pulse, wave, beat).coerceAtLeast(1f)
        withTransform({
            translate(center.x + (200f - NodHub.x) * centring * unit, center.y - (rise + (NodHub.y - 200f) * centring) * unit)
            scale(unit, unit, Offset.Zero)
            if (abs(errorTurn) > .01f) rotate(errorTurn, Offset.Zero)
            translate(-200f, -200f)
        }) {
            val needsYou = fadeBuffer[NeedsYou.ordinal]
            // The ring itself never moves or breathes; only the centre ball beats.
            drawCircle(ring, 133f, NodHub, alpha, style = Band)

            val thinking = fadeBuffer[Thinking.ordinal]
            if (thinking > .005f) {
                val breath = (1f + wave) / 2f
                drawCircle(pink, 24f + 14f * breath, NodHub, (.28f + .27f * breath) * thinking * alpha)
            }
            val working = fadeBuffer[Working.ordinal]
            if (working > .005f) {
                val head = angle.floatValue * 360f / NodTau
                drawArc(pink, head - 60f, 60f, false, NodHub - Offset(dotRadius, dotRadius),
                    Size(2f * dotRadius, 2f * dotRadius), alpha = .55f * working * alpha, style = Comet)
            }

            val listening = fadeBuffer[Listening.ordinal]
            if (listening > .005f) {
                val level = if (motion) meter?.level() ?: 0f else 0f
                val core = 15f + 6f * pulse + 26f * level
                drawCircle(pink, core * listening, NodHub, listening * alpha)
                for (i in 0..1) {
                    val p = (t / 1.35f + i * .5f) % 1f
                    val start = core + 9f
                    drawCircle(pink, (start + p * (100f - start)) * listening, NodHub,
                        (1f - p) * listening * alpha, style = Orbit)
                }
            }

            val speaking = fadeBuffer[Speaking.ordinal]
            if (speaking > .005f) {
                for (i in -2..2) {
                    val x = NodHub.x + 30f * i
                    val h = (16f + (1 + sin(t * 10f + i * 1.6f)) * (28f - 7f * abs(i))) * speaking
                    drawLine(pink, Offset(x, NodHub.y - h), Offset(x, NodHub.y + h), 17f * speaking, StrokeCap.Round,
                        alpha = speaking * alpha)
                }
            }

            val done = fadeBuffer[Done.ordinal]
            if (done > .005f) {
                val leg1 = (done / .38f).coerceIn(0f, 1f)
                val leg2 = ((done - .38f) / .62f).coerceIn(0f, 1f)
                drawLine(ring, DoneStart, Offset(
                    DoneStart.x + (DoneMid.x - DoneStart.x) * leg1,
                    DoneStart.y + (DoneMid.y - DoneStart.y) * leg1,
                ), 19f, StrokeCap.Round, alpha = done * alpha)
                if (leg2 > 0f) {
                    drawLine(ring, DoneMid, Offset(
                        DoneMid.x + (DoneEnd.x - DoneMid.x) * leg2,
                        DoneMid.y + (DoneEnd.y - DoneMid.y) * leg2,
                    ), 19f, StrokeCap.Round, alpha = done * alpha)
                }
            }

            val err = fadeBuffer[NodState.Error.ordinal]
            if (err > .005f) {
                val errScale = .7f + .3f * err
                withTransform({ scale(errScale, errScale, NodHub) }) {
                    drawLine(scheme.error, Offset(185f, 144f), Offset(185f, 211f), 23f, StrokeCap.Round, alpha = err * alpha)
                    drawCircle(scheme.error, 13f, Offset(185f, 252f), alpha = err * alpha)
                }
            }

            if (needsYou > .005f) {
                // Rings leave the beating centre ball and fade before they touch the white ring.
                for (i in 0..1) {
                    val phase = (t / 1.6f + i * .5f) % 1f
                    drawCircle(lerp(pink, scheme.error, needsYou), 58f + 40f * phase, NodHub,
                        .5f * (1f - phase) * needsYou * alpha, style = Orbit)
                }
            }

            drawCircle(lerp(pink, scheme.error, needsYou), radius, dot, alpha)
        }
    }
}
