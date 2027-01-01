package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.*

@Composable
internal fun VoiceKeyRow() {
    val context = LocalContext.current
    val settings = remember { VoiceSettings(context.applicationContext) }
    var open by remember { mutableStateOf(false) }
    SettingsGroup("Calls on this phone") {
        SettingsRow("Gemini Live", settings.model?.let { "$it · ${settings.voiceLabel}" } ?: "Android speech service · Add Google AI Studio key",
            io.github.ichiro786.nodandroid.ui.components.NodIcons.Speak, { open = true })
    }
    if (open) VoiceSettingsDialog(settings) { open = false }
}

@Composable
internal fun VoiceSettingsDialog(settings: VoiceSettings, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var catalog by remember { mutableStateOf(settings.catalog) }
    var choice by remember { mutableStateOf(settings.selectedModel) }
    var voice by remember { mutableStateOf(catalog.voice(settings.voice, catalog.model(choice)).name) }
    var google by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<String?>(null) }
    var sample by remember { mutableStateOf<Job?>(null) }
    fun preview(name: String) {
        val again = playing == name
        sample?.cancel()
        playing = null
        if (again) return
        playing = name
        status = ""
        sample = scope.launch {
            try {
                val heard = previewVoice(key.trim().ifEmpty { settings.read() }, catalog.model(choice), name)
                if (!heard) status = "No sample came back. Try again."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = (e as? LiveFailure)?.reason ?: "Couldn’t play a sample." }
            finally { if (coroutineContext[Job] == sample) playing = null }
        }
    }
    fun changed() { saved = false; status = "" }
    fun submit(remove: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (!google || remove) {
                    settings.save("", null, remove = true)
                    close()
                } else {
                    val input = key.trim()
                    val result = discoverLive(input.ifEmpty { settings.read() }, if (input.isEmpty()) catalog else LiveCatalog())
                    val next = result.catalog
                    if (result.rejected) { status = result.status; return@launch }
                    val model = next.model(choice)
                    val selected = next.voice(voice, model).name
                    settings.save(input, model, choices = next, voice = selected)
                    catalog = next
                    choice = model
                    voice = selected
                    key = ""
                    saved = true
                    status = "Saved · " + result.status
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "Couldn’t save. Check the key and Android Keystore." }
            finally { busy = false }
        }
    }
    val ready = !busy && (!google || key.trim().length > 8 || key.isBlank() && settings.suffix != null)
    ConnectionForm("Call voice", close, secure = true) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Use Gemini Live", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(google, { google = it; changed() }, Modifier.semantics { contentDescription = "Use Gemini Live" }, enabled = !busy)
        }
        Text(if (google) "Add a Google AI Studio key to talk directly with Gemini. Audio and chat context go to Google. Transcripts and requested tasks go to Nod. API usage may cost money."
            else "Saving removes the key. Android handles speech recognition and spoken replies. Recognition may use the network.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        settings.suffix?.let { Text("Saved key ending in $it · only on this phone", style = MaterialTheme.typography.bodyMedium) }
        if (google) ConnectionSecret(key, { key = it; changed() }, "Google AI Studio API key", !busy)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotEmpty()) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Button({ if (saved) close() else submit() }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = ready) {
            Text(if (saved) "Done" else if (google) "Save and check key" else "Save")
        }
        if (google) LivePicker(catalog, catalog.model(choice), voice, !busy, ready, playing, ::preview,
            { choice = it; voice = catalog.voice(voice, it).name; changed() }, { voice = it; changed() })
        if (settings.suffix != null) TextButton({ submit(remove = true) }, Modifier.fillMaxWidth(), enabled = !busy) {
            Text("Remove key", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun LivePicker(catalog: LiveCatalog, model: String, voice: String, enabled: Boolean, canPreview: Boolean,
    playing: String?, preview: (String) -> Unit, onModel: (String) -> Unit, onVoice: (String) -> Unit) {
    var pickingModel by remember { mutableStateOf(false) }
    var pickingVoice by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val voices = remember(catalog, model) { catalog.voicesFor(model) }
    OutlinedButton({ pickingModel = !pickingModel; pickingVoice = false }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled && catalog.models.size > 1) { Text("Model · $model") }
    if (pickingModel) LazyColumn(Modifier.heightIn(max = 240.dp).selectableGroup()) {
        items(catalog.models, key = { it }) { id ->
            PickerRow(id, if (id == catalog.models.first()) "Recommended" else null, model == id, enabled,
                { onModel(id); pickingModel = false })
        }
    }
    OutlinedButton({ pickingVoice = !pickingVoice; pickingModel = false; query = "" },
        Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) {
        Text("Voice · ${voices.find { it.name == voice }?.label ?: voice}")
    }
    if (pickingVoice) {
        Text("Play a sample to hear a voice. Samples use your API key.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search name or style") },
            shape = MaterialTheme.shapes.medium)
        val results = remember(voices, query) {
            val words = query.trim()
            voices.filter { it.label.contains(words, true) || it.style.contains(words, true) }
        }
        if (results.isEmpty()) Text("No matching voices")
        LazyColumn(Modifier.heightIn(max = 280.dp).selectableGroup()) {
            items(results, key = { it.name }) { item ->
                PickerRow(item.label, item.style, voice == item.name, enabled, { onVoice(item.name); pickingVoice = false }) {
                    IconButton({ preview(item.name) }, Modifier.size(48.dp), enabled = canPreview) {
                        Icon(if (playing == item.name) NodIcons.Stop else NodIcons.Speak,
                            if (playing == item.name) "Stop sample" else "Play ${item.label} sample")
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(title: String, detail: String?, active: Boolean, enabled: Boolean, pick: () -> Unit,
    trailing: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium)
            .background(if (active) colors.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .selectable(active, enabled = enabled, role = Role.RadioButton, onClick = pick)
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (active) Text("✓", Modifier.clearAndSetSemantics {}, color = colors.primary)
        }
        trailing()
    }
}

@Composable
internal fun DisconnectDialog(server: String, close: () -> Unit, disconnect: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { VoiceSettings(context.applicationContext) }
    val title = "Disconnect from $server?"
    val detail = "This phone forgets the server address and token. You’ll need to pair again. If remote alerts are on, revoke them in Host controls first to confirm removal."
    if (settings.suffix == null) return TrustConfirm(title, detail, "Disconnect", close, disconnect)
    val scope = rememberCoroutineScope()
    var remove by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(detail)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Also remove the Google AI Studio key from this phone", Modifier.weight(1f))
                Checkbox(remove, { remove = it }, enabled = !busy)
            }
            if (failed) Text("Couldn’t remove the key. Try again.", color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        TextButton({
            busy = true
            scope.launch {
                try {
                    if (remove) settings.save("", null, remove = true) else settings.consent = false
                    disconnect()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
                finally { busy = false }
            }
        }, enabled = !busy) { Text("Disconnect", color = MaterialTheme.colorScheme.error) }
    }, dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } })
}
