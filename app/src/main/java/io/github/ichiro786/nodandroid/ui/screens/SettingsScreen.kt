package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.nodShape
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.components.NodAvatar
import io.github.ichiro786.nodandroid.ui.components.description
import io.github.ichiro786.nodandroid.data.NodState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
    onShowMessageInfoChange: (Boolean) -> Unit = {},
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
    onReconnect: () -> Unit,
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
    var choosingTheme by remember { mutableStateOf(false) }
    val api = repository.remote
    var diagnostics by remember(api) { mutableStateOf(false) }
    if (api != null && diagnostics) HostDiagnosticsSheet(api, home.traceRevision) { diagnostics = false }
    var tools by remember(api) { mutableStateOf(false) }
    var campaigns by remember(api) { mutableStateOf(false) }
    if (api != null && tools) HostTools(home, repository, api) { tools = false }
    if (api != null && campaigns) CampaignSheet(api) { campaigns = false }
    var conversation by remember(api) { mutableStateOf(false) }
    if (conversation) ConversationSheet(home, repository) { conversation = false }
    var computer by remember(api) { mutableStateOf(false) }
    if (computer && api != null) key(home.chromeRevision) { ComputerSheet(api) { computer = false } }
    var localFiles by remember(api) { mutableStateOf(false) }
    if (localFiles && api != null) LocalFilesSheet(remember(api) { io.github.ichiro786.nodandroid.data.LocalFilesRepository(api) }, home.online) { localFiles = false }
    var preview by rememberSaveable { mutableStateOf(false) }
    if (preview) AvatarPreview { preview = false }
    var quietHours by remember { mutableStateOf(false) }
    var disconnecting by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val dynamicAvailable = Build.VERSION.SDK_INT >= 31
    // Live summaries. Each row falls back to a plain description while loading, offline or on error.
    val phone = workRead(companion, home.online, keep = "phonePreferences") { companion.preferences() }
    val speech = workRead(companion, home.online, keep = "speech") { companion.speech() }
    val memory = workRead(trust, home.online, keep = "memory") { trust.memory() }
    val vault = workRead(trust, home.online, keep = "vault") { trust.vault() }
    val rules = workRead(trust, home.online, keep = "rules") { trust.preferences() }
    val spend = workRead(work, home.online, keep = "trust") { work.trust() }
    val apps = workRead(library, home.online, keep = "apps") { library.apps() }
    val config = workRead(companion, home.online, keep = "configuration") { companion.configuration() }
    val account = workRead(companion, home.online, keep = "account") { companion.account() }
    val owner = account.value?.user?.name?.trim()?.takeIf { it.isNotEmpty() }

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
                            Modifier.size(62.dp).background(colors.secondaryContainer, nodShape()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(owner?.take(1)?.uppercase() ?: serverInitial(home.origin), style = MaterialTheme.typography.headlineSmall,
                                color = colors.onSecondaryContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(owner ?: "Nod", Modifier.semantics { heading() }, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.headlineSmall)
                            Text(pairedLine(home.origin, home.connection),
                                color = if (home.online) colors.tertiary else colors.onSurfaceVariant)
                        }
                    }
                    SettingsBlock.Nod -> SettingsGroup("Nod") {
                        SettingsRow("Model", modelSummary ?: "Choose the model Nod uses", NodIcons.Spark, onOpenModels)
                        SettingsDivider()
                        SettingsRow("Apps and channels", apps.value?.let(::appsSummary)
                            ?: if (config.value?.integrationsReady == false) "App connections aren’t configured on this server"
                            else "Accounts, Telegram and WhatsApp",
                            NodIcons.Apps, onOpenApps)
                        SettingsDivider()
                        SettingsRow("Artifacts", "Browse files Nod created", NodIcons.Document, onOpenArtifacts)
                        SettingsDivider()
                        SettingsRow("Spending", spend.value?.let(::spendSummary) ?: "Model spending and limits",
                            NodIcons.Wallet, onOpenSpending)
                    }
                    SettingsBlock.Trust -> SettingsGroup("Trust") {
                        SettingsRow("Approval rules", rules.value?.let { rulesSummary(it.rules) } ?: "When Nod asks before acting",
                            Icons.Outlined.CheckCircle) { onOpenTrust(TrustSegment.Rules) }
                        SettingsDivider()
                        SettingsRow("Memory", memory.value?.let(::memorySummary) ?: "What Nod remembers about you",
                            NodIcons.Memory) { onOpenTrust(TrustSegment.Memory) }
                        SettingsDivider()
                        SettingsRow("Vault", vault.value?.let(::vaultSummary) ?: "Saved logins and cards",
                            Icons.Outlined.Lock) { onOpenTrust(TrustSegment.Vault) }
                    }
                    SettingsBlock.Phone -> SettingsGroup("This phone") {
                        SettingsRow("Notifications", phone.value?.let(::notificationSummary) ?: "Check-ins and alerts",
                            Icons.Outlined.Notifications, onOpenNotifications)
                        SettingsDivider()
                        SettingsRow("Quiet hours", (phone.value?.let(::quietSummary) ?: "Delay proactive check-ins").orOffline(home.online),
                            NodIcons.Clock, { quietHours = true }.takeIf { phone.value != null && home.online })
                        SettingsDivider()
                        SwitchRow(
                            "Dynamic color",
                            if (dynamicAvailable) "Use your wallpaper colors" else "Requires Android 12 or later",
                            dynamicAvailable && appearance.dynamicColor, onDynamicColorChange, dynamicAvailable, Icons.Outlined.Face,
                        )
                        SettingsDivider()
                        SettingsRow("Theme", appearance.themeMode.name, NodIcons.Moon) { choosingTheme = true }
                        SettingsDivider()
                        SettingsRow("Nod in motion", "Preview the nine avatar states", NodIcons.Spark) { preview = true }
                        SettingsDivider()
                        SwitchRow(
                            "Message details",
                            "Show time, model and steps under every reply",
                            appearance.showMessageInfo, onShowMessageInfoChange, icon = Icons.Outlined.Info,
                        )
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
                            NodIcons.Speak, onOpenVoice)
                    }
                    SettingsBlock.Skills -> SettingsGroup(null) {
                        SettingsRow("Skills", memory.value?.let(::skillsSummary) ?: "Learned and added skills",
                            Icons.Outlined.Build, onOpenSkills)
                    }
                    SettingsBlock.ComputerUse -> SettingsGroup(null) {
                        SettingsRow("Computer use", "Apps, permissions, keep-out list and Chrome",
                            Icons.Outlined.AccountBox, { computer = true }.takeIf { api != null })
                        SettingsRow("Files on your computer", "Access to local files and folders kept out",
                            NodIcons.Document, { localFiles = true }.takeIf { api != null })
                    }
                    SettingsBlock.Privacy -> PrivacyPreferences(companion, home.online, account)
                    SettingsBlock.Server -> SettingsGroup("Server") {
                        SettingsRow("Conversation", "Stop work, restart context or reset", NodIcons.Document, { conversation = true })
                        SettingsDivider()
                        SettingsRow("Host controls", "Check available features and permissions", Icons.Outlined.Lock, { tools = true })
                        SettingsDivider()
                        config.value?.let { cfg ->
                            val modelStatus = when {
                                cfg.modelChecking -> "Checking model"
                                cfg.modelReconnect -> "Model reconnect required"
                                cfg.llmReady -> "${cfg.model} ready"
                                else -> "No model configured"
                            }
                            val appsStatus = if (cfg.integrationsReady) "Apps ready" else "Apps not configured"
                            SettingsRow("Server status", "$modelStatus · $appsStatus", Icons.Outlined.Info)
                            SettingsDivider()
                        }
                        SettingsRow("Server address", home.origin.orEmpty(), Icons.Outlined.Home, {
                            repository.clearPairErrors()
                            onReconnect()
                        }.takeIf { !home.pairing })
                        SettingsDivider()
                        SettingsRowLayout("Disconnect", "Forget this server on this phone", Icons.AutoMirrored.Outlined.ExitToApp,
                            { disconnecting = true }.takeIf { !home.pairing }, danger = true)
                    }
                    SettingsBlock.Feedback -> SettingsGroup(null) {
                        SettingsRow("Host diagnostics", "Health, configuration and turn traces", Icons.Outlined.Build, { diagnostics = true })
                        SettingsDivider()
                        SettingsRow("Welcome and surveys", "Optional profile, suggestions and updates", Icons.Outlined.Info, { campaigns = true })
                        SettingsDivider()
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
            "This phone forgets the server address and token. You’ll need to pair again. If remote alerts are on, revoke them in Host controls first to confirm removal.",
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

/** Says why a row can't be changed right now, instead of only dropping its arrow. */
internal fun String.orOffline(online: Boolean) = if (online) this else "$this · change it when Nod is connected"

/** A row that opens something when [onClick] is set (chevron, ripple). Without it the row is information, so it reads at full strength. */
@Composable
internal fun SettingsRow(title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)? = null) =
    SettingsRowLayout(title, detail, icon, onClick, danger = false)

@Composable
private fun SettingsRowLayout(
    title: String, detail: String, icon: ImageVector, onClick: (() -> Unit)?, danger: Boolean,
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
                else -> colors.onSurfaceVariant
            })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = when {
                    danger -> colors.error
                    else -> colors.onSurface
                })
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            if (!static) {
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
private fun AvatarPreview(close: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(NodState.Thinking) }
    var play by remember { mutableIntStateOf(0) }
    WorkSheet("Nod in motion", close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            key(play) { NodAvatar(selected, Modifier.size(128.dp)) }
            Text("Nod changes with your conversation. Tap a state to replay it.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NodState.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { state ->
                            val active = state == selected
                            Surface(selected = active, onClick = { if (active) play++ else selected = state },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = if (active) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.medium,
                                color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(state.description.replaceFirstChar { it.uppercase() }, Modifier.padding(4.dp),
                                        style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
            TextButton(close) { Text("Done previewing") }
        }
    }
}
