@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Where a row rests when the finger lifts: open past half of [width] or on a flick, otherwise closed. */
internal fun revealTarget(offset: Float, velocity: Float, width: Float, flick: Float) = when {
    velocity < -flick -> -width
    velocity > flick -> 0f
    offset < -width / 2 -> -width
    else -> 0f
}

/**
 * A row that follows the finger to the left and rests with [label] showing. The swipe only reveals: [act] still takes
 * a tap, because what it does can't be undone.
 */
@Composable
internal fun SwipeReveal(label: String, enabled: Boolean, act: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (!enabled) return Box(modifier) { content() }
    val density = LocalDensity.current
    val width = with(density) { 96.dp.toPx() }
    val flick = with(density) { 400.dp.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraLarge
    val shut by remember { derivedStateOf { offset.value == 0f } }
    fun settle(target: Float, velocity: Float = 0f) = scope.launch { offset.animateTo(target, spring, velocity) }
    val drag = rememberDraggableState { delta ->
        val before = offset.value
        // Past the button it resists, so the row never looks like it is leaving.
        val next = (before + if (before < -width && delta < 0) delta * .3f else delta).coerceAtMost(0f)
        if ((before > -width / 2) != (next > -width / 2)) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { offset.snapTo(next) }
    }
    Box(modifier.height(IntrinsicSize.Min).semantics { customActions = listOf(CustomAccessibilityAction(label) { act(); true }) }) {
        if (!shut) Box(Modifier.fillMaxSize().clip(shape).background(colors.errorContainer).clearAndSetSemantics { }, contentAlignment = Alignment.CenterEnd) {
            Column(Modifier.fillMaxHeight().width(96.dp).clickable { settle(0f); act() }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Delete, null, tint = colors.onErrorContainer)
                Text(label, color = colors.onErrorContainer, style = MaterialTheme.typography.labelLarge)
            }
        }
        Box(Modifier.graphicsLayer { translationX = offset.value }
            .draggable(drag, Orientation.Horizontal, startDragImmediately = !shut, onDragStopped = { velocity -> settle(revealTarget(offset.value, velocity, width, flick), velocity) })) { content() }
    }
}
