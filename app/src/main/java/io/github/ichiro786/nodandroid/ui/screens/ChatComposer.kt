package io.github.ichiro786.nodandroid.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.ui.components.frosted
import io.github.ichiro786.nodandroid.ui.morphThrough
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
    attachment: Attachment?, changeAttachment: (Attachment?) -> Unit, openArtifacts: () -> Unit, clear: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attachMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var clip by remember { mutableStateOf<File?>(null) }
    val available = home.canSend && progress == null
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            progress = "Uploading…"
            error = null
            try {
                changeAttachment(repository.upload(context.contentResolver, uri))
            } catch (e: Exception) {
                ensureActive()
                error = if (e is HttpFailure && e.code == 413) e.explanation()
                    else "Upload failed. Check access and choose a file under 90 MiB."
            } finally {
                progress = null
            }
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
                repository.voice(file, draft.text, reply, home.botId)
                clear()
            } catch (e: Exception) {
                ensureActive()
                // A server reason means Nod definitely rejected it; otherwise delivery is unknown.
                error = e.serverMessage()?.let { "Voice message not sent. $it" }
                    ?: "Voice message unconfirmed. Check chat before retrying and verify transcription is configured on Nod."
            } finally {
                file.delete()
                progress = null
            }
        }
    }
    // Each line and the controls morph between states (height on the spatial spec, content fading through)
    // instead of popping: uploading collapses into the attachment chip, the field into the recording bar.
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        ComposerLine(error, size, "Composer error") { message ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(message, Modifier.weight(1f), color = colors.error, style = MaterialTheme.typography.bodySmall)
                IconButton({ error = null }) { Icon(Icons.Default.Close, "Dismiss error") }
            }
        }
        ComposerLine(progress, size, "Composer progress") { Text(it, style = MaterialTheme.typography.labelLarge) }
        ComposerLine(attachment, size, "Composer attachment") { file ->
            InputChip(true, { changeAttachment(null) }, { Text(file.name, maxLines = 1) },
                trailingIcon = { Icon(Icons.Default.Close, "Remove attachment") })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedContent(
                targetState = recorder != null,
                modifier = Modifier.weight(1f),
                transitionSpec = { morphThrough(size) },
                contentAlignment = Alignment.CenterStart,
                label = "Composer controls",
            ) { recording ->
                if (recording) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Recording · Send to transcribe and post", Modifier.weight(1f))
                        TextButton({ discard() }) { Text("Cancel") }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().frosted(haze, MaterialTheme.shapes.extraLarge),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            FilledTonalIconButton({ attachMenu = true }, enabled = available && attachment == null, shape = CircleShape,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.surfaceContainerHigh)) {
                                Icon(Icons.Default.Add, "Attach a file")
                            }
                            DropdownMenu(attachMenu, { attachMenu = false }) {
                                DropdownMenuItem(text = { Text("From this phone") }, onClick = {
                                    attachMenu = false
                                    try {
                                        picker.launch(arrayOf("*/*"))
                                    } catch (_: Exception) {
                                        error = "No file picker available."
                                    }
                                })
                                DropdownMenuItem(text = { Text("From Artifacts") }, onClick = {
                                    attachMenu = false
                                    openArtifacts()
                                })
                            }
                        }
                        TextField(draft, { if (repository.safeInput(it.text)) change(it) },
                            Modifier.weight(1f).focusRequester(focus), enabled = available, maxLines = 4,
                            placeholder = { Text("Message ${home.bot?.name ?: "Nod"}…", maxLines = 1) },
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent))
                        IconButton({
                            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
                            else permission.launch(Manifest.permission.RECORD_AUDIO)
                        }, enabled = available && attachment == null) { ComposerIcon(false) }
                    }
                }
            }
            FilledIconButton({
                if (recorder != null) sendVoice()
                else if (home.refusesCode(draft.text)) error = codeRefusal
                else if (repository.send(draft.text, reply, files = listOfNotNull(attachment))) {
                    changeAttachment(null)
                    error = null
                    clear()
                }
            }, Modifier.size(56.dp), shape = MaterialTheme.shapes.medium,
                enabled = available && (draft.text.isNotBlank() || attachment != null || recorder != null)) {
                ComposerIcon(true)
            }
        }
    }
}

/**
 * A composer line shown while [value] is set (an error, upload progress, the attachment chip). Appearing and leaving
 * morph its height while the content fades through; a new value of the same line (another error) updates in place.
 */
@Composable
private fun <T : Any> ComposerLine(value: T?, size: FiniteAnimationSpec<IntSize>, label: String, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = value,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { morphThrough(size) },
        contentKey = { it != null },
        label = label,
    ) { shown -> if (shown != null) content(shown) }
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
