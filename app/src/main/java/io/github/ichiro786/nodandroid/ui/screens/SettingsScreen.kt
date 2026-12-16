package io.github.ichiro786.nodandroid.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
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
import io.github.ichiro786.nodandroid.ui.components.serverInitial
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape

/** Settings groups a server link such as `/settings/privacy` can scroll to. [item] is its LazyColumn index below. */
internal enum class SettingsSection(val item: Int, private vararg val slugs: String) {
    Phone(1, "phone", "server", "appearance", "theme", "display", "connection"),
    General(2, "general", "preferences", "regional", "region", "language", "locale", "timezone", "time-zone"),
    Nod(3, "nod"),
    Notifications(5, "notifications", "alerts"),
    Privacy(6, "privacy", "account", "data"),
    ComputerUse(7, "computer", "computer-use", "permissions"),
    Feedback(8, "feedback");

    companion object {
        fun forSlug(slug: String): SettingsSection? = entries.firstOrNull { slug.lowercase() in it.slugs }
    }
}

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
    section: SettingsSection? = null,
) {
    val list = rememberLazyListState()
    // A link to a section opens Settings already scrolled there, once.
    var shownSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    LaunchedEffect(section) {
        if (section != null && section != shownSection) {
            shownSection = section
            list.scrollToItem(section.item)
        }
    }
    var editing by remember(home.origin) { mutableStateOf(false) }
    var address by remember(home.origin) { mutableStateOf(home.origin.orEmpty()) }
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
        state = list,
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
                ) { Text(serverInitial(home.origin), style = MaterialTheme.typography.headlineSmall, color = colors.onSecondaryContainer) }
                Column(Modifier.weight(1f)) {
                    Text("Nod server", style = MaterialTheme.typography.headlineSmall)
                    Text(connection, color = if (home.online) colors.tertiary else colors.onSurfaceVariant)
                }
            }
        }
        item {
            SettingsGroup("This phone") {
                SettingsRow("Server address", home.origin.orEmpty(), Icons.Default.Lock)
                if (editing) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ServerAddress(address, !home.pairing, home.pairErrors.address) {
                            address = it
                            repository.clearPairErrors()
                        }
                        Text("Only use a trusted server. This sends your existing token to the new address.", style = MaterialTheme.typography.bodySmall)
                        Button({ repository.pair(address) }, enabled = !home.pairing && address != home.origin) {
                            Text(if (home.pairing) "Checking…" else "Check and save")
                        }
                    }
                }
                TextButton({
                    editing = !editing
                    address = home.origin.orEmpty()
                    repository.clearPairErrors()
                }, Modifier.padding(horizontal = 8.dp), enabled = !home.pairing) {
                    Text(if (editing) "Cancel" else "Change server URL")
                }
                if (home.pairErrors.token != null) {
                    PairConnectionError("The new server rejected the saved token. Disconnect and pair with its current token if you want to switch servers.")
                }
                home.pairErrors.connection?.let { PairConnectionError(it) }
                TextButton(repository::disconnect, Modifier.padding(horizontal = 8.dp), enabled = !home.pairing) {
                    Text("Disconnect", color = colors.error)
                }
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Theme", appearance.themeMode.name, Icons.Default.Settings) { choosingTheme = true }
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SwitchRow("AMOLED", "Use true black in dark mode.", appearance.amoled, onAmoledChange)
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SwitchRow(
                    "Material You",
                    if (dynamicAvailable) "Use your wallpaper colors." else "Requires Android 12 or later.",
                    dynamicAvailable && appearance.dynamicColor, onDynamicColorChange, dynamicAvailable,
                )
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Voice & audio", "Choose a voice and when Nod speaks", Icons.Default.Settings, onOpenVoice)
            }
        }
        item { GeneralPreferences(companion, home.online) }
        item {
            SettingsGroup("Nod") {
                SettingsRow("Model", modelSummary ?: "Providers, backups and scheduled work", Icons.Default.Settings, onOpenModels)
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Apps and channels", "Manage app accounts, Telegram and WhatsApp", Icons.Default.Info, onOpenApps)
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Artifacts", "Browse files Nod created", Icons.Default.Info, onOpenArtifacts)
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Spending", "Model usage and spending limits", Icons.Default.Info, onOpenSpending)
            }
        }
        item {
            SettingsGroup("Trust") {
                SettingsRow("Approval rules", "Preferences for how Nod asks", Icons.Default.Settings) { onOpenTrust(TrustSegment.Rules) }
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Memory", "Notes and sensitive details", Icons.Default.Info) { onOpenTrust(TrustSegment.Memory) }
                HorizontalDivider(color = colors.background, thickness = 2.dp)
                SettingsRow("Vault", "Login and card status", Icons.Default.Lock) { onOpenTrust(TrustSegment.Vault) }
                HorizontalDivider(color = colors.background, thickness = 2.dp)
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
        Surface(
            Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) { Column(content = content) }
    }
}

@Composable
internal fun SettingsRow(title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)? = null) {
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onClick != null) Icon(Icons.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (onClick == null) content() else Surface(onClick, color = MaterialTheme.colorScheme.surfaceContainer, content = content)
}

@Composable
internal fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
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
