package io.github.ichiro786.nodandroid.ui.screens

import android.Manifest
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onPlaced
import io.github.ichiro786.nodandroid.ui.GrowSpot
import io.github.ichiro786.nodandroid.ui.morphThrough
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.ui.components.frosted
import java.io.File
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

// Voice is transcribed on the server, so it can't be checked for a spoken code first.
private const val codeRefusal = "A payment is waiting for its card security code. Enter it on your computer, not in this chat."

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatComposer(
    home: Home, repository: NodRepository, haze: HazeState, focus: FocusRequester, draft: TextFieldValue,
    change: (TextFieldValue) -> Unit, reply: String?, busy: (Boolean) -> Unit,
    openArtifacts: () -> Unit, confirmClear: () -> Unit, quote: String? = null, clear: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var pins by remember { mutableStateOf(emptyList<BotMention>()) }
    val tray = repository.uploads
    val files by tray.files.collectAsState()
    val waiting by tray.sending.collectAsState()
    val picker = io.github.ichiro786.nodandroid.ui.picker.LocalPicker.current
    val plus = remember { GrowSpot() }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var clip by remember { mutableStateOf<File?>(null) }
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed++ }
    // Files expire on the host if the message takes too long, so what is already there is checked on return.
    LaunchedEffect(home.online, resumed) {
        if (home.online) for (file in tray.files.value) file.done?.let { done ->
            try {
                if (!repository.renew(done)) tray.fail(file.id, "This file expired. " + if (file.item != null) "Retry to upload it again." else "Attach it again.")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { }
        }
    }
    val available = home.canSend && progress == null
    var defer by remember(home.replying) { mutableStateOf(false) }
    val queue = (home.canQueue || home.canHold) && progress == null
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val voice = io.github.ichiro786.nodandroid.ui.components.LocalVoicePose.current
    SideEffect {
        voice.recording = recorder != null
        busy(recorder != null || progress != null)
    }
    fun discard() {
        recorder?.release()
        recorder = null
        clip?.delete()
        clip = null
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { discard() }
    DisposableEffect(Unit) { onDispose { voice.recording = false; discard() } }
    fun record() {
        if (recorder != null) return
        if (!available) {
            error = "Chat isn’t ready. Tap the microphone again when connected."
            return
        }
        if (draft.text.clearsChat() || draft.text.length > MessageTextLimit) {
            error = "Remove the command or shorten your caption before recording."
            return
        }
        if (home.verification.isNotEmpty()) {
            error = codeRefusal
            return
        }
        error = null
        try {
            val file = File.createTempFile("voice-", ".m4a", context.cacheDir)
            clip = file
            @Suppress("DEPRECATION")
            val mic = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            recorder = mic
            mic.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                setMaxFileSize(24L * 1024 * 1024)
                setOnInfoListener { source, what, _ ->
                    if (source == recorder && what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                        discard()
                        error = "Recording too long. Try a shorter voice message."
                    }
                }
                setOnErrorListener { source, _, _ ->
                    if (source == recorder) {
                        discard()
                        error = "Recording stopped. Check microphone access."
                    }
                }
                prepare()
                start()
                haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
            }
        } catch (_: Exception) {
            discard()
            error = "Couldn’t start recording. Check microphone access and available storage."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) record() else error = "Allow microphone access in Android Settings to send voice messages."
    }
    fun sendVoice() {
        val file = clip ?: return
        val mic = recorder ?: return
        try {
            mic.stop()
        } catch (_: RuntimeException) {
            discard()
            error = "No audio captured. Try recording for longer."
            return
        }
        mic.release()
        haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
        recorder = null
        clip = null
        progress = "Transcribing and sending…"
        scope.launch {
            try {
                repository.voice(file, draft.text, reply, home.botId, validMentions(draft.text, pins, home.bots), quote)
                pins = emptyList()
                clear()
            } catch (e: Exception) {
                ensureActive()
                error = "Voice message unconfirmed. Check chat before retrying and verify transcription is configured on Nod."
            } finally {
                file.delete()
                progress = null
            }
        }
    }
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 350
    val showMic = draft.text.isBlank() && files.isEmpty() && recorder == null
    // An empty composer stops the running turn; typing turns it back into Send, which queues.
    val showStop = showMic && home.stoppable
    val action = if (showStop) ComposerAction.Stop else if (showMic || recorder != null) ComposerAction.Record else ComposerAction.Send
    val corner by animateDpAsState(when {
        showStop -> 16.dp
        showMic -> 28.dp
        recorder != null -> 12.dp
        else -> 20.dp
    },
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Composer action shape")
    fun startRecording() {
        try {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        } catch (_: RuntimeException) {
            error = "Can’t request microphone access. Check Android Settings or send text instead."
        }
    }
    fun submit() {
        if (draft.text.clearsChat()) error = "Tap + in the main chat and choose Clear chat."
        else if (draft.text.length > MessageTextLimit) error = "Shorten your message to 100,000 characters."
        else if (home.refusesCode(draft.text)) error = codeRefusal
        else if (files.any { it.done == null }) { tray.sendWhenReady(true); return }
        else if (repository.send(draft.text, reply, quote = quote, afterTurn = defer, files = files.mapNotNull { it.done },
                mentions = validMentions(draft.text, pins, home.bots))) {
            pins = emptyList()
            tray.clear()
            error = null
            clear()
            return
        }
        tray.sendWhenReady(false)
    }
    LaunchedEffect(waiting, files, queue) {
        if (waiting && files.isEmpty()) tray.sendWhenReady(false)
        else if (waiting && queue && files.all { it.done != null }) submit()
    }
    fun openPicker() {
        val room = MaxFiles - files.size
        if (room <= 0) { error = "One message carries up to $MaxFiles files."; return }
        error = null
        picker?.open(io.github.ichiro786.nodandroid.ui.picker.PickerRequest(
            origin = plus.origin(), caption = draft.text, room = room, online = home.online, trust = repository.trust,
            accepts = repository::safeInput, artifacts = openArtifacts,
            clearChat = if (home.botId == null && home.messages.isNotEmpty()) confirmClear else null, refresh = repository::refresh,
            send = { items, smaller, caption ->
                change(TextFieldValue(caption, androidx.compose.ui.text.TextRange(caption.length)))
                tray.add(items, smaller)
                tray.sendWhenReady(true)
            },
            dismissed = { caption -> if (caption != draft.text) change(TextFieldValue(caption, androidx.compose.ui.text.TextRange(caption.length))) },
        ))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (home.botId == null && queue && recorder == null) {
            MentionPicker(home.bots, draft) { pin, next ->
                if (repository.safeInput(next.text)) {
                    pins = validMentions(next.text, listOf(pin) + pins, home.bots)
                    change(next)
                }
            }
        }
        if (home.replying && queue && draft.text.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!defer, { defer = false }, { Text("Send now") })
                FilterChip(defer, { defer = true }, { Text("Queue after reply") })
            }
            Text(if (defer) "Wait on this phone until the turn ends." else "Send a follow-up to steer Nod. The host decides when it’s read.",
                style = MaterialTheme.typography.bodySmall)
        }
        ComposerLine(error, "Composer error") { message ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message, Modifier.weight(1f), color = colors.error, style = MaterialTheme.typography.bodySmall)
                IconButton({ error = null }) { Icon(Icons.Default.Close, "Dismiss error") }
            }
        }
        // A greyed-out button says why.
        val blocked = when {
            home.canHold && progress == null && recorder == null && draft.text.isNotBlank() -> "Sends once your computer is back."
            queue || progress != null || recorder != null || draft.text.isBlank() && files.isEmpty() -> null
            home.connection == Connection.Unauthorized -> "Pair this phone again to send."
            !home.online -> "Open this chat once while connected to write here. Your words are kept."
            else -> "Nod is still taking your last message."
        }
        ComposerLine(blocked, "Why Send is off") { Text(it, Modifier.padding(start = 12.dp, bottom = 4.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        ComposerLine(progress, "Composer progress") { Text(it, style = MaterialTheme.typography.labelLarge) }
        ComposerLine(files.takeIf { it.isNotEmpty() }, "Composer files") { list ->
            UploadRow(list, waiting, tray::retry, tray::remove) { tray.sendWhenReady(false) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (recorder != null) {
                RecordingLabel(Modifier.weight(1f))
                TextButton({ discard(); haptics.performHapticFeedback(HapticFeedbackType.ToggleOff) }) { Text("Cancel") }
            } else {
                Row(Modifier.weight(1f).heightIn(min = 60.dp).frosted(haze, RoundedCornerShape(30.dp)).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton({ focusManager.clearFocus(); openPicker() }, Modifier.onPlaced(plus::place), enabled = progress == null, shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.surfaceContainerHigh)) {
                        Icon(Icons.Default.Add, "Attachments and chat options")
                    }
                    BasicTextField(draft, { if (repository.safeInput(it.text)) change(it) },
                        Modifier.weight(1f).heightIn(min = 48.dp).focusRequester(focus).padding(horizontal = 8.dp, vertical = 12.dp),
                        enabled = progress == null, maxLines = 6, cursorBrush = SolidColor(colors.primary),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        decorationBox = { field ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (draft.text.isEmpty()) Text("Message ${home.bot?.name ?: "Nod"}…", maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyLarge)
                                field()
                            }
                        })
                    // The model choice steps aside once you start writing, so the draft gets the width.
                    val motion = MaterialTheme.motionScheme
                    AnimatedVisibility(home.botId == null && draft.text.isEmpty(),
                        enter = expandHorizontally(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                        exit = shrinkHorizontally(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
                        repository.models?.let { ChatModels(it, repository.health.collectAsState().value) }
                    }
                    if (!compact && !showMic) IconButton(::startRecording, enabled = available && files.isEmpty()) {
                        ComposerIcon(ComposerAction.Record)
                    }
                }
            }
            FilledIconButton({
                if (showStop) repository.stop()
                else if (showMic) startRecording()
                else if (recorder != null) sendVoice()
                else submit()
            }, Modifier.size(60.dp), interactionSource = press, shape = RoundedCornerShape(corner),
                enabled = if (showStop) "stop" !in home.submitting else if (showMic || recorder != null) available || !home.online && home.awake else queue && ((draft.text.isNotBlank() || files.isNotEmpty()) && !waiting)) {
                AnimatedContent(action, label = "Record, send or stop") {
                    ComposerIcon(it, recorder, pressed)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T : Any> ComposerLine(value: T?, label: String, content: @Composable (T) -> Unit) {
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    AnimatedContent(
        targetState = value,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { morphThrough(size) },
        contentKey = { it != null },
        label = label,
    ) { shown ->
        if (shown != null) content(shown)
    }
}

private enum class ComposerAction(val label: String) { Record("Record voice message"), Send("Send message"), Stop("Stop reply") }

@Composable
private fun RecordingLabel(modifier: Modifier) {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = android.os.SystemClock.elapsedRealtime()
        while (true) {
            delay(1000)
            seconds = (android.os.SystemClock.elapsedRealtime() - start) / 1000L
        }
    }
    Column(modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
        Text("Listening · %d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.titleSmall)
        Text("Send to transcribe and post", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComposerIcon(action: ComposerAction, recorder: MediaRecorder? = null, pressed: Boolean = false) {
    val color = LocalContentColor.current
    val mic = action == ComposerAction.Record
    val listening = mic && recorder != null
    val motion = MaterialTheme.motionScheme
    val morph by animateFloatAsState(if (listening) 1f else if (mic && pressed) .22f else 0f,
        motion.defaultSpatialSpec(), label = "Microphone to levels")
    val sizeFactor by animateFloatAsState(if (pressed) .85f else 1f, motion.fastSpatialSpec(), label = "Voice press")
    val reduced = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    val level = remember(recorder) { androidx.compose.animation.core.Animatable(0f) }
    if (mic && recorder != null && !reduced) LaunchedEffect(recorder) {
        // Use actual input, not a pretend waveform. The recorder owns the samples and is released on stop.
        while (true) {
            delay(16)
            val peak = try { recorder.maxAmplitude } catch (_: RuntimeException) { break }
            level.animateTo(kotlin.math.sqrt(peak.coerceIn(0, 32767) / 32767f), androidx.compose.animation.core.tween(90))
        }
    }
    Canvas(Modifier.size(32.dp, 24.dp).semantics { contentDescription = if (listening) "Send voice message" else action.label }) {
        val u = size.height / 24f
        val inset = (size.width - size.height) / 2
        fun line(x: Float, y: Float, a: Float, b: Float) =
            drawLine(color, Offset(inset + x*u, y*u), Offset(inset + a*u, b*u), 2*u, StrokeCap.Round)
        if (action == ComposerAction.Stop) {
            drawRoundRect(color, Offset(inset + 6*u, 6*u), Size(12*u, 12*u), CornerRadius(3*u))
        } else if (action == ComposerAction.Send) {
            line(12f, 4f, 12f, 20f)
            line(5f, 11f, 12f, 4f)
            line(19f, 11f, 12f, 4f)
        } else {
            val p = morph.coerceIn(0f, 1f)
            val rest = 1 - p
            scale(sizeFactor) {
                // The capsule contracts to the middle bar. The two sides of its cradle unfold into levels.
                val cx = 16f - 7f * p
                val height = 6f + p * (1f + level.value * 4f)
                val half = 3f - 1.75f * p
                drawRoundRect(color, Offset((cx - half)*u, (8f + 4f*p - height)*u), Size(2*half*u, 2*height*u),
                    CornerRadius(half*u), style = Stroke(1.8f*u), alpha = rest)
                if (rest > 0f) {
                    drawArc(color, 0f, 180f * rest, false, Offset((cx - 7)*u, 4*u), Size(14*u, 14*u),
                        style = Stroke(1.8f*u, cap = StrokeCap.Round), alpha = rest)
                    drawLine(color, Offset(cx*u, 18*u), Offset(cx*u, (18 + 3*rest)*u), 2*u, StrokeCap.Round, alpha = rest)
                }
                if (p > 0f) {
                    for (i in -2..2) {
                        val x = (cx + i * 3.6f * p) * u
                        val h = height * (1 - .31f * kotlin.math.abs(i)) * u
                        drawLine(color, Offset(x, 12*u - h), Offset(x, 12*u + h), 2*u, StrokeCap.Round, alpha = p)
                    }
                    // The post action remains explicit in the listening state.
                    val x = (25f + 5 * rest) * u
                    drawLine(color, Offset(x, 18*u), Offset(x, 6*u), 2*u, StrokeCap.Round, alpha = p)
                    for (sign in -1..1 step 2) drawLine(color, Offset(x, 6*u), Offset(x + sign*4*u, 10*u), 2*u, StrokeCap.Round, alpha = p)
                }
            }
        }
    }
}
