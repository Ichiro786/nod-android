package io.github.ichiro786.nodandroid.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.ui.components.*
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

internal object CallWave {
    fun age(i: Int, speaking: Boolean) = if (speaking) i else 8 - i
    fun x(i: Int, compact: Boolean) = 38f + i * (if (compact) 6f else 7f)
    fun halfHeight(i: Int, level: Float) = 1.5f + 15f * level.coerceIn(0f, 1f) * (1f - .075f * i)
    fun split(i: Int, progress: Float) = ((316f * progress - 12f * i) / 220f).coerceIn(0f, 1f)
}

internal enum class CallPose(val label: String) {
    Connecting("Connecting…"), Listening("Listening"), Thinking("Thinking"), Speaking("Speaking"),
    Muted("Muted"), Reconnecting("Reconnecting…")
}

@Composable
private fun motionEnabled() = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f

@Composable
internal fun CallStage(draft: String, scrolling: Boolean = false) {
    val voice = LocalVoice.current
    val motion = motionEnabled()
    val active = voice.active
    val ended = voice.ended
    val flight = LocalAgentSheet.current?.flight
    if (active && flight != null) {
        val seconds = voice.seconds
        SideEffect { flight.elapsed = seconds }
        DisposableEffect(flight) { onDispose { flight.elapsed = null } }
    }
    AnimatedVisibility(active || ended,
        enter = fadeIn(tween(150)) + if (motion) expandVertically() else EnterTransition.None,
        exit = fadeOut() + if (motion) shrinkVertically() else ExitTransition.None) {
        // Retain the summary during its exit transition.
        if (!active || ended) {
            EndedCall(draft, scrolling)
        } else {
            val pose = when {
                voice.phase == CallPhase.Reconnecting -> CallPose.Reconnecting
                voice.phase == CallPhase.Connecting -> CallPose.Connecting
                voice.muted -> CallPose.Muted
                voice.phase == CallPhase.Speaking -> CallPose.Speaking
                voice.phase == CallPhase.Thinking -> CallPose.Thinking
                else -> CallPose.Listening
            }
            CallPanel(pose, voice.transcript, voice.speaker, { voice.toggleSpeaker() },
                { voice.interrupt() }, { voice.level }, voice.error ?: if (voice.prompting) "Still there?" else null)
        }
    }
}

