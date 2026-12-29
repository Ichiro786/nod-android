package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** How far dot [index] is off the ground at [phase] of the loop, 0 to 1. It leaves and lands without a jolt. */
internal fun dotHop(phase: Float, index: Int): Float {
    val at = ((phase - index * .14f) % 1f + 1f) % 1f
    if (at >= .46f) return 0f
    val rise = sin(at / .46f * PI.toFloat())
    return rise * rise
}

/**
 * Three dots taking turns to hop: the one way Nod says "a moment" everywhere. Frames are read while drawing, so a row
 * showing them never recomposes, and with animation off they stand still in a row that still reads as waiting.
 */
@Composable
internal fun NodDots(color: Color, modifier: Modifier = Modifier, dot: Dp = 7.dp) {
    val moves = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val phase = if (!moves) null else rememberInfiniteTransition(label = "Dots")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1_250, easing = LinearEasing)), label = "Dots")
    Canvas(modifier.size(dot * 5, dot * 2)) { drawDots(color, dot.toPx(), phase?.value) }
}

/** Dots of [diameter] resting on the lower part of the canvas. A null [phase] draws them at rest. */
internal fun DrawScope.drawDots(color: Color, diameter: Float, phase: Float?, alpha: Float = 1f, left: Float = 0f, middle: Float = center.y) {
    for (i in 0..2) {
        val hop = phase?.let { dotHop(it, i) } ?: 0f
        drawCircle(color, diameter / 2, Offset(left + diameter * (.5f + 2 * i), middle + diameter * (.25f - .8f * hop)),
            alpha = (if (phase == null) .8f else .5f + .5f * hop) * alpha)
    }
}
