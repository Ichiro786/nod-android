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
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.CompanionRepository
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.LibraryRepository
import io.github.ichiro786.nodandroid.data.NodRepository
import io.github.ichiro786.nodandroid.data.TrustRepository
import io.github.ichiro786.nodandroid.data.WorkRepository
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.ui.components.pairedLine
import io.github.ichiro786.nodandroid.ui.components.serverInitial
import io.github.ichiro786.nodandroid.ui.components.serverName
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape

/** Chip on rows whose setting exists only in Nod on the computer. */
internal const val ComputerOnlyChip = "Computer only"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsScreen(
    home: Home,
    repository: NodRepository,
    companion: CompanionRepository,
    trust: TrustRepository,
    work: WorkRepository,
    library: LibraryRepository,
    appearance: Appearance,
    padding: PaddingValues,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    modelSummary: String?,
    onOpenModels: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSpending: () -> Unit,
    onOpenTrust: (TrustSegment) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenSkills: () -> Unit,
    onFeedback: () -> Unit,
    onOpenArtifacts: () -> Unit,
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
    if (editing) AddressDialog(home, repository) { editing = false }
    var choosingTheme by remember { mutableStateOf(false) }
    var quietHours by remember { mutableStateOf(false) }
    var disconnecting by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val dynamicAvailable = Build.VERSION.SDK_INT >= 31
    // Live summaries. Each row falls back to a plain description while loading, offline or on error.
    val phone = workRead(companion, home.online) { companion.preferences() }
    val speech = workRead(companion, home.online) { companion.speech() }
    val memory = workRead(trust, home.online) { trust.memory() }
    val vault = workRead(trust, home.online) { trust.vault() }
    val rules = workRead(trust, home.online) { trust.preferences() }
    val spend = workRead(work, home.online) { work.trust() }
    val apps = workRead(library, home.online) { library.apps() }

    LazyColumn(
        state = list,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // One item per block, in order, so SettingsSection.item always points at its own group.
        SettingsBlock.entries.forEach { block ->
            item(key = block.name) {
                when (block) {
                    SettingsBlock.Header -> Row(
                        Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(62.dp).background(colors.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(serverInitial(home.origin), style = MaterialTheme.typography.headlineSmall,
                                color = colors.onSecondaryContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Nod", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                            Text(pairedLine(home.origin, home.connection),
                                color = if (home.online) colors.tertiary else colors.onSurfaceVariant)
                        }
                    }
                    SettingsBlock.Nod -> SettingsGroup("Nod") {
                        SettingsRow("Model", modelSummary ?: "Choose the model Nod uses", Icons.Outlined.Star, onOpenModels)
                        SettingsDivider()
                        SettingsRow("Apps and channels", apps.value?.let(::appsSummary) ?: "Accounts, Telegram and WhatsApp",
                            Icons.Outlined.Share, onOpenApps)
                        SettingsDivider()
                        SettingsRow("Artifacts", "Browse files Nod created", Icons.Outlined.Info, onOpenArtifacts)
                        SettingsDivider()
                        SettingsRow("Spending", spend.value?.let(::spendSummary) ?: "Model spending and limits",
                            Icons.Outlined.ShoppingCart, onOpenSpending)
                    }
                    SettingsBlock.Trust -> SettingsGroup("Trust") {
                        SettingsRow("Approval rules", rules.value?.let { rulesSummary(it.rules) } ?: "When Nod asks before acting",
                            Icons.Outlined.CheckCircle) { onOpenTrust(TrustSegment.Rules) }
                        SettingsDivider()
                        SettingsRow("Memory", memory.value?.let(::memorySummary) ?: "What Nod remembers about you",
                            Icons.Outlined.Create) { onOpenTrust(TrustSegment.Memory) }
                        SettingsDivider()
                        SettingsRow("Vault", vault.value?.let(::vaultSummary) ?: "Saved logins and cards",
                            Icons.Outlined.Lock) { onOpenTrust(TrustSegment.Vault) }
                    }
                    SettingsBlock.Phone -> SettingsGroup("This phone") {
                        SettingsRow("Notifications", phone.value?.let(::notificationSummary) ?: "Check-ins and alerts",
                            Icons.Outlined.Notifications, onOpenNotifications)
                        SettingsDivider()
                        SettingsRow("Quiet hours", phone.value?.let(::quietSummary) ?: "Delay proactive check-ins",
                            Icons.Outlined.DateRange, { quietHours = true }.takeIf { phone.value != null && home.online })
                        SettingsDivider()
                        SwitchRow(
                            "Dynamic color",
                            if (dynamicAvailable) "Use your wallpaper colors" else "Requires Android 12 or later",
                            dynamicAvailable && appearance.dynamicColor, onDynamicColorChange, dynamicAvailable, Icons.Outlined.Face,
                        )
                        SettingsDivider()
                        SettingsRow("Theme", appearance.themeMode.name, Icons.Outlined.Refresh) { choosingTheme = true }
                        SettingsDivider()
                        SwitchRow("AMOLED", "True black in dark mode", appearance.amoled, onAmoledChange, icon = Icons.Outlined.Phone)
                    }
                    SettingsBlock.More -> Text(
                        "More", Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant,
                    )
                    SettingsBlock.General -> GeneralPreferences(companion, home.online, phone)
                    SettingsBlock.Voice -> SettingsGroup(null) {
                        SettingsRow("Voice & audio", speech.value?.let(::voiceSummary) ?: "Voice messages and spoken replies",
                            Icons.Outlined.PlayArrow, onOpenVoice)
                    }
                    SettingsBlock.Skills -> SettingsGroup(null) {
                        SettingsRow("Skills", memory.value?.let(::skillsSummary) ?: "Learned and added skills",
                            Icons.Outlined.Build, onOpenSkills)
                    }
                    SettingsBlock.ComputerUse -> SettingsGroup(null) {
                        SettingsInfoRow("Computer use", "App access, permissions and keep-out list", Icons.Outlined.AccountBox,
                            ComputerOnlyChip)
                    }
                    SettingsBlock.Privacy -> PrivacyPreferences(companion, home.online)
                    SettingsBlock.Server -> SettingsGroup("Server") {
                        SettingsRow("Server address", home.origin.orEmpty(), Icons.Outlined.Home, {
                            repository.clearPairErrors()
                            editing = true
                        }.takeIf { !home.pairing })
                        SettingsDivider()
                        SettingsRowLayout("Disconnect", "Forget this server on this phone", Icons.AutoMirrored.Outlined.ExitToApp,
                            { disconnecting = true }.takeIf { !home.pairing }, chip = null, danger = true)
                    }
                    SettingsBlock.Feedback -> SettingsGroup(null) {
                        SettingsRow("Feedback", "Report a problem or suggest an idea", Icons.Outlined.Email, onFeedback)
                    }
                }
            }
        }
    }

    if (quietHours) phone.value?.let { saved ->
        QuietHoursSheet(companion, saved, home.online, { phone.value = it }) { quietHours = false }
    }
    if (disconnecting) {
        TrustConfirm(
            "Disconnect from ${serverName(home.origin) ?: "this server"}?",
            "This phone forgets the server address and token. You’ll need to pair again to use Nod here.",
            "Disconnect", { disconnecting = false },
        ) {
            disconnecting = false
            repository.disconnect()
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

/** A titled card of rows. A null [title] gives a single untitled card, used for one-row More entries. */
@Composable
internal fun SettingsGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(
            title, Modifier.padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        )
        Surface(
            Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) { Column(content = content) }
    }
}

/** A row that opens something when [onClick] is set (chevron, ripple), otherwise a visibly static row. */
@Composable
internal fun SettingsRow(title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)? = null) =
    SettingsRowLayout(title, detail, icon, onClick, chip = null, danger = false)

/** A static row for something this phone can't change, labelled with [chip] such as [ComputerOnlyChip]. */
@Composable
internal fun SettingsInfoRow(title: String, detail: String, icon: ImageVector, chip: String? = null) =
    SettingsRowLayout(title, detail, icon, onClick = null, chip = chip, danger = false)

/**
 * Interactive rows get a chevron and ripple. Static rows get no chevron, no ripple, a muted title and icon,
 * and an optional [chip] instead.
 */
@Composable
private fun SettingsRowLayout(
    title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)?, chip: String?, danger: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val static = onClick == null
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(22.dp), tint = when {
                danger -> colors.error
                static -> colors.outline
                else -> colors.onSurfaceVariant
            })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = when {
                    danger -> colors.error
                    static -> colors.onSurfaceVariant
                    else -> colors.onSurface
                })
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            if (chip != null) {
                Surface(shape = MaterialTheme.shapes.medium, color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer) {
                    Text(chip, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                }
            } else if (!static) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
            }
        }
    }
    if (onClick == null) {
        Box(Modifier.semantics(mergeDescendants = true) {}) { content() }
    } else {
        Surface(onClick, color = colors.surfaceContainer, content = content)
    }
}

@Composable
internal fun SwitchRow(
    title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
