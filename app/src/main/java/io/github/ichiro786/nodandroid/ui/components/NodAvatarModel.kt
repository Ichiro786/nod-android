package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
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
    // Needs-you: the ball sits in the middle of the ring and beats there. No sideways offset.
    NeedsYou -> 0f
    Thinking -> 136f
    Working -> 158f
    Asleep -> hypot((287f + 6f * wave) - NodHub.x, 322f - NodHub.y)
    else -> SatelliteRadius
}

/** Where the dot sits when nothing moves. Circling poses have a place too, so a still picture tells them apart. */
internal fun NodState.dotAngle(wave: Float): Float = when (this) {
    Thinking -> -NodTau / 4f + .42f * wave
    Working -> 2.36f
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

/** How fast the dot circles the ring in each pose, in radians a second. Zero is a pose with a resting place. */
internal fun NodState.orbitSpeed(): Float = when (this) {
    Working -> NodTau / 1.9f
    else -> 0f
}

/**
 * Carries the dot around the ring. Speed eases towards what the pose asks for, so starting work winds the dot up and
 * finishing lets it coast on to its resting place. The angle is never set, only moved: no pose change can teleport it.
 */
internal class OrbitMotor {
    var angle = 0f
        private set
    var speed = 0f
        private set
    private var goal: Float? = null
    private var coasting = false
    private var placed = false

    /** Puts the dot at [state]'s own place with no motion: the first frame, and every frame without animation. */
    fun rest(state: NodState, wave: Float = 0f) {
        angle = state.dotAngle(wave)
        speed = 0f
        coasting = false
        goal = angle
        placed = true
    }

    /** Whether the dot has nowhere left to go in [state]. */
    fun settled(state: NodState) = placed && state.orbitSpeed() == 0f && speed == 0f && goal != null &&
        abs(shortestAngleDelta(angle, state.dotAngle(0f))) < .01f

    fun step(state: NodState, seconds: Float, wave: Float = 0f) {
        if (!placed) { rest(state, wave); return }
        var left = seconds.coerceIn(0f, .1f)
        while (left > 0f) {
            val dt = minOf(left, .008f)
            left -= dt
            advance(state, dt, wave)
        }
    }

    private fun advance(state: NodState, dt: Float, wave: Float) {
        val wanted = state.orbitSpeed()
        if (wanted > 0f) {
            goal = null
            coasting = false
            speed += (wanted - speed) * (1f - exp(-dt / SpinUp))
            angle += speed * dt
            return
        }
        val rest = state.dotAngle(wave)
        // A new destination can be behind a coasting dot. Replan rather than braking to
        // zero forever, while still tracking the small continuous shifts of a moving target.
        val old = goal?.takeUnless { coasting && abs(shortestAngleDelta(it, rest)) > .3f }
        // Coasting stops at the next time round that leaves room to slow down; from a standstill the short way is best.
        val target = if (old != null) old + shortestAngleDelta(old, rest) else {
            val room = speed / Pull
            coasting = speed >= .5f
            if (!coasting) angle + shortestAngleDelta(angle, rest)
            else angle + room + ((rest - angle - room) % NodTau + NodTau) % NodTau
        }
        goal = target
        // Hand off to the spring near moving targets. A coast can only slow, never follow a reversal.
        if ((state == Thinking || state == Asleep) && abs(target - angle) < .3f) coasting = false
        // Coasting keeps its pace until the last stretch, then fades out. Moving from rest is critically damped. Neither
        // swings past, and neither ever speeds up to get home.
        if (coasting) speed = minOf(speed, (Pull * (target - angle)).coerceAtLeast(0f))
        else speed += (Pull * Pull * (target - angle) - 2 * Pull * speed) * dt
        angle += speed * dt
        if (abs(target - angle) < .003f && abs(speed) < .03f) { angle = target; speed = 0f }
    }

    private companion object {
        const val SpinUp = .38f
        const val Pull = 4.6f
    }
}

/** The moving parts of one mark. Handing it to a second avatar lets the mark travel between screens without a skip. */
@Stable
internal class NodAvatarClock {
    val motor = OrbitMotor()
    val seconds = mutableFloatStateOf(0f)
    val angle = mutableFloatStateOf(0f)
    private var placed = false

    fun place(state: NodState) {
        if (placed) return
        placed = true
        motor.rest(state)
        angle.floatValue = motor.angle
    }
}

/** Smoothly blended dot position around [NodHub] using weighted polar radius and shortest-arc angle from [target]. */
internal fun blendDotPosition(
    weights: FloatArray,
    target: NodState,
    wave: Float,
): Offset {
    val entries = NodState.entries
    val anchorAngle = target.dotAngle(wave)
    var totalWeight = 0f
    var angleDelta = 0f
    for (i in entries.indices) {
        val w = weights[i]
        if (w == 0f) continue
        totalWeight += w
        angleDelta += w * shortestAngleDelta(anchorAngle, entries[i].dotAngle(wave))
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
            NeedsYou -> 44f + pulse * 18f
            Listening -> 55f + 7f * wave
            Working -> 47f
            Idle -> 55f + 4f * beat
            else -> 55f
        }
    }

/** The mark rests off-centre to make room for its dot. While the dot circles, the ring moves to the middle. */
internal fun blendCentring(weights: FloatArray): Float =
    blendPoseScalar(weights) { if (it == Thinking || it == Working || it == NeedsYou) 1f else 0f }

/** Smoothly interpolates vertical bob/bounce offset for the active blend of poses. */
internal fun blendRise(weights: FloatArray, t: Float, pulse: Float): Float =
    blendPoseScalar(weights) { state ->
        when (state) {
            Asleep -> 9f * sin(t * NodTau / 5f)
            else -> 0f
        }
    }

/** Local audio takes precedence over the run while it owns the microphone or speaker. */
@Stable
internal class VoicePose {
    var recording by mutableStateOf<VoiceMeter?>(null)
    // The meter stops at Send, but the composer still owns the upload and transcription.
    var mediaBusy by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    fun over(run: NodState) = when {
        recording != null -> Listening
        speaking -> Speaking
        else -> run
    }
}

internal val LocalVoicePose = staticCompositionLocalOf<VoicePose> { error("No voice owner") }

/**
 * A heartbeat: two quick thumps, then rest, on a 1.6s cycle. Returns 0..1, peaking on each thump.
 * Drives the needs-you centre ball so it beats in place instead of bouncing around.
 */
internal fun heartbeat(t: Float): Float {
    val phase = (t % 1.6f) / 1.6f
    fun thump(at: Float, width: Float): Float {
        val d = (phase - at) / width
        return exp(-d * d)
    }
    return maxOf(thump(.10f, .055f), .72f * thump(.30f, .065f)).coerceIn(0f, 1f)
}