@Composable
internal fun CallPanel(pose: CallPose, transcript: String, speaker: Boolean, route: () -> Unit,
    interrupt: () -> Unit, level: () -> Float, notice: String? = null
) = CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (transcript.isNotBlank()) Text(transcript, Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
        BoxWithConstraints(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
            val compact = maxWidth < 312.dp
            if (pose == CallPose.Speaking) IconButton(interrupt, Modifier.align(Alignment.CenterStart).size(48.dp)) {
                Icon(NodIcons.Stop, "Interrupt speech")
            }
            val canvasWidth = minOf(if (compact) 184.dp else 200.dp, (maxWidth - 96.dp).coerceAtLeast(0.dp))
            val flight = LocalAgentSheet.current?.flight
            CallMark(Modifier.width(canvasWidth).fillMaxHeight()
                .semantics { contentDescription = pose.label; liveRegion = LiveRegionMode.Polite }
                .onGloballyPositioned {
                    flight?.stage = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                }.graphicsLayer {
                    if (flight?.elapsed != null) alpha = ((flight.progress.value - .85f) / .15f).coerceIn(0f, 1f)
                }, pose, compact, level)
            IconToggleButton(speaker, { route() }, Modifier.align(Alignment.CenterEnd).size(48.dp)) {
                Icon(if (speaker) NodIcons.Speak else Icons.Default.Call, "Speakerphone")
            }
        }
        if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp).heightIn(min = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallMark(modifier: Modifier, pose: CallPose? = null, compact: Boolean = false, level: () -> Float = { 0f }) {
    val colors = MaterialTheme.colorScheme
    val pink = colorResource(R.color.nod_pink)
    val ring = nodRingColor(LocalNodDarkTheme.current || colors.surface.luminance() < .25f)
    val motion = motionEnabled() && pose != null
    val connecting = pose == CallPose.Connecting || pose == CallPose.Reconnecting
    val listening = pose == CallPose.Listening
    val speaking = pose == CallPose.Speaking
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val meter = remember { VoiceMeter(true) }
    val time = remember { mutableLongStateOf(0L) }
    val reducedLevel = remember { mutableFloatStateOf(0f) }
    val readLevel by rememberUpdatedState(level)
    val arrival = remember { Animatable(if (motion && pose == CallPose.Connecting) 1f else 0f) }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(motion) { if (motion) arrival.animateTo(0f, spatial) else arrival.snapTo(0f) }
    val line = remember { Animatable(if (motion && connecting) 0f else 1f) }
    LaunchedEffect(motion) { if (motion) line.animateTo(1f, tween(260)) else line.snapTo(1f) }
    val split by animateFloatAsState(if (connecting) 0f else 1f,
        if (motion) tween(316, easing = LinearEasing) else tween(150), label = "Call connection")
    val transition = updateTransition(pose, label = "Call pose")
    @Composable fun weight(target: CallPose): State<Float> = transition.animateFloat(
        transitionSpec = { if (motion) tween(200) else snap() }, label = target.label
    ) { if (it == target) 1f else 0f }
    val orbit by weight(CallPose.Thinking)
    val muted by weight(CallPose.Muted)
    val inward by weight(CallPose.Listening)
    val outward by weight(CallPose.Speaking)
    val reconnect by weight(CallPose.Reconnecting)

    // Only the draw scope subscribes to the frame clock and audio envelope.
    LaunchedEffect(lifecycle, motion, pose) {
        if (pose == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (motion && pose != CallPose.Muted) {
                var previous = 0L
                while (true) withFrameMillis { now ->
                    if (previous != 0L) time.longValue += now - previous
                    previous = now
                    meter.frame(time.longValue) {
                        // VoiceMeter accepts linear PCM peaks and applies sqrt. Input is already normalized.
                        val a = if (listening || speaking) readLevel().coerceIn(0f, 1f) else 0f
                        (a * a * 32767f).toInt()
                    }
                }
            } else if (listening || speaking) while (true) {
                reducedLevel.floatValue = readLevel().coerceIn(0f, 1f)
                delay(250)
            }
        }
    }
    Canvas(modifier) {
        val t = time.longValue / 1000f
        val amplitude = if (motion) meter.level() else 0f
        val unit = if (pose == null) density else minOf(density, size.width / (if (compact) 184f else 200f))
        if (unit <= 0f) return@Canvas
        if (pose != null) {
            val pitch = if (compact) 6f else 7f
            val ink = colors.onSurface
            for (i in 0..8) {
                val gap = if (motion) CallWave.split(i, split) else 0f
                val x = CallWave.x(i, compact)
                val wave = if (motion) 1.5f * sin(NodTau * (i / 8f - t / 1.4f)) else 0f
                val y = wave * (1f - gap)
                val opacity = .35f + .55f * (1f - i / 8f) * (1f - orbit - muted).coerceAtLeast(0f)
                val sample = if (!motion) 0f else inward * meter.level(CallWave.age(i, false)) +
                    outward * meter.level(CallWave.age(i, true))
                val h = (CallWave.halfHeight(i, sample) - 1.5f) * unit * gap
                val extension = (pitch * 8 * line.value - i * pitch).coerceIn(0f, pitch) * (1f - gap)
                if (line.value * 8 < i) continue
                for (side in -1..1 step 2) {
                    val p = center + Offset(side * x, y) * unit
                    if (extension > 0f) {
                        val next = 1.5f * sin(NodTau * ((i + 1) / 8f - t / 1.4f))
                        val dy = if (motion) (next - wave) * extension / pitch else 0f
                        drawLine(ink, p, p + Offset(side * extension, dy) * unit, 3f * unit, StrokeCap.Round,
                            alpha = if (motion) opacity else opacity * (1f - split))
                    }
                    if (h > 0f) drawLine(ink, p - Offset(0f, h), p + Offset(0f, h), 3f * unit, StrokeCap.Round, alpha = opacity)
                    else if (!motion || extension == 0f) drawCircle(ink, 1.5f * unit, p, opacity)
                }
            }
            if (!motion && (listening || speaking)) {
                val start = center + Offset(-36f, 42f) * unit
                drawLine(ink, start, start + Offset(72f * unit, 0f), 4f * unit, StrokeCap.Round, alpha = .15f)
                drawLine(pink, start, start + Offset(72f * unit * reducedLevel.floatValue, 0f), 4f * unit, StrokeCap.Round)
            }
        }
        if (amplitude > 0f) for (i in 0..2) {
            val p = if (i == 2) t % 1f else (t / 1.35f + .5f * i) % 1f
            val strength = if (i == 2) .25f * outward else .35f * inward
            drawCircle(pink, (29f + 11f * p) * unit, center, strength * amplitude * (1f - p), Stroke(1.5f * unit))
        }
        drawCircle(ring, 23.9f * unit, center, 1f - .4f * muted, Stroke(9.5f * unit))
        val angle = NodTau * (t / 1.9f - .25f)
        val r = 28.4f * orbit * unit
        if (r > 0f) drawArc(pink, angle * 360f / NodTau - 60f, 60f, false, center - Offset(r, r),
            Size(2 * r, 2 * r), .55f * orbit, Stroke(3.96f * unit, cap = StrokeCap.Round))
        val dot = center + (NodSatellite - NodHub) * (.18f * unit * arrival.value) + Offset(cos(angle), sin(angle)) * r
        val radius = 9.9f + amplitude * (3.5f * inward + 2f * outward)
        drawCircle(lerp(pink, colors.onSurfaceVariant, muted), radius * unit, dot,
            1f - reconnect * .25f * (1f - cos(NodTau * t / 2f)))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CallSetup() {
    val voice = LocalVoice.current
    if (!voice.showSetup) return
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val model = voice.model
    ModalBottomSheet({ voice.dismissSetup() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CallMark(Modifier.size(96.dp))
                IconButton({ voice.dismissSetup() }, Modifier.size(48.dp).align(Alignment.TopStart)) {
                    Icon(Icons.Default.Close, "Close")
                }
            }
            Text("Talk to Nod", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Text("Speak naturally. Nod answers out loud and can use your apps.", textAlign = TextAlign.Center)
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHigh) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(NodIcons.Globe, null)
                    Text(voice.locale.displayName, style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (model == null) "This phone’s voice" else "Gemini Live · $model",
                        style = MaterialTheme.typography.titleMedium)
                    val recognition = when {
                        model != null -> "Google receives call audio and speaks directly. Host requests and results are shared with Gemini. Transcripts appear in this chat on this phone. API fees may apply."
                        voice.onDevice -> "Speech is recognized on this phone."
                        else -> "Speech is recognized by this phone’s speech service."
                    }
                    Text(if (model != null) recognition else "$recognition The transcript goes to your Nod. Android reads replies aloud. Its speech services may use the network.", color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                    if (model == null) {
                        Text("Add a Google AI Studio key to talk directly with Gemini Live.",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        TextButton({ voice.settings() }) { Text("Add key") }
                    } else TextButton({ voice.settings() }) { Text("Choose model and voice") }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Keep going when locked", style = MaterialTheme.typography.titleMedium)
                            Text("Your microphone stays on after the screen locks. A notification shows while it does.",
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        Switch(voice.locked, { voice.setBackground(it) }, Modifier.semantics {
                            contentDescription = "Keep going when locked"
                        })
                    }
                }
            }
            voice.error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.error, style = MaterialTheme.typography.bodyMedium) }
            if (voice.permissionError) TextButton({
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open Android settings") }
            Button({ voice.proceed() }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !voice.prompting) {
                Text("Continue")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EndedCall(draft: String, scrolling: Boolean) {
    val voice = LocalVoice.current
    var reading by remember { mutableStateOf(false) }
    val initialDraft = remember { draft }
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var exploring by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    val duration = remember { if (voice.connected) voice.seconds else null }
    val cause = remember { voice.error }
    val transcript = remember { voice.history.toList() }
    if (voice.ended && !exploring && !reading) {
        LaunchedEffect(Unit) { delay(8000); voice.dismissEnded() }
        LaunchedEffect(draft, scrolling) { if (scrolling || draft != initialDraft) voice.dismissEnded() }
    }
    EndedCard(duration, cause, transcript.isNotEmpty(),
        { reading = true }, { voice.start() }, { voice.dismissEnded() })
    if (reading) WorkSheet("Call transcript", { reading = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            transcript.forEach { Text(it) }
        }
    }
}

@Composable
internal fun EndedCard(seconds: Int?, error: String?, hasTranscript: Boolean,
    read: () -> Unit, retry: () -> Unit, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh) {
        Row(Modifier.heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).then(if (seconds != null && hasTranscript)
                Modifier.clickable(onClickLabel = "Open transcript", onClick = read) else Modifier)
                .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(24.dp)) {
                    for (i in -2..2) {
                        val h = when (i) { 0 -> 9f; -1, 1 -> 6f; else -> 3f }
                        drawLine(colors.primary, center + Offset(4.5f * i, -h) * density,
                            center + Offset(4.5f * i, h) * density, 2.5.dp.toPx(), StrokeCap.Round)
                    }
                }
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(if (seconds == null) "Couldn’t connect" else "Conversation ended",
                        style = MaterialTheme.typography.titleSmall)
                    val detail = listOfNotNull(seconds?.let { "${it}s" }, error).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail, color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (seconds == null) TextButton(retry) { Text("Try again") }
            IconButton(dismiss, Modifier.size(48.dp)) { Icon(Icons.Default.Close, "Dismiss call summary") }
        }
    }
}
