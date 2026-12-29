package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.data.NodState
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.hypot

class NodLogoTest {
    @Test fun everyPoseHasADistinctAccessibleName() {
        assertEquals(9, NodState.entries.map { it.description }.toSet().size)
        assertEquals("needs you", NodState.NeedsYou.description)
    }

    @Test fun voiceOnlyOverridesWhileInUse() {
        val voice = VoicePose()
        voice.speaking = true
        assertEquals(NodState.Speaking, voice.over(NodState.Working))
        voice.recording = true
        assertEquals(NodState.Listening, voice.over(NodState.Working))
        voice.speaking = false
        voice.recording = false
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

        val mid = blendDotPosition(weights, NodState.Asleep, t = 0f, wave = 0f, motion = true)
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
        val midPos = blendDotPosition(thinkingToIdle, NodState.Idle, t = 0f, wave = 0f, motion = true)
        val midRadius = hypot(midPos.x - NodHub.x, midPos.y - NodHub.y)
        assertTrue("Expected radius between 136 and satellite (~182), got $midRadius", midRadius in 150f..170f)

        val needsMid = FloatArray(NodState.entries.size).apply {
            this[NodState.Idle.ordinal] = 0.5f
            this[NodState.NeedsYou.ordinal] = 0.5f
        }
        assertEquals(61f, blendDotSize(needsMid, pulse = 1f, wave = 0f, beat = 0f), 0.001f)
        assertEquals(8f, blendRise(needsMid, t = 0f, pulse = 1f), 0.001f)

        // Zero weights fall back cleanly to target pose without NaN.
        val zero = FloatArray(NodState.entries.size)
        val fallback = blendDotPosition(zero, NodState.Idle, t = 0f, wave = 0f, motion = true)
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
                val pos = blendDotPosition(weights, to, t = 1.25f, wave = 0.3f, motion = true)
                assertTrue("x not finite for $from -> $to", pos.x.isFinite())
                assertTrue("y not finite for $from -> $to", pos.y.isFinite())
                assertTrue("size not finite for $from -> $to", blendDotSize(weights, 0.5f, 0.3f, 0.2f).isFinite())
                assertTrue("rise not finite for $from -> $to", blendRise(weights, 1.25f, 0.5f).isFinite())
            }
        }
    }

    @Test fun dotAngleTrackerNeverTeleportsAcrossThinkingOrbitOrAntipode() {
        val dt = 0.016f
        val maxAngleStep = 0.35f // Continuous spring + orbit step is small; a 2pi wrap would flip across the ring.
        val maxPixelStep = 55f   // Teleporting across the 136..182 radius ring moves ~270..364 px.

        // Test entering and exiting Thinking at many phases including right near the +/-PI antipode.
        for (startT in listOf(0f, 0.8f, 1.58f, 1.60f, 1.62f, 2.4f, 4.8f, 7.99f)) {
            val tracker = DotAngleTracker()
            var t = startT
            var prevAngle = tracker.resolve(NodState.Idle, t, kotlin.math.sin(t * NodTau / 2.4f), motion = true, progress = 1f)
            var prevPos = dotOffset(NodState.Idle.dotRadius(0f), prevAngle)
            for (frame in 0..40) {
                val p = frame / 40f
                val wave = kotlin.math.sin(t * NodTau / 2.4f)
                val angle = tracker.resolve(NodState.Thinking, t, wave, motion = true, progress = p)
                val pos = dotOffset(NodState.Thinking.dotRadius(wave), angle)
                val angleStep = kotlin.math.abs(shortestAngleDelta(prevAngle, angle))
                val pixelStep = hypot(pos.x - prevPos.x, pos.y - prevPos.y)
                assertTrue("Angle jump entering Thinking at t=$t frame=$frame: $prevAngle -> $angle (step=$angleStep)", angleStep < maxAngleStep)
                if (frame > 0) {
                    assertTrue("Pixel teleport entering Thinking at t=$t frame=$frame: $pixelStep px", pixelStep < maxPixelStep)
                }
                prevAngle = angle
                prevPos = pos
                t += dt
            }
            // Exit Thinking -> Working while clock keeps running across the full orbit.
            for (frame in 0..40) {
                val p = frame / 40f
                val wave = kotlin.math.sin(t * NodTau / 2.4f)
                val angle = tracker.resolve(NodState.Working, t, wave, motion = true, progress = p)
                val pos = dotOffset(NodState.Working.dotRadius(wave), angle)
                val angleStep = kotlin.math.abs(shortestAngleDelta(prevAngle, angle))
                val pixelStep = hypot(pos.x - prevPos.x, pos.y - prevPos.y)
                assertTrue("Angle jump exiting Thinking->Working at t=$t frame=$frame: $prevAngle -> $angle (step=$angleStep)", angleStep < maxAngleStep)
                if (frame > 0) {
                    assertTrue("Pixel teleport exiting Thinking->Working at t=$t frame=$frame: $pixelStep px", pixelStep < maxPixelStep)
                }
                prevAngle = angle
                prevPos = pos
                t += dt
            }
        }
    }

    @Test fun dotAngleTrackerKeepsContinuousAngleOnRapidInterruptions() {
        val tracker = DotAngleTracker()
        // Start in Thinking at antipodal phase relative to SatelliteAngle (-0.77).
        var t = 1.6f
        var prev = tracker.resolve(NodState.Thinking, t, kotlin.math.sin(t * NodTau / 2.4f), motion = true, progress = 1f)

        // Rapidly interrupt Thinking -> Working -> Asleep -> Thinking mid-flight.
        val sequence = listOf(NodState.Working, NodState.Asleep, NodState.Thinking, NodState.Idle)
        for (target in sequence) {
            for (frame in 0..6) {
                val p = frame / 15f // deliberately interrupted before settling
                val angle = tracker.resolve(target, t, kotlin.math.sin(t * NodTau / 2.4f), motion = true, progress = p)
                val step = kotlin.math.abs(shortestAngleDelta(prev, angle))
                assertTrue("Jump during interruption to $target frame=$frame: $prev -> $angle (step=$step)", step < 0.5f)
                prev = angle
                t += 0.016f
            }
        }
    }
}
