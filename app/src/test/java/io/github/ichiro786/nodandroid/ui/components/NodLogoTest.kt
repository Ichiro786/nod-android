package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.data.NodState
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

class NodLogoTest {
    @Test fun everyPoseHasADistinctAccessibleName() {
        assertEquals(9, NodState.entries.map { it.description }.toSet().size)
        assertEquals("needs you", NodState.NeedsYou.description)
    }

    @Test fun voiceOnlyOverridesWhileInUse() {
        val voice = VoicePose()
        voice.speaking = true
        assertEquals(NodState.Speaking, voice.over(NodState.Working))
        voice.recording = VoiceMeter(motion = false)
        assertEquals(NodState.Listening, voice.over(NodState.Working))
        voice.speaking = false
        voice.recording = null
        assertEquals(NodState.Error, voice.over(NodState.Error))
    }

    @Test fun ringColorAdaptsToThemeWithoutWhiteBacking() {
        assertEquals(Color.White, nodRingColor(dark = true))
        assertEquals(NodLogoInk, nodRingColor(dark = false))
    }

    @Test fun shortestAngleDeltaWrapsAcrossPiBoundary() {
        val nearPosPi = (PI - 0.1).toFloat()
        val nearNegPi = (-PI + 0.1).toFloat()
        assertEquals(0.2f, shortestAngleDelta(nearPosPi, nearNegPi), 0.001f)
        assertEquals(-0.2f, shortestAngleDelta(nearNegPi, nearPosPi), 0.001f)
        assertEquals(0f, shortestAngleDelta(1.2f, 1.2f), 0.0001f)
    }

    @Test fun dotMorphTakesOuterArcBetweenSatelliteAndAsleep() {
        val weights = FloatArray(NodState.entries.size)
        weights[NodState.Idle.ordinal] = 0.5f
        weights[NodState.Asleep.ordinal] = 0.5f

        val mid = blendDotPosition(weights, NodState.Asleep, wave = 0f)
        val distFromHub = hypot(mid.x - NodHub.x, mid.y - NodHub.y)
        // Must orbit outside the ring (radius 133), not cut straight through the middle.
        assertTrue("Expected dot to stay outside ring center, got radius $distFromHub", distFromHub > 160f)
        assertTrue("Expected dot on right side of ring during transition, got x=${mid.x}", mid.x > NodHub.x + 150f)
    }

    @Test fun morphInterpolatesScaleAlphaRadiusAndRiseSmoothly() {
        val pureIdle = FloatArray(NodState.entries.size).apply { this[NodState.Idle.ordinal] = 1f }
        val pureAsleep = FloatArray(NodState.entries.size).apply { this[NodState.Asleep.ordinal] = 1f }
        val mid = FloatArray(NodState.entries.size).apply {
            this[NodState.Idle.ordinal] = 0.5f
            this[NodState.Asleep.ordinal] = 0.5f
        }

        assertEquals(1f, blendPoseScalar(pureIdle) { it.poseScale() }, 0.001f)
        assertEquals(0.88f, blendPoseScalar(pureAsleep) { it.poseScale() }, 0.001f)
        assertEquals(0.94f, blendPoseScalar(mid) { it.poseScale() }, 0.001f)

        assertEquals(1f, blendPoseScalar(pureIdle) { it.poseAlpha() }, 0.001f)
        assertEquals(0.62f, blendPoseScalar(pureAsleep) { it.poseAlpha() }, 0.001f)
        assertEquals(0.81f, blendPoseScalar(mid) { it.poseAlpha() }, 0.001f)

        val thinkingToIdle = FloatArray(NodState.entries.size).apply {
            this[NodState.Thinking.ordinal] = 0.5f
            this[NodState.Idle.ordinal] = 0.5f
        }
        val midPos = blendDotPosition(thinkingToIdle, NodState.Idle, wave = 0f)
        val midRadius = hypot(midPos.x - NodHub.x, midPos.y - NodHub.y)
        assertTrue("Expected radius between 136 and satellite (~182), got $midRadius", midRadius in 150f..170f)

        val needsMid = FloatArray(NodState.entries.size).apply {
            this[NodState.Idle.ordinal] = 0.5f
            this[NodState.NeedsYou.ordinal] = 0.5f
        }
        assertEquals(58.5f, blendDotSize(needsMid, pulse = 1f, wave = 0f, beat = 0f), 0.001f)
        // Needs-you never bounces: the ring stays put and the ball beats in the centre.
        assertEquals(0f, blendRise(needsMid, t = 0f, pulse = 1f), 0.001f)

        // Zero weights fall back cleanly to target pose without NaN.
        val zero = FloatArray(NodState.entries.size)
        val fallback = blendDotPosition(zero, NodState.Idle, wave = 0f)
        assertEquals(NodSatellite.x, fallback.x, 0.01f)
        assertEquals(NodSatellite.y, fallback.y, 0.01f)
    }

