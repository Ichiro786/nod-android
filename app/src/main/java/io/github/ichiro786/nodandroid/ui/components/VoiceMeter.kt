package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sqrt

/** One peak reader per clip. The strip, morph and avatar all read the same envelope at draw time.
 * Only the last few seconds of normalized levels live here, never the audio itself. */
internal class VoiceMeter(val motion: Boolean) {
    private val levels = FloatArray(64)
    private var lastSample = -1L
    private var time by mutableLongStateOf(0L)

    fun frame(millis: Long, readPeak: () -> Int) {
        if (!motion) return
        if (lastSample < 0 || millis - lastSample >= SampleMs) {
            // The microphone returns 40 ms blocks. Read slightly less often so we never drain a block twice.
            val level = sqrt(readPeak().coerceIn(0, 32767) / 32767f)
            levels.copyInto(levels, destinationOffset = 1, endIndex = levels.lastIndex)
            levels[0] = level
            lastSample = millis
        }
        time = millis
    }

    /** Interpolating adjacent samples carries each syllable down the strip without jumping a bar. */
    fun level(age: Int = 0): Float {
        val mix = (time - lastSample).toFloat() / SampleMs
        return levels[age + 1] * (1f - mix) + levels[age] * mix
    }

    // A soft highlight passes over the baseline even in silence. Only sound changes the bar heights.
    val sweep get() = (time % 2000L) / 2000f * 1.5f - .25f

    companion object {
        private const val SampleMs = 64L
        const val MaxBars = 63
    }
}

@Composable
internal fun VoiceWaveform(meter: VoiceMeter, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val stroke = 3.dp.toPx()
        val count = (size.width / 6.dp.toPx()).toInt().coerceIn(2, VoiceMeter.MaxBars)
        val sweep = meter.sweep
        for (i in 0 until count) {
            val position = i.toFloat() / (count - 1)
            val x = stroke / 2 + position * (size.width - stroke)
            val h = (size.height - stroke) * .5f * meter.level(count - 1 - i)
            val glow = (1f - abs(position - sweep) * 4f).coerceAtLeast(0f)
            val opacity = .3f + .5f * position + .2f * glow
            drawLine(ink, Offset(x, center.y - h), Offset(x, center.y + h), stroke, StrokeCap.Round, alpha = opacity)
        }
    }
}
