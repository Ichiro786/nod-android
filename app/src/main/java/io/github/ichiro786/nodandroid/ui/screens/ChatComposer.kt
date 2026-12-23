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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.core.content.FileProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
    attachment: Attachment?, changeAttachment: (Attachment?) -> Unit, openArtifacts: () -> Unit, confirmClear: () -> Unit, clear: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pins by remember { mutableStateOf(emptyList<BotMention>()) }
    var attachMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var clip by remember { mutableStateOf<File?>(null) }
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed++ }
    LaunchedEffect(attachment?.id, home.online, resumed) {
        if (attachment != null && home.online) try {
            if (!repository.renew(attachment)) {
                changeAttachment(null)
                error = "Attachment expired. Attach it again."
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
          catch (_: Exception) { error = "Couldn’t check attachment. Try again." }
    }
    val available = home.canSend && progress == null
    val queue = home.canQueue && progress == null
    val colors = MaterialTheme.colorScheme
    SideEffect { busy(recorder != null || progress != null) }
    fun discard() {
        recorder?.release()
        recorder = null
        clip?.delete()
        clip = null
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { discard() }
    DisposableEffect(Unit) { onDispose { discard() } }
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
            }
        } catch (_: Exception) {
            discard()
            error = "Couldn’t start recording. Check microphone access and available storage."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) record() else error = "Allow microphone access in Android Settings to send voice messages."
    }
    fun upload(uri: android.net.Uri, temporary: File? = null) {
        scope.launch {
            progress = "Uploading…"
            error = null
            try {
                changeAttachment(repository.upload(context.contentResolver, uri))
            } catch (e: Exception) {
                ensureActive()
                error = if (e is HttpFailure && e.code == 413) e.explanation()
                    else "Upload failed. Check access and choose a file under 90 MiB."
            } finally {
                temporary?.delete()
                progress = null
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) upload(uri)
    }
    val cameraDirectory = File(context.cacheDir, "chat-camera")
    var capture by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    fun photoUri(photo: File) = FileProvider.getUriForFile(context, "${context.packageName}.activity-export", photo)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val photo = capture?.let { File(cameraDirectory, it) }
        capture = null
        if (photo != null) {
            if (ok && photo.length() > 0) upload(photoUri(photo), photo) else photo.delete()
        }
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
        recorder = null
        clip = null
        progress = "Transcribing and sending…"
        scope.launch {
            try {
                repository.voice(file, draft.text, reply, home.botId, validMentions(draft.text, pins, home.bots))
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
    val showMic = draft.text.isBlank() && attachment == null && recorder == null
    val corner by animateDpAsState(if (showMic) 28.dp else if (recorder != null) 12.dp else 20.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Composer action shape")
    fun startRecording() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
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
        ComposerLine(error, "Composer error") { message ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message, Modifier.weight(1f), color = colors.error, style = MaterialTheme.typography.bodySmall)
                IconButton({ error = null }) { Icon(Icons.Default.Close, "Dismiss error") }
            }
        }
        ComposerLine(progress, "Composer progress") { Text(it, style = MaterialTheme.typography.labelLarge) }
        ComposerLine(attachment, "Composer attachment") { file ->
            Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    IconButton({ changeAttachment(null) }) { Icon(Icons.Default.Close, "Remove attachment") }
                }
            }
        }
        Row(Modifier.fillMaxWidth().frosted(haze, MaterialTheme.shapes.extraLarge).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (recorder != null) {
                Text("Recording · Send to transcribe and post", Modifier.weight(1f))
                TextButton({ discard() }) { Text("Cancel") }
            } else {
                Row(Modifier.weight(1f).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        FilledTonalIconButton({ attachMenu = true }, enabled = available, shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.surfaceContainerHigh)) {
                            Icon(Icons.Default.Add, "Attachments and chat options")
                        }
                        DropdownMenu(attachMenu, { attachMenu = false }, shape = MaterialTheme.shapes.large,
                            containerColor = colors.surfaceContainerHigh) {
                            DropdownMenuItem(text = { Text("Take a photo") }, enabled = attachment == null,
                                leadingIcon = { Icon(Icons.Default.Create, null) }, onClick = {
                                    attachMenu = false
                                    try {
                                        cameraDirectory.mkdirs()
                                        val photo = File.createTempFile("photo-", ".jpg", cameraDirectory)
                                        capture = photo.name
                                        camera.launch(photoUri(photo))
                                    } catch (_: Exception) {
                                        capture?.let { File(cameraDirectory, it).delete() }
                                        capture = null
                                        error = "Camera unavailable. Choose a saved photo."
                                    }
                                })
                            DropdownMenuItem(text = { Text("Photos") }, enabled = attachment == null,
                                leadingIcon = { Icon(Icons.Default.Face, null) }, onClick = {
                                    attachMenu = false
                                    try { picker.launch(arrayOf("image/*")) }
                                    catch (_: Exception) { error = "No photo picker available." }
                                })
                            DropdownMenuItem(text = { Text("Files") }, leadingIcon = { Icon(Icons.Default.List, null) }, enabled = attachment == null, onClick = {
                                attachMenu = false
                                try {
                                    picker.launch(arrayOf("*/*"))
                                } catch (_: Exception) {
                                    error = "No file picker available."
                                }
                            })
                            repository.trust?.let { trust ->
                                VaultActions(trust, home.online, chat = true) { attachMenu = false; repository.refresh() }
                            }
                            DropdownMenuItem(text = { Text("From Artifacts") }, enabled = attachment == null, onClick = {
                                attachMenu = false
                                openArtifacts()
                            })
                            if (home.botId == null && home.messages.isNotEmpty()) {
                                HorizontalDivider()
                                DropdownMenuItem({ Text("Clear chat", color = colors.error) }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = {
                                    attachMenu = false
                                    confirmClear()
                                })
                            }
                        }
                    }
                    if (home.botId == null) repository.models?.let { ChatModels(it) }
                    TextField(draft, { if (repository.safeInput(it.text)) change(it) },
                        Modifier.weight(1f).focusRequester(focus), enabled = progress == null, maxLines = 4,
                        placeholder = { Text("Message ${home.bot?.name ?: "Nod"}…", maxLines = 1) },
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent))
                    if (!compact && !showMic) IconButton(::startRecording, enabled = available && attachment == null) {
                        ComposerIcon(false)
                    }
                }
            }
            FilledIconButton({
                if (showMic) startRecording()
                else if (recorder != null) sendVoice()
                else if (draft.text.clearsChat()) error = "Tap + in the main chat and choose Clear chat."
                else if (draft.text.length > MessageTextLimit) error = "Shorten your message to 100,000 characters."
                else if (home.refusesCode(draft.text)) error = codeRefusal
                else if (!home.online && (attachment != null || draft.text.trimStart().startsWith("/") || paymentCodeLike(draft.text)))
                    error = "Reconnect before sending files, commands or code-like text."
                else if (repository.send(draft.text, reply, files = listOfNotNull(attachment),
                        mentions = validMentions(draft.text, pins, home.bots))) {
                    pins = emptyList()
                    changeAttachment(null)
                    error = null
                    clear()
                }
            }, Modifier.size(48.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(corner),
                enabled = if (showMic || recorder != null) available else queue && (draft.text.isNotBlank() || attachment != null)) {
                AnimatedContent(!showMic, label = "Record or send") { send -> ComposerIcon(send) }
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

@Composable
private fun ComposerIcon(send: Boolean) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp).semantics { contentDescription = if (send) "Send message" else "Record voice message" }) {
        val u = size.width / 24f
        fun line(x: Float, y: Float, a: Float, b: Float) =
            drawLine(color, Offset(x*u, y*u), Offset(a*u, b*u), 2*u, StrokeCap.Round)
        if (send) {
            line(12f, 4f, 12f, 20f)
            line(5f, 11f, 12f, 4f)
            line(19f, 11f, 12f, 4f)
        } else {
            drawRoundRect(color, Offset(9*u, 2*u), Size(6*u, 12*u), CornerRadius(3*u), style = Stroke(1.8f*u))
            drawArc(color, 0f, 180f, false, Offset(5*u, 4*u), Size(14*u, 14*u), style = Stroke(1.8f*u))
            line(12f, 18f, 12f, 21f)
        }
    }
}
