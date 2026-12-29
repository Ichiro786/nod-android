package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodAvatar(state: NodState, modifier: Modifier = Modifier, animated: Boolean = true) {
    val label = if (state == NeedsYou) "needs you" else state.name.lowercase()
    val dark = io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme.current
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val colors = remember(scheme, dark) { scheme.nodAvatarColors(dark) }
    val ink = colors.ink
    val drift = scheme.onSurfaceVariant
    val motion = animated && rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val transition = if (motion) updateTransition(state, label = "Nod") else null
    @Composable
    fun weight(pose: NodState) = transition?.animateFloat(
        transitionSpec = { spring(dampingRatio = .85f, stiffness = 260f) }, label = pose.name,
    ) { if (it == pose) 1f else 0f } ?: remember(state, pose) { mutableFloatStateOf(if (state == pose) 1f else 0f) }

    val asleep by weight(Asleep)
    val waiting by weight(NeedsYou)
    val thinking by weight(Thinking)
    val working by weight(Working)
    val done by weight(Done)
    val idle by weight(Idle)
    val pop = if (motion) remember { Animatable(1f) } else null
    if (pop != null) LaunchedEffect(state) {
        pop.snapTo(1f)
        if (state == Done) pop.animateTo(1f, keyframes {
            durationMillis = 480
            1.14f at 140
            .96f at 310
        })
    }
    // Idle and Done hold still between beats, so only the poses that keep moving run the frame clock.
    val clock = if (motion && state.needsClock()) rememberInfiniteTransition(label = "Avatar").animateFloat(
        initialValue = 0f,
        targetValue = 36f,
        animationSpec = infiniteRepeatable(tween(36000, easing = LinearEasing)),
        label = "Seconds",
    ) else null
    val breath = if (motion) remember { Animatable(0f) } else null
    val lids = if (motion) remember { Animatable(0f) } else null
    if (breath != null && lids != null) LaunchedEffect(state) {
        breath.snapTo(0f); lids.snapTo(0f)
        if (state == Idle) while (true) {
            delay(2_600)
            breath.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
            breath.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
            lids.animateTo(1f, tween(90))
            lids.animateTo(0f, tween(130))
        }
    }
    val cookie = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie9Sided).toPath(0f, Path()) }
    val morphs = remember {
        with(MaterialShapes) {
            listOf(Cookie9Sided, Flower, SoftBurst, Sunny, Cookie9Sided).zipWithNext { a, b -> Morph(a, b) }
        }
    }
    val outline = remember { Path() }
    Canvas(modifier.size(50.dp).semantics {
        contentDescription = "Nod, $label"
        if (state == NeedsYou) liveRegion = LiveRegionMode.Polite
    }) {
        val t = clock?.value ?: 0f
        val phase = t * (2 * PI / 3.6).toFloat()
        val wave = sin(phase)
        val pulse = (1f - cos(phase * 2)) / 2
        val bounce = pulse * pulse * pulse * waiting
        val unit = size.minDimension / 100 * (pop?.value ?: 1f) * (1 + idle * .045f * (breath?.value ?: 0f))
        withTransform({
            translate(center.x, center.y - 5 * bounce * unit)
            scale(unit, unit, Offset.Zero)
        }) {
            val body = if (working > .001f && motion) {
                val segment = (t / .9f) % 4
                val index = segment.toInt()
                val fraction = segment - index
                morphs[index].toPath(fraction, outline)
            } else cookie
            val bounds = body.getBounds()
            val fit = 94f / maxOf(bounds.width, bounds.height)
            withTransform({
                rotate(40 * t * thinking + 6 * wave * working, Offset.Zero)
                scale(fit, fit, Offset.Zero)
                translate(-bounds.center.x, -bounds.center.y)
            }) {
                drawPath(body, lerp(colors.body, colors.asleep, asleep))
            }

            val blink = (lids?.value ?: 0f) * idle
            val height = (7 + 3 * waiting - 2 * working - 7 * (asleep + done + blink)).coerceAtLeast(0f)
            val stroke = Stroke(4f, cap = StrokeCap.Round)
            fun arc(x: Float, y: Float, half: Float, bend: Float) = Path().apply {
                moveTo(x - half, y)
                quadraticTo(x, y + bend, x + half, y)
            }
            for (side in listOf(-1f, 1f)) {
                val x = side * 14 + 4 * thinking * wave
                val y = -7 - 5 * thinking
                val width = 4.5f + 2 * waiting
                if (height > 1) drawOval(ink, Offset(x - width, y - height), Size(2 * width, 2 * height))
                else drawPath(arc(x, y, 6f, 8 * (asleep - done)), ink, style = stroke)
                if (waiting > .1f) drawCircle(colors.ring, 2.6f * waiting, Offset(x + 2, y - 4))
            }
            val mouth = arc(5 * thinking, 9f, 14 - 9 * thinking - 9 * waiting, 18 * idle + 26 * done)
            drawPath(mouth, ink, style = stroke)
            if (done > .1f) drawPath(mouth, ink, alpha = done.coerceIn(0f, 1f))
            if (waiting > .1f) {
                drawCircle(ink, 7 * waiting, Offset(0f, 12f))
                val dot = Offset(35f, -35f)
                drawCircle(colors.ring, (13 + 2 * pulse) * waiting, dot)
                drawCircle(colors.alert, (10 + 2 * pulse) * waiting, dot)
            }
            if (asleep > .1f) {
                val z = Offset(26f + 3 * wave, -42f - 5 * wave)
                drawPath(Path().apply {
                    moveTo(z.x, z.y)
                    relativeLineTo(12f, 0f)
                    relativeLineTo(-12f, 13f)
                    relativeLineTo(12f, 0f)
                }, drift, alpha = asleep.coerceIn(0f, 1f), style = stroke)
            }
            if (done > .1f) {
                fun sparkle(at: Offset, radius: Float) {
                    rotate(12f, at) {
                        val r = radius * done
                        drawLine(colors.spark, at - Offset(r, 0f), at + Offset(r, 0f), 4f, StrokeCap.Round)
                        drawLine(colors.spark, at - Offset(0f, r), at + Offset(0f, r), 4f, StrokeCap.Round)
                    }
                }
                sparkle(Offset(-35f, -31f), 10f)
                sparkle(Offset(38f, -23f), 7f)
            }
        }
    }
}
