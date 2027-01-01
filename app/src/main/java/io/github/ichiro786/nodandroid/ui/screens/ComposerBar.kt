package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.ui.components.Dock
import io.github.ichiro786.nodandroid.ui.components.VoiceMeter
import io.github.ichiro786.nodandroid.ui.components.VoiceWaveform
import io.github.ichiro786.nodandroid.ui.components.frosted
import io.github.ichiro786.nodandroid.ui.morphThrough
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComposerBar(
    state: BarState, haze: HazeState, meter: VoiceMeter?, multiline: Boolean, muted: Boolean,
    enabled: Boolean, plusEnabled: Boolean, micEnabled: Boolean, sendEnabled: Boolean,
    plus: Modifier, resize: (Int) -> Unit, attachOrCancel: () -> Unit, models: (() -> Unit)?,
    recordOrMute: () -> Unit, send: () -> Unit, setup: () -> Unit, act: () -> Unit, field: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val inCall = state.action == BarAction.EndCall
    val radius by animateDpAsState(if (multiline && !state.recording) 24.dp else 28.dp,
        motion.fastSpatialSpec(), label = "Draft corners")
    val rotation by animateFloatAsState(if (state.recording) 45f else 0f, motion.fastSpatialSpec(), label = "Attach to cancel")
    Row(Modifier.fillMaxWidth().heightIn(min = Dock.Bar).frosted(haze, RoundedCornerShape(radius), dock = true)
        .padding(4.dp).onSizeChanged { resize(it.width) }, verticalAlignment = Alignment.Bottom) {
        Box(plus.size(48.dp).clip(CircleShape).combinedClickable(
            enabled = plusEnabled, role = Role.Button, onClick = attachOrCancel,
            onLongClickLabel = "Choose model", hapticFeedbackEnabled = false,
            onLongClick = models?.let { open -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); open() } },
        ), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, if (state.recording) "Cancel recording" else "Attachments and chat options",
                Modifier.size(24.dp).graphicsLayer { rotationZ = rotation }, tint = colors.onSurfaceVariant)
        }
        AnimatedContent(meter, Modifier.weight(1f), contentKey = { it != null },
            transitionSpec = { morphThrough(motion.fastSpatialSpec<IntSize>()) }, label = "Draft to voice") { recording ->
            if (recording == null) field() else RecordingLabel(recording)
        }
        AnimatedVisibility(state.mic || state.recording && meter?.motion == true || inCall,
            enter = expandHorizontally(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkHorizontally(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
            if (inCall && !state.mic) {
                FilledTonalIconButton(send, Modifier.size(48.dp).semantics { contentDescription = "Send message" }, enabled = sendEnabled) {
                    ComposerGlyph(BarAction.Send, LocalContentColor.current)
                }
            } else {
                val press = remember { MutableInteractionSource() }
                val pressed by press.collectIsPressedAsState()
                val description = when {
                    !inCall -> "Record voice message"
                    muted -> "Unmute microphone"
                    else -> "Mute microphone"
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (!state.recording) IconButton(recordOrMute, Modifier.size(48.dp).semantics {
                        contentDescription = description
                        if (inCall) toggleableState = androidx.compose.ui.state.ToggleableState(muted)
                    }, enabled = micEnabled, interactionSource = press) {}
                    CompositionLocalProvider(LocalContentColor provides when {
                        state.recording -> colors.primary
                        !micEnabled -> colors.onSurface.copy(alpha = .38f)
                        else -> colors.onSurfaceVariant
                    }) { Microphone(meter, pressed, inCall && muted) }
                }
            }
        }
        ComposerActionButton(state.action, enabled, setup, act)
    }
}

@Composable
private fun RecordingLabel(meter: VoiceMeter) {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = android.os.SystemClock.elapsedRealtime()
        while (true) {
            delay(1000)
            seconds = (android.os.SystemClock.elapsedRealtime() - start) / 1000L
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("%d:%02d".format(seconds / 60, seconds % 60), Modifier.padding(end = 8.dp),
            style = MaterialTheme.typography.titleSmall, maxLines = 1)
        if (meter.motion) {
            val grow = remember { Animatable(0f) }
            LaunchedEffect(Unit) { grow.animateTo(1f, tween(210, delayMillis = 90)) }
            VoiceWaveform(meter, Modifier.weight(1f).height(24.dp).graphicsLayer {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, .5f)
                scaleX = grow.value
                alpha = grow.value
            })
        } else Text("Recording", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Microphone(meter: VoiceMeter?, pressed: Boolean, muted: Boolean) {
    val color = LocalContentColor.current
    val motion = MaterialTheme.motionScheme
    val morph by animateFloatAsState(if (meter != null) 1f else if (pressed) .14f else 0f,
        motion.defaultSpatialSpec(), label = "Microphone to levels")
    val sizeFactor by animateFloatAsState(if (pressed) .85f else 1f, motion.fastSpatialSpec(), label = "Voice press")
    Canvas(Modifier.size(22.dp)) {
        val u = size.height / 24f
        val p = morph.coerceIn(0f, 1f)
        val rest = 1 - p
        scale(sizeFactor) {
            val cx = 12f
            val cy = 8f + 4f * p
            val height = 6f + p
            val half = 3f - 1.75f * p
            if (rest > 0f) {
                drawRoundRect(color, Offset((cx - half)*u, (cy - height)*u), Size(2*half*u, 2*height*u),
                    CornerRadius(half*u), style = Stroke(1.8f*u), alpha = rest)
                drawArc(color, 90f * p, 180f * rest, false, Offset((cx - 7)*u, 4*u), Size(14*u, 14*u),
                    style = Stroke(1.8f*u, cap = StrokeCap.Round), alpha = rest)
                drawLine(color, Offset(cx*u, 18*u), Offset(cx*u, (18 + 3*rest)*u), 2*u, StrokeCap.Round, alpha = rest)
            }
            if (p > 0f) {
                for (i in -2..2) {
                    val x = (cx + i * 3.6f * p) * u
                    val response = meter?.level(kotlin.math.abs(i)) ?: 0f
                    val h = (height * (1 - .31f * kotlin.math.abs(i)) + 4f * response) * u
                    drawLine(color, Offset(x, cy*u - h), Offset(x, cy*u + h), 2*u, StrokeCap.Round, alpha = p)
                }
            }
            if (muted) drawLine(color, Offset(3*u, 3*u), Offset(21*u, 21*u), 2*u, StrokeCap.Round)
        }
    }
}
