package io.github.ichiro786.nodandroid.ui.screens

import android.Manifest
import androidx.compose.animation.AnimatedContent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import io.github.ichiro786.nodandroid.ui.components.Dock
import io.github.ichiro786.nodandroid.ui.components.LocalDock
import io.github.ichiro786.nodandroid.ui.components.VoiceMeter
import java.io.File
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

// Voice is transcribed on the server, so it can't be checked for a spoken code first.
private const val codeRefusal = "A payment is waiting for its card security code. Enter it on your computer, not in this chat."

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatComposer(
    home: Home, repository: NodRepository, haze: HazeState, focus: FocusRequester, draft: TextFieldValue,
    change: (TextFieldValue) -> Unit, reply: String?,
    openArtifacts: () -> Unit, confirmClear: () -> Unit, quote: String? = null, hasRows: Boolean = false, clear: () -> Unit,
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
    var recorder by remember { mutableStateOf<VoiceClip?>(null) }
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
    val call = LocalVoice.current
    val voice = io.github.ichiro786.nodandroid.ui.components.LocalVoicePose.current
    val motionEnabled = scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val mic = recorder
    val meter = remember(mic, motionEnabled) { mic?.let { VoiceMeter(motionEnabled) } }
    if (mic != null && meter != null && meter.motion) LaunchedEffect(meter) {
        val readPeak = mic::drainPeak
        while (true) withInfiniteAnimationFrameMillis { meter.frame(it, readPeak) }
    }
    SideEffect {
        voice.recording = meter
        voice.mediaBusy = recorder != null || progress != null
    }
    fun discard() {
        recorder?.release()
        recorder = null
        clip?.delete()
        clip = null
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { discard() }
    DisposableEffect(voice) {
        onDispose {
            voice.recording = null
            voice.mediaBusy = false
            discard()
        }
    }
    fun record() {
        if (recorder != null || call.active) return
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
            val file = File.createTempFile("voice-", ".wav", context.cacheDir)
            clip = file
            val mic = VoiceClip(file) { reason ->
                if (clip == file) { discard(); error = reason }
            }
            recorder = mic
            mic.start()
            // Block an already-started avatar gesture before the next composition.
            voice.mediaBusy = true
            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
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
    var multiline by remember { mutableStateOf(false) }
    var contentWidth by remember { mutableIntStateOf(0) }
    var proseWidth by remember { mutableFloatStateOf(0f) }
    // Always test against the narrower field. Re-inserting the mic based on lineCount alone oscillates.
    val density = LocalDensity.current
    val reserved = with(density) { 3 * 48.dp.roundToPx() + 4.dp.roundToPx() + 8.dp.roundToPx() }
    val state = composerMorph(call.active, meter != null, draft.text.isNotBlank(), files.isNotEmpty(),
        home.stoppable, multiline, proseWidth <= contentWidth - reserved, density.fontScale)
    val models = repository.models
    val snapshot = models?.state?.collectAsState()?.value?.snapshot
    val modelName = snapshot?.selection?.let { snapshot.modelName(it) } ?: "Choose model"
    val canChoose = models != null && modelsEnabled(home.botId, meter != null, call.active)
    var sheet by remember(canChoose) { mutableStateOf(false) }
    val dock = LocalDock.current
    DisposableEffect(sheet, dock) {
        dock.modelSheet = sheet
        onDispose { dock.modelSheet = false }
    }
    if (sheet && models != null) ModelSheet(models, repository.health.collectAsState().value) { sheet = false }
    fun chooseModel() {
        focusManager.clearFocus()
        sheet = true
    }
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
    fun openPicker(choose: (() -> Unit)?) {
        val room = MaxFiles - files.size
        if (room <= 0) { error = "One message carries up to $MaxFiles files."; return }
        error = null
        picker?.open(io.github.ichiro786.nodandroid.ui.picker.PickerRequest(
            modelName = modelName, chooseModel = choose,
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
    Column(Modifier.fillMaxWidth().padding(horizontal = Dock.Side)) {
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
        }
        ComposerLine(files.takeIf { it.isNotEmpty() }, "Composer files") { list ->
            UploadRow(list, waiting, tray::retry, tray::remove) { tray.sendWhenReady(false) }
        }
        ComposerLine(error, "Composer error") { message ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message, Modifier.weight(1f), color = colors.error, style = MaterialTheme.typography.bodySmall)
                IconButton({ error = null }) { Icon(Icons.Default.Close, "Dismiss error") }
            }
        }
        // A greyed-out button says why.
        val blocked = when {
            state.action == BarAction.Live && progress == null -> when {
                home.connection == Connection.Unauthorized -> "Pair this phone again to call."
                !home.online -> "Connect to your computer to start a call."
                home.verification.isNotEmpty() -> "Finish payment verification on your computer before calling."
                !call.canStart -> "Voice calls aren’t available in this chat right now."
                else -> null
            }
            home.canHold && progress == null && recorder == null && draft.text.isNotBlank() -> "Sends once your computer is back."
            queue || progress != null || recorder != null || draft.text.isBlank() && files.isEmpty() -> null
            home.connection == Connection.Unauthorized -> "Pair this phone again to send."
            !home.online -> "Open this chat once while connected to write here. Your words are kept."
            else -> "Nod is still taking your last message."
        }
        ComposerLine(blocked, "Why Send is off") { Text(it, Modifier.padding(start = 12.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        ComposerLine(progress, "Composer progress") { Text(it, style = MaterialTheme.typography.labelLarge) }
        val sendEnabled = queue && !waiting && (draft.text.isNotBlank() || files.isNotEmpty())
        val enabled = when (state.action) {
            BarAction.Live -> progress == null && blocked == null
            BarAction.Stop -> "stop" !in home.submitting
            BarAction.Confirm -> available || !home.online && home.awake
            BarAction.Send -> sendEnabled
            BarAction.EndCall -> true
        }
        val idle = !hasRows && !sheet && !home.replying && !home.needsYou && draft.text.isEmpty() &&
            files.isEmpty() && error == null && progress == null && blocked == null && picker?.request == null
        ModelGesture(modelName, canChoose, idle, motionEnabled, multiline, state.mic, ::chooseModel) { choose ->
            ComposerBar(state, haze, meter, multiline, call.muted, enabled,
                plusEnabled = progress == null, micEnabled = call.active || available && files.isEmpty(),
                sendEnabled = sendEnabled, plus = Modifier.onPlaced(plus::place), resize = { contentWidth = it },
                attachOrCancel = {
                    if (recorder != null) {
                        discard()
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
                    } else {
                        focusManager.clearFocus()
                        openPicker(choose)
                    }
                }, models = choose,
                recordOrMute = { if (call.active) call.toggleMute() else startRecording() },
                send = ::submit, setup = { call.setup() }, act = {
                    when (state.action) {
                        BarAction.Live -> { focusManager.clearFocus(); call.start() }
                        BarAction.EndCall -> call.end()
                        BarAction.Send -> submit()
                        BarAction.Stop -> repository.stop()
                        BarAction.Confirm -> sendVoice()
                    }
                }) {
                BasicTextField(draft, { if (repository.safeInput(it.text)) change(it) },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(focus)
                        .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    enabled = progress == null && recorder == null, maxLines = 5, cursorBrush = SolidColor(colors.primary),
                    onTextLayout = {
                        multiline = it.lineCount > 1
                        proseWidth = it.multiParagraph.maxIntrinsicWidth
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (draft.text.isEmpty()) Text("Message ${home.bot?.name ?: "Nod"}", maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge)
                            field()
                        }
                    })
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
        if (shown != null) Box(Modifier.padding(bottom = 6.dp)) { content(shown) }
    }
}
