package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComposerActionButton(action: BarAction, enabled: Boolean, setup: () -> Unit, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val end = action == BarAction.EndCall
    val corner by animateDpAsState(action.radius.dp, motion.fastSpatialSpec(), label = "Composer action shape")
    val scale by animateFloatAsState(if (pressed) .92f else 1f, motion.fastSpatialSpec(), label = "Action press")
    val fill by animateColorAsState(when {
        !enabled -> colors.onSurface.copy(alpha = .12f)
        end -> colors.errorContainer
        else -> colors.primary
    }, motion.fastEffectsSpec(), label = "Action surface")
    val ink by animateColorAsState(when {
        !enabled -> colors.onSurface.copy(alpha = .38f)
        end -> colors.onErrorContainer
        else -> colors.onPrimary
    }, motion.fastEffectsSpec(), label = "Action ink")
    Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(
        interactionSource = press, enabled = enabled, role = Role.Button, onClick = onClick,
        onLongClickLabel = "Voice call settings", onLongClick = setup.takeIf { action == BarAction.Live },
    ).semantics {
        contentDescription = action.label
        if (action == BarAction.Confirm) stateDescription = "Send to transcribe and post"
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .background(fill, RoundedCornerShape(corner)), contentAlignment = Alignment.Center) {
            ComposerGlyph(action, ink)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComposerGlyph(action: BarAction, color: Color) {
    val motion = MaterialTheme.motionScheme
    val send by animateFloatAsState(if (action == BarAction.Send || action == BarAction.Confirm) 1f else 0f,
        motion.fastSpatialSpec(), label = "Arrow")
    val stop by animateFloatAsState(if (action == BarAction.Stop) 1f else 0f, motion.fastSpatialSpec(), label = "Stop")
    val end by animateFloatAsState(if (action == BarAction.EndCall) 1f else 0f, motion.fastSpatialSpec(), label = "Hang up")
    val fade by animateFloatAsState(if (action == BarAction.Live || action == BarAction.Stop) 0f else 1f,
        motion.fastEffectsSpec(), label = "Outer bars")
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        val s = send.coerceIn(0f, 1f)
        val t = stop.coerceIn(0f, 1f)
        val e = end.coerceIn(0f, 1f)
        val live = (1f - s - t - e).coerceAtLeast(0f)
        // Each endpoint is a blend of the same five strokes, including during interrupted transitions.
        for (i in -2..2) {
            val outer = kotlin.math.abs(i) == 2
            val alpha = when {
                outer -> 1f - fade * 2.5f
                i == 0 -> 1f - e * 2.5f
                else -> 1f
            }.coerceIn(0f, 1f)
            val h = if (outer) 1.5f else if (i == 0) 7f else 4f
            val x = 12f + i * (4f * live + 1.5f * t)
            val y = live * h + 3f * t
            val a = Offset(x - 6f * i * e, 12f - y - 7f * s - 6f * e)
            val b = Offset(x + 6f * i * (e + s), 12f + y + (if (i == 0) 7f else -1f) * s + 6f * e)
            drawLine(color, a * u, b * u, (2f + 4f * t) * u, StrokeCap.Round, alpha = alpha)
        }
        if (t > 0f) drawRoundRect(color, Offset(6*u, 6*u), Size(12*u, 12*u), CornerRadius(3*u), alpha = t)
    }
}
