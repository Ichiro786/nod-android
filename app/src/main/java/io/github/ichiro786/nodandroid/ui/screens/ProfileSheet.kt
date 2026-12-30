package io.github.ichiro786.nodandroid.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.LocalProfile
import io.github.ichiro786.nodandroid.ui.components.ProfileAvatar
import io.github.ichiro786.nodandroid.ui.components.connectionMood
import io.github.ichiro786.nodandroid.ui.components.serverName
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ProfileHeader(home: Home, profile: LocalProfile, owner: String?, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = edit, shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(profile, Modifier.size(64.dp), owner ?: "You")
            Column(Modifier.weight(1f)) {
                Text(profile.name ?: owner ?: "You", Modifier.semantics { heading() }, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall)
                Text("${profile.machine} · ${connectionMood(home.connection)}", maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    color = if (home.online) colors.tertiary else colors.onSurfaceVariant)
            }
            Icon(Icons.Outlined.Create, "Edit profile", tint = colors.primary)
        }
    }
}

@Composable
private fun profileStore(origin: String?): ProfilePreferences? {
    val app = LocalContext.current.applicationContext
    return remember(app, origin) { profileScope(origin)?.let { ProfilePreferences(app, it) } }
}

@Composable
internal fun ProfileSheet(home: Home, profile: LocalProfile, owner: String?, close: () -> Unit) {
    val origin = home.origin
    val store = profileStore(origin)
    val scope = rememberCoroutineScope()
    var editingMachine by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun changePhoto(uri: Uri?) {
        if (saving || store == null) return
        saving = true
        error = null
        scope.launch {
            try {
                store.changePhoto(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Couldn’t update the photo. Try again or choose a different image."
            } finally {
                saving = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) changePhoto(uri) }
    val colors = MaterialTheme.colorScheme
    val machine = editingMachine
    WorkSheet(if (machine == null) "Your profile" else nameTitle(machine), close) {
        if (machine != null) {
            ProfileNameEditor(origin, profile, machine) { editingMachine = null }
            return@WorkSheet
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileAvatar(profile, Modifier.size(104.dp), owner ?: "You")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(enabled = store != null && !saving, onClick = {
                    try {
                        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    } catch (_: ActivityNotFoundException) {
                        error = "No photo picker is available on this phone."
                    } catch (_: SecurityException) {
                        error = "This phone blocked access to the photo picker."
                    }
                }) { Text(if (saving) "Saving…" else if (profile.photo == null) "Add photo" else "Change photo") }
                if (profile.photo != null) TextButton(enabled = !saving, onClick = { changePhoto(null) }) { Text("Remove") }
            }
            error?.let { Text(it, color = colors.error) }
            Text("Saved on this phone for ${serverName(origin) ?: "this machine"} only.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (store != null) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                    Column {
                        SettingsRow("Display name", profile.name ?: owner ?: "You", Icons.Outlined.Create) { editingMachine = false }
                        SettingsDivider()
                        SettingsRow("Machine name", profile.machine, Icons.Outlined.Home) { editingMachine = true }
                    }
                }
            } else Text("Pair a machine to edit your profile.")
            // No owner OAuth exchange in the supported host contract. Never start integration OAuth here.
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Lock, null, tint = colors.onSurfaceVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Sign in with Google", style = MaterialTheme.typography.titleMedium)
                        Text(when (home.googleOwnerAccess()) {
                            GoogleOwnerAccess.Offline -> "Reconnect to check sign-in options. You can still edit your local profile."
                            GoogleOwnerAccess.NotOffered -> "This machine uses a Nod pairing key and doesn’t offer Google sign-in."
                            GoogleOwnerAccess.RequiresClientUpdate -> "This version of Nod for Android can’t use the sign-in method this machine offers."
                        },
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun nameTitle(machine: Boolean) = if (machine) "Machine name" else "Display name"

@Composable
internal fun ProfileNameDialog(origin: String?, profile: LocalProfile, machine: Boolean, close: () -> Unit) {
    WorkSheet(nameTitle(machine), close) { ProfileNameEditor(origin, profile, machine, close) }
}

@Composable
private fun ProfileNameEditor(origin: String?, profile: LocalProfile, machine: Boolean, close: () -> Unit) {
    val store = profileStore(origin)
    val scope = rememberCoroutineScope()
    var value by rememberSaveable { mutableStateOf((if (machine) profile.alias else profile.name).orEmpty()) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val valid = value.isBlank() || profileLabel(value) != null
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        OutlinedTextField(value, { value = it; failed = false }, Modifier.fillMaxWidth(), singleLine = true,
            isError = !valid || failed || store == null, label = { Text(nameTitle(machine)) }, supportingText = {
                Text(when {
                    store == null -> "Pair a machine first."
                    failed -> "Couldn’t save. Try again."
                    !valid -> "Use a single line of up to $ProfileNameLimit characters."
                    machine -> "Only on this phone. Leave blank to use ${serverName(origin) ?: "the host name"}."
                    else -> "Leave blank to use the default name."
                })
            })
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = close, enabled = !saving) { Text("Cancel") }
            Button(enabled = valid && !saving && store != null, onClick = {
                saving = true
                scope.launch {
                    try {
                        store?.rename(machine, value)
                        close()
                    } catch (_: IOException) {
                        failed = true
                        saving = false
                    }
                }
            }) { Text("Save") }
        }
    }
}
