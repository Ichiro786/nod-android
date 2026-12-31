package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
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
        SettingsRow("Speech recognition", settings.model ?: "Android speech service · Add Google AI Studio key",
            io.github.ichiro786.nodandroid.ui.components.NodIcons.Speak, { open = true })
    }
    if (open) VoiceSettingsDialog(settings) { open = false }
}

@Composable
internal fun VoiceSettingsDialog(settings: VoiceSettings, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(settings.model ?: TranscribeModel) }
    var google by remember { mutableStateOf(settings.model != null || settings.suffix == null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun submit(test: Boolean = false, remove: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (test) {
                    transcribe(key.trim().ifEmpty { settings.read() }, model.trim(), testOnly = true)
                    status = "Google accepted setup. No audio sent."
                } else {
                    settings.save(key.trim(), model.trim().takeIf { google }, remove)
                    close()
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = (e as? LiveFailure)?.reason ?: "Check the transcription model, key and Android Keystore." }
            finally { busy = false }
        }
    }
    val ready = !busy && (!google || (key.trim().length > 8 || key.isEmpty() && settings.suffix != null))
    // Text fields inside a Material AlertDialog remeasure on every frame. This sheet settles, and hides the key from screenshots.
    ConnectionForm("Call transcription", close, secure = true) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Use Gemini Live transcription", Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
            Switch(google, { google = it; status = "" }, Modifier.semantics { contentDescription = "Use Gemini Live transcription" }, enabled = !busy)
        }
        Text(if (google) "Call audio goes to Google. API usage may cost money. Final transcripts go to Nod, not a separate Gemini chat."
            else "Use Android speech recognition. The service may use the network. Replies use Android text-to-speech.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        settings.suffix?.let { Text("Saved key ending in $it · only on this phone", style = MaterialTheme.typography.bodyMedium) }
        if (google) {
            ConnectionSecret(key, { key = it; status = "" }, "Google AI Studio API key", !busy)
            OutlinedTextField(model, { model = it; status = "" }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                label = { Text("Live transcription model") }, shape = MaterialTheme.shapes.medium, colors = modelFieldColors())
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotEmpty()) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Button({ submit() }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = ready) { Text("Save") }
        if (google) FilledTonalButton({ submit(test = true) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = ready) { Text("Test connection") }
        if (settings.suffix != null) TextButton({ submit(remove = true) }, Modifier.fillMaxWidth(), enabled = !busy) {
            Text("Remove key", color = MaterialTheme.colorScheme.error)
        }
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
