package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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

@Composable
internal fun ReplySwipe(enabled: Boolean, reply: () -> Unit, content: @Composable () -> Unit) {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestReply by rememberUpdatedState(reply)
    var distance by remember(enabled) { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    fun reset() {
        settling = scope.launch {
            animate(distance, 0f, animationSpec = spring(.82f, 410f)) { value, _ -> distance = value.coerceAtLeast(0f) }
        }
    }
    val swipe = if (!enabled) Modifier else Modifier.semantics {
        customActions = listOf(CustomAccessibilityAction("Reply") { latestReply(); true })
    }.pointerInput(threshold) {
        detectHorizontalDragGestures(
            onDragStart = { settling?.cancel() },
            onHorizontalDrag = { _, delta ->
                val before = distance
                distance = replyDrag(before, delta, threshold)
                if (before < threshold && distance >= threshold) {
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            },
            onDragEnd = {
                if (distance >= threshold) latestReply()
                reset()
            },
            onDragCancel = { reset() },
        )
    }
    Box(Modifier.fillMaxWidth().then(swipe)) {
        if (distance > 0f) {
            Surface(Modifier.align(Alignment.CenterEnd).size(40.dp).graphicsLayer {
                val progress = (distance / threshold).coerceAtMost(1f)
                alpha = progress
                scaleX = progress
                scaleY = progress
            }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { Text("↩", style = MaterialTheme.typography.titleLarge) }
            }
        }
        Box(Modifier.graphicsLayer { translationX = -distance }) { content() }
    }
}
