package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** A short, deliberate lift. A tap still grows the agent sheet. Horizontal gestures belong to the drawer. */
internal fun startsBotLift(dx: Float, dy: Float) = -dy > abs(dx) * 1.2f
private const val CommitLift = .28f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BotSwitch(
    next: DrawerChat?, motion: Boolean, select: (String?) -> Unit,
    avatar: @Composable (Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val latest by rememberUpdatedState(select)
    var settling by remember { mutableStateOf<Job?>(null) }
    var preview by remember { mutableStateOf<DrawerChat?>(null) }
    var lift by remember { mutableFloatStateOf(0f) }
    var reveal by remember { mutableFloatStateOf(0f) }
    fun reset() {
        lift = 0f
        reveal = 0f
        preview = null
    }
    // While switching is locked a lift does nothing. Consume it so the avatar doesn't read it as a tap.
    val swipe = if (next == null) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                val moved = change.position - down.position
                if (startsBotLift(moved.x, moved.y)) change.consume()
            } ?: return@awaitEachGesture
            verticalDrag(start.id) { it.consume() }
        }
    } else Modifier.semantics {
        customActions = listOf(CustomAccessibilityAction("Switch to ${next.name}") { latest(next.id); true })
    }.pointerInput(next.id, motion) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val height = size.height.toFloat().coerceAtLeast(1f)
            var claimed = false
            var signalled = false
            fun moveTo(fraction: Float) {
                lift = fraction.coerceIn(0f, 1f)
                if (!signalled && lift >= CommitLift) {
                    signalled = true
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            }
            try {
                val start = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                    // Total travel, because the distance past slop is zero when a frame lands exactly on it.
                    val moved = change.position - down.position
                    if (startsBotLift(moved.x, moved.y)) {
                        change.consume()
                        settling?.cancel()
                        reset()
                        claimed = true
                        preview = next
                        moveTo((down.position.y - change.position.y) / height)
                    }
                } ?: return@awaitEachGesture
                val released = verticalDrag(start.id) { change ->
                    moveTo(lift - change.positionChange().y / height)
                    change.consume()
                }
                val commit = released && lift >= CommitLift
                claimed = false
                if (commit) latest(next.id)
                if (!motion) reset() else settling = scope.launch {
                    animate(lift, if (commit) 1f else 0f, animationSpec = spring) { v, _ -> lift = v.coerceIn(0f, 1f) }
                    // Land the bot's own mark, then hand back to the one continuously running pose clock.
                    if (commit) animate(0f, 1f, animationSpec = spring) { v, _ -> reveal = v.coerceIn(0f, 1f) }
                    reset()
                }
            } finally {
                if (claimed) reset()
            }
        }
    }
    Box(Modifier.fillMaxSize().then(swipe), contentAlignment = Alignment.Center) {
        avatar(Modifier.graphicsLayer {
            val p = if (motion) lift else 0f
            translationY = if (reveal > 0f) 0f else -size.height * p
            alpha = 1f - p + reveal
            scaleX = 1f - .25f * p * (1f - reveal)
            scaleY = scaleX
        })
        val target = preview
        if (motion && target != null) Box(Modifier.clearAndSetSemantics { }.graphicsLayer {
            translationY = size.height * (1f - lift)
            scaleX = .75f + .25f * lift - .35f * reveal
            scaleY = scaleX
            alpha = (lift * 2f).coerceAtMost(1f) * (1f - reveal)
        }) { BotAvatar(target.id, target.initial, 56.dp) }
    }
}
