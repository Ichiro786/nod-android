package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.CompanionRepository

private val replyModes = mapOf("auto" to "Automatic", "voice" to "After audio", "always" to "Always", "never" to "Never")

@Composable
internal fun VoiceScreen(repository: CompanionRepository, online: Boolean, padding: PaddingValues, openModels: () -> Unit) {
    val read = workRead(repository, online) { repository.speech() }
    val action = rememberWorkAction()
    val audio = rememberNodAudio()
    val settings = read.value
    var editor by remember { mutableStateOf<String?>(null) }
    fun save(field: String, value: String?) {
        action.perform("Couldn’t save voice settings.") {
            val updated = repository.chooseSpeech(field, value)
            read.value = read.value?.copy(speechVoice = updated.speechVoice, speechReply = updated.speechReply)
            editor = null
        }
    }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Voice & audio", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }
        item { VoiceKeyRow() }
        item {
            WorkError(action.error)
            WorkError("Couldn’t load voice settings.".takeIf { read.error }) { read.retry++ }
            if (settings == null && !read.error) WorkLoading()
        }
        if (settings != null) item {
            val canEdit = online && !read.error && !action.busy
            SettingsGroup("Audio in Chat") {
                SettingsRow("Microphone", if (settings.transcription) "Tap the microphone in Chat to record."
                    else "Nod needs a transcription provider for voice messages.", Icons.Default.Info)
                val voice = settings.voices.find { it.id == settings.speechVoice }
                val named = voice?.name ?: if (settings.speechVoice == null) "Automatic · ${settings.voices.find { it.id == settings.defaultVoice }?.name ?: "server default"}" else "Saved voice is unavailable"
                SettingsRow("Voice", if (settings.voices.isEmpty()) "$named · your voice provider lists no other voices" else named.orOffline(online),
                    io.github.ichiro786.nodandroid.ui.components.NodIcons.Speak,
                    { editor = "Voice" }.takeIf { canEdit && settings.voices.isNotEmpty() })
                SettingsRow("Spoken replies", (replyModes[settings.speechReply] ?: "Automatic").orOffline(online), androidx.compose.material.icons.Icons.Outlined.PlayArrow,
                    { editor = "Spoken replies" }.takeIf { canEdit })
            }
            if (settings.localInput != null || settings.local != null) Panel(Modifier.padding(top = 12.dp)) {
                Text("Local audio on your computer", style = MaterialTheme.typography.titleMedium)
                Text("Preparing a model can download files and use storage on the computer running Nod.")
                listOf(true to settings.localInput, false to settings.local).forEach { (inputOnly, status) ->
                    if (status != null) {
                        val name = if (inputOnly) "transcription" else "speech"
                        Text("Local $name · ${status.label()}")
                        if (status.state in setOf("not_downloaded", "failed")) FilledTonalButton({
                            audio.stop()
                            action.perform("Couldn’t confirm preparation. Refresh voices to check the download.") {
                                read.value = repository.prepareSpeech(inputOnly)
                            }
                        }, enabled = canEdit) { Text("Prepare $name") }
                    }
                }
                if (action.busy) WorkLoading()
                if (settings.transcriptionFormat == "wav") Text("Microphone format · WAV")
            }
            if (!settings.synthesis) {
                Panel(Modifier.padding(top = 12.dp)) {
                    Text("Spoken replies need a voice provider on your Nod server.")
                    FilledTonalButton(openModels) { Text("Open Models") }
                }
            }
            settings.voicesError?.let { Text(it, Modifier.padding(vertical = 8.dp)) }
            OutlinedButton({
                audio.stop()
                action.perform("Couldn’t refresh Nod’s voice catalog.") { read.value = repository.speech(refresh = true) }
            }, enabled = canEdit) { Text("Refresh voices") }
        }
    }

    editor?.let { title ->
        if (settings == null) return@let
        WorkSheet(title, { if (!action.busy) { audio.stop(); editor = null } }) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkError(action.error)
                if (title == "Spoken replies") {
                    replyModes.forEach { (value, label) ->
                        FilledTonalButton({ save("speechReply", value) }, Modifier.fillMaxWidth(), enabled = online && !action.busy) {
                            Text(if (settings.speechReply == value) "$label · selected" else label)
                        }
                    }
                    Text("Play a spoken reply in Chat when an audio recording is attached.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    FilledTonalButton({ audio.stop(); save("speechVoice", null) }, Modifier.fillMaxWidth(), enabled = online && !action.busy) {
                        Text(if (settings.speechVoice == null) "Automatic · selected" else "Automatic")
                    }
                    settings.voices.forEach { voice ->
                        Panel {
                            Text(voice.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull(voice.engine, voice.source, voice.language, voice.description).distinctBy { it.lowercase() }.filter { it.isNotBlank() }.joinToString(" · "))
                            if (audio.errorFor == voice.id) WorkError("Couldn’t play this voice preview.")
                            WorkActions {
                                FilledTonalButton({ audio.stop(); save("speechVoice", voice.id) }, enabled = online && !action.busy &&
                                    settings.speechVoice != voice.id) {
                                    Text(if (settings.speechVoice == voice.id) "Selected" else "Choose")
                                }
                                FilledTonalButton({ audio.toggle(voice.id) { repository.preview(voice.id) } }, enabled = online && !action.busy) {
                                    Text(if (audio.active == voice.id) "Stop preview" else "Preview")
                                }
                            }
                        }
                    }
                }
                FilledTonalButton({ audio.stop(); editor = null }, enabled = !action.busy) { Text("Close") }
            }
        }
    }
}
