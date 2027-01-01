package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.components.startsBotLift
import kotlinx.coroutines.delay

internal fun modelsEnabled(botId: String?, recording: Boolean, call: Boolean) = botId == null && !recording && !call

internal class ModelLift {
    var committed = false
        private set

    fun claim(dx: Float, dy: Float, multilineText: Boolean) = !multilineText && startsBotLift(dx, dy)

    /** True only on the edge, even if the finger reverses and crosses again. */
    fun activate(distanceDp: Float, upwardDpPerSecond: Float): Boolean {
        if (committed || distanceDp < 40f && (distanceDp < 20f || upwardDpPerSecond < 600f)) return false
        committed = true
        return true
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ModelGesture(
    name: String, enabled: Boolean, idle: Boolean, motion: Boolean, multiline: Boolean, hasMic: Boolean,
    choose: () -> Unit, bar: @Composable (open: (() -> Unit)?) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("composer", 0) }
    var shown by remember { mutableIntStateOf(prefs.getInt("modelHint", 0)) }
    var hint by remember { mutableStateOf(false) }
    val nudge = remember { Animatable(0f) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val latest by rememberUpdatedState(choose)
    fun dismiss() {
        hint = false
        shown = 2
        prefs.edit().putInt("modelHint", 2).apply()
    }
    fun open() { dismiss(); latest() }
    LaunchedEffect(enabled, idle) {
        if (enabled && idle && shown < 2) {
            delay(600)
            hint = true
            shown++
            prefs.edit().putInt("modelHint", shown).apply()
            try { delay(6000) } finally { hint = false }
        }
    }
    LaunchedEffect(hint) {
        if (hint && shown == 1 && motion) nudge.animateTo(6f, spring)
        nudge.animateTo(0f, spring)
    }
    val view = LocalView.current
    val system = WindowInsets.mandatorySystemGestures
    val layout = LocalLayoutDirection.current
    val haptics = LocalHapticFeedback.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var distance by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val back = remember { Animatable(0f) }
    LaunchedEffect(dragging) {
        if (!dragging) {
            back.snapTo(distance)
            distance = 0f
            back.animateTo(0f, spring)
        }
    }
    fun lift() = if (dragging || distance != 0f) distance else back.value
    val preview by remember { derivedStateOf { dragging || distance > 0f || back.isRunning } }
    val gesture = if (!enabled) Modifier else Modifier.semantics {
        customActions = listOf(CustomAccessibilityAction("Choose model") { open(); true })
    }.onGloballyPositioned { origin = it.positionInWindow() }
        .pointerInput(multiline, hasMic, layout) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val p = origin + down.position
                if (p.y < system.getTop(this) || p.y >= view.rootView.height - system.getBottom(this) ||
                    p.x < system.getLeft(this, layout) || p.x >= view.rootView.width - system.getRight(this, layout)) return@awaitEachGesture
                val x = if (layout == androidx.compose.ui.unit.LayoutDirection.Ltr) down.position.x else size.width - down.position.x
                val text = x >= 52.dp.toPx() && x < size.width - (if (hasMic) 100.dp else 52.dp).toPx()
                val lift = ModelLift()
                val velocity = VelocityTracker()
                velocity.addPosition(down.uptimeMillis, p)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.isConsumed || change.id != down.id) break
                        // The dock can reveal under a stationary finger. Measure in window coordinates.
                        val position = origin + change.position
                        val delta = position - p
                        if (!dragging) {
                            if (!change.pressed || change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                            if (delta.getDistance() < viewConfiguration.touchSlop) continue
                            if (!lift.claim(delta.x, delta.y, multiline && text)) break
                            dragging = true
                        }
                        change.consume()
                        distance = (-delta.y / density).coerceAtLeast(0f)
                        velocity.addPosition(change.uptimeMillis, position)
                        if (!lift.committed && lift.activate(distance, -velocity.calculateVelocity().y / density)) {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        }
                        if (!change.pressed) {
                            if (lift.committed) open()
                            break
                        }
                    }
                } finally { dragging = false }
            }
        }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (hint && enabled && idle && !dragging) {
            Surface(Modifier.padding(bottom = 8.dp).height(32.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Swipe up to change model", Modifier.weight(1f, fill = false), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    IconButton(::dismiss, Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Dismiss model hint", Modifier.size(16.dp)) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().then(gesture), contentAlignment = Alignment.TopCenter) {
            if (enabled && preview) {
                Surface(Modifier.graphicsLayer {
                    alpha = (lift() / 32f).coerceIn(0f, 1f)
                    translationY = if (motion) -(lift().coerceAtMost(40f) * 1.3f).dp.toPx() else -40.dp.toPx()
                }.height(32.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(name, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.graphicsLayer {
                translationY = if (motion) -(nudge.value + (lift() * .3f).coerceIn(0f, 12f)).dp.toPx() else 0f
            }) { bar(if (enabled) ::open else null) }
        }
    }
}
