package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal val NodLogoInk = Color(0xFF191919)
internal val NodHub = Offset(185f, 201f)
internal val NodSatellite = Offset(316f, 74f)
internal const val NodTau = (PI * 2).toFloat()

private val SatelliteRadius = hypot(NodSatellite.x - NodHub.x, NodSatellite.y - NodHub.y)
private val SatelliteAngle = atan2(NodSatellite.y - NodHub.y, NodSatellite.x - NodHub.x)

internal val NodState.description get() = if (this == NeedsYou) "needs you" else name.lowercase()

/** A resting mark, a success pop and an error shake don't need a perpetual frame clock. */
internal fun NodState.needsClock() = this != Idle && this != Done && this != NodState.Error

/** Theme-adaptive ring color: white on dark/AMOLED surfaces, black ink on light surfaces, with no backing disc. */
internal fun nodRingColor(dark: Boolean, lightInk: Color = NodLogoInk): Color =
    if (dark) Color.White else lightInk

/** Resting stance scale for each of the 9 poses. */
internal fun NodState.poseScale(): Float = when (this) {
    Asleep, Thinking -> .88f
    Working, Listening -> .93f
    else -> 1f
}

/** Resting mark opacity for each of the 9 poses. */
internal fun NodState.poseAlpha(): Float = if (this == Asleep) .62f else 1f

/** Wraps [target - from] into [-PI, PI] so dot orbits always take the shortest arc. */
internal fun shortestAngleDelta(from: Float, target: Float): Float {
    var d = (target - from) % NodTau
    if (d > PI.toFloat()) d -= NodTau
    if (d < -PI.toFloat()) d += NodTau
    return d
}

internal fun NodState.dotRadius(wave: Float): Float = when (this) {
    Thinking -> 136f
    Asleep -> hypot((287f + 6f * wave) - NodHub.x, 322f - NodHub.y)
    else -> SatelliteRadius
}

internal fun NodState.dotAngle(t: Float, wave: Float, motion: Boolean): Float = when (this) {
    Thinking -> if (motion) t * NodTau / 3.2f + .28f * wave - .77f else -1.57f
    Asleep -> atan2(322f - NodHub.y, (287f + 6f * wave) - NodHub.x)
    else -> SatelliteAngle
}

/** Smoothly blends dot orbit radius around [NodHub] using [weights] (normalized when total deviates from 1). */
internal fun blendDotRadius(weights: FloatArray, target: NodState, wave: Float): Float {
    val entries = NodState.entries
    var totalWeight = 0f
    var radius = 0f
    for (i in entries.indices) {
        val w = weights[i]
        if (w == 0f) continue
        totalWeight += w
        radius += w * entries[i].dotRadius(wave)
    }
    return if (totalWeight <= 0.0001f) target.dotRadius(wave) else radius / totalWeight
}

internal fun dotOffset(radius: Float, angle: Float): Offset =
    NodHub + Offset(radius * cos(angle), radius * sin(angle))

/**
 * Tracks a continuous polar angle across pose transitions so orbiting [Thinking] morphs never
 * re-wrap across the ±π branch cut and teleport mid-transition.
 *
 * When the target state changes, the shortest-arc delta from the target's angle back to the
 * previous rendered angle is captured once. Advancing [progress] from 0f to 1f smoothly eases
 * that fixed offset to zero while the target pose's own continuous angle (including Thinking's
 * live orbit) runs uninterrupted.
 */
internal class DotAngleTracker {
    var initialized = false
        private set
    private var trackedState: NodState? = null
    private var startDelta = 0f
    private var lastAngle = 0f

    fun resolve(state: NodState, t: Float, wave: Float, motion: Boolean, progress: Float): Float {
        val targetAngle = state.dotAngle(t, wave, motion)
        if (!initialized) {
            initialized = true
            trackedState = state
            startDelta = 0f
            lastAngle = targetAngle
            return targetAngle
        }
        if (state != trackedState) {
            trackedState = state
            startDelta = shortestAngleDelta(targetAngle, lastAngle)
        }
        val resolved = targetAngle + startDelta * (1f - progress)
        lastAngle = resolved
        return resolved
    }
}

/** Smoothly blended dot position around [NodHub] using weighted polar radius and shortest-arc angle from [target]. */
internal fun blendDotPosition(
    weights: FloatArray,
    target: NodState,
    t: Float,
    wave: Float,
    motion: Boolean,
): Offset {
    val entries = NodState.entries
    val anchorAngle = target.dotAngle(t, wave, motion)
    var totalWeight = 0f
    var angleDelta = 0f
    for (i in entries.indices) {
        val w = weights[i]
        if (w == 0f) continue
        totalWeight += w
        angleDelta += w * shortestAngleDelta(anchorAngle, entries[i].dotAngle(t, wave, motion))
    }
    val finalRadius = blendDotRadius(weights, target, wave)
    val finalAngle = if (totalWeight <= 0.0001f) anchorAngle else anchorAngle + angleDelta / totalWeight
    return dotOffset(finalRadius, finalAngle)
}

/** Smoothly blends a per-pose scalar using [weights] (normalized when total deviates from 1). */
internal fun blendPoseScalar(weights: FloatArray, valueOf: (NodState) -> Float): Float {
    val entries = NodState.entries
    var total = 0f
    var sum = 0f
    for (i in entries.indices) {
        val w = weights[i]
        if (w == 0f) continue
        total += w
        sum += w * valueOf(entries[i])
    }
    return if (total > 0.0001f) sum / total else 0f
}

/** Smoothly interpolates dot radius for the active blend of poses. */
internal fun blendDotSize(weights: FloatArray, pulse: Float, wave: Float, beat: Float): Float =
    blendPoseScalar(weights) { state ->
        when (state) {
            NeedsYou -> 58f + pulse * 9f
            Listening -> 55f + 7f * wave
            Idle -> 55f + 4f * beat
            else -> 55f
        }
    }

/** Smoothly interpolates vertical bob/bounce offset for the active blend of poses. */
internal fun blendRise(weights: FloatArray, t: Float, pulse: Float): Float =
    blendPoseScalar(weights) { state ->
        when (state) {
            NeedsYou -> 16f * pulse * pulse * pulse
            Asleep -> 9f * sin(t * NodTau / 5f)
            else -> 0f
        }
    }

/** Local audio takes precedence over the run while it owns the microphone or speaker. */
@Stable
internal class VoicePose {
    var recording by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    fun over(run: NodState) = when {
        recording -> Listening
        speaking -> Speaking
        else -> run
    }
}

internal val LocalVoicePose = staticCompositionLocalOf<VoicePose> { error("No voice owner") }
