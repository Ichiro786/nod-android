package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodIcons

@Composable
internal fun LocalFilesSheet(files: LocalFilesRepository, online: Boolean, close: () -> Unit) {
    val action = rememberWorkAction()
    val keepOut = workRead(files, online) { files.keepOutOrMissing() }
    val prefs = workRead(files, online) { files.preference() }
    var removing by remember { mutableStateOf<String?>(null) }
    WorkSheet("Files on your computer", close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WorkError(action.error)
            Panel {
                val state = keepOut.value
                WorkError("Couldn’t check local file access.".takeIf { keepOut.error }) { keepOut.retry++ }
                if (state == null && !keepOut.error) WorkLoading()
                if (state != null && !state.available) {
                    Text("Local file access isn’t available on this Nod. It works in the Nod desktop app.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state?.available == true) {
                    val editable = online && !action.busy && !keepOut.error && !prefs.error
                    val saved = prefs.value
                    WorkError("Couldn’t check local file access settings.".takeIf { prefs.error }) { prefs.retry++ }
                    if (saved == null && !prefs.error) WorkLoading()
                    if (saved != null) {
                        SwitchRow("Local file access",
                            "Let Nod work with files in your home folder and external drives in work you start.",
                            saved.localFilesEnabled,
                            { on -> action.perform("Couldn’t change local file access.") { prefs.value = files.setEnabled(on) } },
                            editable)
                    }
                    Text("Kept out of local files · ${state.paths.size}", style = MaterialTheme.typography.titleSmall)
                    if (state.paths.isEmpty()) {
                        Text("No folders are kept out. Ask Nod to keep one out.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("Nod never opens or changes anything in these folders. Only you can remove one here.")
                    }
                    state.paths.forEach { folder ->
                        SettingsRow(folder, "Nod keeps out of this folder.", NodIcons.Document,
                            { removing = folder }.takeIf { editable })
                    }
                }
            }
            TextButton(close) { Text("Close") }
        }
    }
    removing?.let { folder ->
        TrustConfirm("Let Nod into this folder again?",
            "Removing $folder from the keep-out list lets Nod open and change files there.",
            "Let in", { removing = null }) {
            removing = null
            action.perform("Couldn’t change the keep-out list. Refresh to check the current settings.") {
                keepOut.value = files.letIn(folder)
            }
        }
    }
}
