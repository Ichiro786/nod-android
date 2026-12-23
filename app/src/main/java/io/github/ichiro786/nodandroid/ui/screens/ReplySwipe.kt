package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReplySwipe(enabled: Boolean, reply: () -> Unit, content: @Composable () -> Unit) {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestReply by rememberUpdatedState(reply)
    var distance by remember(enabled) { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    fun reset() {
        settling?.cancel()
        settling = scope.launch {
            animate(distance, 0f, animationSpec = spring) { value, _ -> distance = value.coerceAtLeast(0f) }
        }
    }
    val swipe = if (!enabled) Modifier else Modifier.semantics {
        customActions = listOf(CustomAccessibilityAction("Reply") { latestReply(); true })
    }.pointerInput(threshold) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var signalled = false
            fun move(delta: Float) {
                distance = replyDrag(distance, delta, threshold)
                if (!signalled && distance >= threshold) {
                    signalled = true
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            }
            // Leave rightward and vertical motion to the drawer and timeline.
            val start = awaitTouchSlopOrCancellation(down.id) { change, over ->
                if (startsReply(over.x, over.y)) {
                    settling?.cancel()
                    change.consume()
                    move(over.x)
                }
            } ?: return@awaitEachGesture
            val released = horizontalDrag(start.id) { change ->
                move(change.positionChange().x)
                change.consume()
            }
            if (released && distance >= threshold) latestReply()
            reset()
        }
    }
    Box(Modifier.fillMaxWidth().then(swipe)) {
        if (distance > 0f) {
            Surface(Modifier.align(AbsoluteAlignment.CenterRight).size(40.dp).clearAndSetSemantics { }.graphicsLayer {
                val progress = (distance / threshold).coerceAtMost(1f)
                alpha = progress
                scaleX = progress
                scaleY = progress
                rotationZ = -32f * (1f - progress)
            }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { Text("↩", style = MaterialTheme.typography.titleLarge) }
            }
        }
        Box(Modifier.graphicsLayer { translationX = -distance }) { content() }
    }
}