    @Test fun morphBetweenEveryPairOfPosesProducesFiniteCoordinates() {
        for (from in NodState.entries) {
            for (to in NodState.entries) {
                val weights = FloatArray(NodState.entries.size).apply {
                    this[from.ordinal] = 0.4f
                    this[to.ordinal] = 0.6f
                }
                val pos = blendDotPosition(weights, to, wave = 0.3f)
                assertTrue("x not finite for $from -> $to", pos.x.isFinite())
                assertTrue("y not finite for $from -> $to", pos.y.isFinite())
                assertTrue("size not finite for $from -> $to", blendDotSize(weights, 0.5f, 0.3f, 0.2f).isFinite())
                assertTrue("rise not finite for $from -> $to", blendRise(weights, 1.25f, 0.5f).isFinite())
            }
        }
    }

    @Test fun needsYouBallBeatsInTheCentreOfAStaticRing() {
        val pure = FloatArray(NodState.entries.size).apply { this[NodState.NeedsYou.ordinal] = 1f }
        // Centred ring, ball exactly on the hub: no sideways offset in the settled pose.
        assertEquals(1f, blendCentring(pure), 0.001f)
        val ball = blendDotPosition(pure, NodState.NeedsYou, wave = 0f)
        assertEquals(NodHub.x, ball.x, 0.001f)
        assertEquals(NodHub.y, ball.y, 0.001f)
        assertEquals(0f, blendRise(pure, t = 0.16f, pulse = 1f), 0.001f)
        // Heartbeat: two thumps then rest, always within 0..1, and the ball grows on a thump.
        val samples = (0..160).map { heartbeat(it / 100f) }
        assertTrue(samples.all { it in 0f..1f })
        assertTrue(heartbeat(0.16f) > .9f)
        assertTrue(heartbeat(0.48f) > .6f)
        assertTrue(heartbeat(1.2f) < .05f)
        assertTrue(blendDotSize(pure, pulse = heartbeat(0.16f), wave = 0f, beat = 0f) >
            blendDotSize(pure, pulse = heartbeat(1.2f), wave = 0f, beat = 0f) + 10f)
    }

    private val frame = 1f / 60f

    @Test fun thinkingSwingsAroundTheTopEvenAfterWorking() {
        val motor = OrbitMotor().apply { rest(NodState.Working) }
        repeat(180) { motor.step(NodState.Working, frame) }
        val top = NodState.Thinking.dotAngle(0f)
        val swings = (1..480).map { tick ->
            motor.step(NodState.Thinking, frame, sin(tick * frame * NodTau / 2.4f))
            shortestAngleDelta(top, motor.angle)
        }.takeLast(240)
        assertTrue(swings.all { it in -0.45f..0.45f })
        assertTrue(swings.min() < -.2f && swings.max() > .2f)
        motor.rest(NodState.Thinking)
        assertEquals(top, motor.angle, .001f)
        assertEquals(0f, motor.speed, .001f)
    }

    @Test fun interruptedThinkingCoastStillSettlesAtIdle() {
        for (phase in 0..40) {
            val motor = OrbitMotor().apply { rest(NodState.Working) }
            repeat(120 + phase * 3) { motor.step(NodState.Working, frame) }
            repeat(12) { motor.step(NodState.Thinking, frame) }
            repeat(600) { motor.step(NodState.Idle, frame) }
            assertTrue("stalled at phase $phase", motor.settled(NodState.Idle))
        }
    }

    @Test fun theDotNeverTeleportsHoweverPosesChange() {
        // The fastest the dot may go in one frame, a little over the working orbit.
        val most = NodState.Working.orbitSpeed() * frame * 1.6f
        for (hold in listOf(1, 4, 9, 23, 61, 140)) {
            val motor = OrbitMotor().apply { rest(NodState.Idle) }
            var before = motor.angle
            for (pose in listOf(NodState.Thinking, NodState.Working, NodState.Idle, NodState.Working, NodState.Asleep, NodState.Thinking, NodState.Done, NodState.Idle)) {
                repeat(hold) {
                    motor.step(pose, frame)
                    val moved = kotlin.math.abs(motor.angle - before)
                    assertTrue("$pose held $hold frames moved $moved", moved <= most)
                    before = motor.angle
                }
            }
        }
    }

    @Test fun startingWorkWindsUpInsteadOfJumpingToSpeed() {
        val motor = OrbitMotor().apply { rest(NodState.Idle) }
        motor.step(NodState.Working, frame)
        assertTrue(motor.speed < NodState.Working.orbitSpeed() * .1f)
        var last = motor.speed
        repeat(180) { motor.step(NodState.Working, frame); assertTrue(motor.speed >= last); last = motor.speed }
        assertEquals(NodState.Working.orbitSpeed(), motor.speed, .05f)
    }

    @Test fun finishingCoastsHomeWithoutSpeedingUpOrTurningBack() {
        for (phase in 0..40) {
            val motor = OrbitMotor().apply { rest(NodState.Idle) }
            repeat(120 + phase * 3) { motor.step(NodState.Working, frame) }
            var speed = motor.speed
            var angle = motor.angle
            var frames = 0
            while (!motor.settled(NodState.Idle)) {
                motor.step(NodState.Idle, frame)
                assertTrue("sped up on the way home from phase $phase", motor.speed <= speed + .001f)
                assertTrue("turned back from phase $phase", motor.angle >= angle - .001f)
                speed = motor.speed
                angle = motor.angle
                assertTrue("never settled from phase $phase", ++frames < 60 * 6)
            }
            assertEquals(0f, shortestAngleDelta(motor.angle, NodState.Idle.dotAngle(0f)), .01f)
        }
    }
}
