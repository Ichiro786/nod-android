package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.ui.draw.clip
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.NodRepository
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsScreen(
    home: Home,
    repository: NodRepository,
    companion: io.github.ichiro786.nodandroid.data.CompanionRepository,
    appearance: Appearance,
    padding: PaddingValues,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    modelSummary: String?,
    onOpenModels: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenVoice: () -> Unit,
    onFeedback: () -> Unit,
    onOpenArtifacts: () -> Unit,
    onOpenSpending: () -> Unit,
    onOpenTrust: (TrustSegment) -> Unit,
    onOpenSkills: () -> Unit,
) {
    var editing by remember(repository.work) { mutableStateOf(false) }
    if (editing) AddressDialog(home, repository) { editing = false }
    var choosingTheme by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val dynamicAvailable = Build.VERSION.SDK_INT >= 31
    val connection = when (home.connection) {
        Connection.Connected -> "Connected"
        Connection.Checking -> "Checking connection…"
        Connection.Unauthorized -> "Token rejected"
        else -> "Offline"
    }

    LazyColumn(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(
                Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(62.dp).background(colors.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) { Text("N", style = MaterialTheme.typography.headlineSmall, color = colors.onSecondaryContainer) }
                Column(Modifier.weight(1f)) {
                    Text("Nod server", style = MaterialTheme.typography.headlineSmall)
                    Text(connection, color = if (home.online) colors.tertiary else colors.onSurfaceVariant)
                }
            }
        }
        item {
            SettingsGroup("Server") {
                SettingsRow("Server address", home.origin.orEmpty(), Icons.Default.Lock)
                FilledTonalButton({
                    repository.clearPairErrors()
                    editing = true
                }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), enabled = !home.pairing) {
                    Text("Change server URL")
                }
            }
        }
        item {
            SettingsGroup("Appearance") {
                SettingsRow("Theme", appearance.themeMode.name, Icons.Default.Settings) { choosingTheme = true }
                SwitchRow("AMOLED", "Use true black in dark mode.", appearance.amoled, onAmoledChange)
                SwitchRow(
                    "Material You",
                    if (dynamicAvailable) "Use your wallpaper colors." else "Requires Android 12 or later.",
                    dynamicAvailable && appearance.dynamicColor, onDynamicColorChange, dynamicAvailable,
                )
                SettingsRow("Voice & audio", "Choose a voice and when Nod speaks", Icons.Default.Settings, onOpenVoice)
            }
        }
        item { GeneralPreferences(companion, home.online) }
        item {
            SettingsGroup("Nod") {
                SettingsRow("Model", modelSummary ?: "Providers, backups and scheduled work", Icons.Default.Settings, onOpenModels)
                SettingsRow("Apps and channels", "Manage app accounts, Telegram and WhatsApp", Icons.Default.Info, onOpenApps)
                SettingsRow("Artifacts", "Browse files Nod created", Icons.Default.Info, onOpenArtifacts)
                SettingsRow("Spending", "Model usage and spending limits", Icons.Default.Info, onOpenSpending)
            }
        }
        item {
            SettingsGroup("Trust") {
                SettingsRow("Approval rules", "Preferences for how Nod asks", Icons.Default.Settings) { onOpenTrust(TrustSegment.Rules) }
                SettingsRow("Memory", "Notes and sensitive details", Icons.Default.Info) { onOpenTrust(TrustSegment.Memory) }
                SettingsRow("Vault", "Login and card status", Icons.Default.Lock) { onOpenTrust(TrustSegment.Vault) }
                SettingsRow("Skills", "Learned and added skills", Icons.Default.Info, onOpenSkills)
            }
        }
        item { NotificationPreferences(companion, home.online, onOpenAlerts) }
        item { PrivacyPreferences(companion, home.online) }
        item {
            SettingsGroup("Computer use") {
                SettingsRow("App access, permissions and keep-out list", "Computer only", Icons.Default.Lock)
            }
        }
        item {
            SettingsGroup("Feedback") {
                SettingsRow("Send feedback", "Report a problem or suggest an improvement", Icons.Default.Info, onFeedback)
            }
        }
        item {
            OutlinedButton(repository::disconnect, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = !home.pairing) { Text("Disconnect", color = colors.error) }
        }
    }

    if (choosingTheme) {
        ModalBottomSheet(
            onDismissRequest = { choosingTheme = false },
            shape = NodSheetShape,
            containerColor = colors.surfaceContainer,
        ) {
            Column(Modifier.padding(horizontal = 24.dp).selectableGroup()) {
                Text("Theme", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                ThemeMode.entries.forEach { mode ->
                    val selected = appearance.themeMode == mode
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = selected, role = Role.RadioButton) {
                                onThemeModeChange(mode)
                                choosingTheme = false
                            },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(mode.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                TextButton({ choosingTheme = false }) { Text("Close") }
            }
        }
    }
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, Modifier.padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        )
        GroupedSection(content)
    }
}

@Composable
internal fun SettingsRow(title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)? = null) {
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkBadge(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onClick != null) Icon(Icons.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick == null) Surface(shape = innerShape, color = color, content = content)
    else Surface(onClick, shape = innerShape, color = color, content = content)
}

@Composable
internal fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clip(innerShape).background(MaterialTheme.colorScheme.surfaceContainer)
            .heightIn(min = 72.dp).toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
internal fun AddressDialog(home: Home, repository: NodRepository, dismiss: () -> Unit) {
    var address by remember { mutableStateOf(home.origin.orEmpty()) }
    var token by remember { mutableStateOf("") }
    AlertDialog(
        properties = androidx.compose.ui.window.DialogProperties(
            securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn,
        ),
        onDismissRequest = { if (!home.pairing) dismiss() },
        title = { Text("Change address") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ServerAddress(address, !home.pairing, home.pairErrors.address) {
                    address = it
                    token = ""
                    repository.clearPairErrors()
                }
                Text("Enter the token for the new server. Your current pairing stays until the check passes.")
                OutlinedTextField(token, { token = it; repository.clearPairErrors() },
                    enabled = !home.pairing, singleLine = true, label = { Text("Server token") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                (home.pairErrors.token ?: home.pairErrors.connection)?.let { PairConnectionError(it) }
            }
        },
        confirmButton = {
            TextButton({ repository.pair(address, token) },
                enabled = !home.pairing && token.isNotBlank() && address.isNotBlank()) {
                Text(if (home.pairing) "Checking…" else "Check and save")
            }
        },
        dismissButton = { TextButton(dismiss, enabled = !home.pairing) { Text("Cancel") } },
    )
}
