package io.github.ichiro786.nodandroid.ui.theme

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Two broad pools of reflected color. Keep the reading plane quiet, especially on OLED. */
@Composable
internal fun Modifier.nodBackdrop(): Modifier {
    val c = MaterialTheme.colorScheme
    val oled = c.background == Color.Black
    val dark = LocalNodDarkTheme.current
    return drawWithCache {
        val radius = size.maxDimension.coerceAtLeast(1f) * if (oled) .46f else .72f
        val intensity = if (oled) .11f else if (dark) .17f else .135f
        val top = Brush.radialGradient(
            listOf(c.primary.copy(alpha = intensity), c.primary.copy(alpha = 0f)),
            Offset(size.width * .18f, 0f), radius,
        )
        val bottom = Brush.radialGradient(
            listOf(c.tertiary.copy(alpha = intensity), c.tertiary.copy(alpha = 0f)),
            Offset(size.width * .86f, size.height), radius,
        )
        onDrawBehind {
            drawRect(c.background)
            drawRect(top)
            drawRect(bottom)
        }
    }
}

/** Fade only the scrolling layer. The chrome still samples the tinted backdrop beneath it. */
internal fun Modifier.transcriptEdges(top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithCache {
            val edge = 14f * density
            val upper = top.toPx().coerceAtMost(size.height * .45f)
            val lower = (size.height - bottom.toPx()).coerceAtLeast(upper)
            val topFade = Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black), startY = upper - edge, endY = upper + edge,
            )
            val bottomFade = Brush.verticalGradient(
                listOf(Color.Black, Color.Transparent), startY = lower - edge, endY = lower + edge,
            )
            onDrawWithContent {
                drawContent()
                drawRect(topFade, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                drawRect(bottomFade, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            }
        }
