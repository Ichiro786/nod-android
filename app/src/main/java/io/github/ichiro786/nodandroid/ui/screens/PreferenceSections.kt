package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.*

@Composable
internal fun GeneralPreferences(repository: CompanionRepository, online: Boolean, read: WorkRead<PhonePreferences>) {
    val action = rememberWorkAction()
    var editor by remember { mutableStateOf<String?>(null) }
    val saved = read.value
    fun save(patch: JsonObject) = action.perform("Couldn’t save this preference.") {
        read.value = repository.updatePreferences(patch)
        editor = null
    }
    SettingsGroup("Server general") {
        WorkError(action.error)
        WorkError("Couldn’t load regional preferences.".takeIf { read.error }) { read.retry++ }
        if (saved == null && !read.error) WorkLoading()
        if (saved != null) {
            val canEdit = online && !action.busy && !read.error
            SettingsRow("Region", (saved.locale ?: "Automatic").orOffline(online), io.github.ichiro786.nodandroid.ui.components.NodIcons.Globe, { editor = "Region" }.takeIf { canEdit })
            SettingsRow("Clock", (clocks[saved.hourCycle] ?: saved.hourCycle).orOffline(online), io.github.ichiro786.nodandroid.ui.components.NodIcons.Clock, { editor = "Clock" }.takeIf { canEdit })
            SettingsRow("Time zone", (saved.timeZone ?: "Automatic · UTC for quiet hours").orOffline(online), io.github.ichiro786.nodandroid.ui.components.NodIcons.Globe,
                { editor = "Time zone" }.takeIf { canEdit })
        }
    }
    editor?.let { field ->
        if (saved == null) return@let
        WorkSheet(field, { if (!action.busy) editor = null }) {
            WorkError(action.error)
            when (field) {
                "Clock" -> clocks.forEach { (value, label) ->
                    FilledTonalButton({ save(buildJsonObject { put("hourCycle", value) }) }, enabled = online && !action.busy,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (value == saved.hourCycle) "$label · selected" else label)
                    }
                }
                else -> {
                    val region = field == "Region"
                    var draft by remember { mutableStateOf((if (region) saved.locale else saved.timeZone).orEmpty()) }
                    val value = draft.trim()
                    val valid = value.isEmpty() || if (region) {
                        value.length <= 35 && Locale.forLanguageTag(value).language.isNotBlank() &&
                            value.matches(Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*"))
                    } else value in ZoneId.getAvailableZoneIds() || value == "UTC"
                    WorkField(draft, { if (repository.safeInput(it)) draft = it.take(80) },
                        if (region) "Locale, e.g. en-GB" else "IANA time zone, e.g. Europe/London")
                    Text("Leave blank for Automatic.", style = MaterialTheme.typography.bodyMedium)
                    Button({ save(buildJsonObject { put(if (region) "locale" else "timeZone", value.ifBlank { null }) }) },
                        Modifier.fillMaxWidth(), enabled = online && valid && !action.busy) { Text("Save") }
                }
            }
        }
    }
}

private val clocks = mapOf("auto" to "Automatic", "h12" to "12-hour", "h23" to "24-hour")

@Composable
internal fun NotificationPreferences(repository: CompanionRepository, online: Boolean, openAlerts: (() -> Unit)? = null) {
    val read = workRead(repository, online) { repository.preferences() }
    val action = rememberWorkAction()
    val saved = read.value
    var editor by remember { mutableStateOf<String?>(null) }
    fun save(patch: JsonObject) = action.perform("Couldn’t save notification preferences.") {
        read.value = repository.updatePreferences(patch)
        editor = null
    }
    SettingsGroup("Notifications") {
        AlertOptions()
        SettingsRow("Telegram", "Alternative delivery for time-sensitive alerts.",
            Icons.Default.Info, openAlerts)
        WorkError(action.error)
        WorkError("Couldn’t load notification preferences.".takeIf { read.error }) { read.retry++ }
        if (saved == null && !read.error) WorkLoading()
        if (saved != null) {
            val canEdit = online && !action.busy && !read.error
            SwitchRow("Automatic preparation", "Nod can prepare work before you ask.", !saved.proactivePaused,
                { enabled -> save(buildJsonObject { put("proactivePaused", !enabled) }) }, canEdit)
            SwitchRow("Quiet hours", "Delay proactive check-ins during these hours.", saved.quietHoursEnabled,
                { enabled -> save(buildJsonObject { put("quietHoursEnabled", enabled) }) }, canEdit)
            SettingsRow("Quiet hours schedule", "${saved.quietStart}–${saved.quietEnd} · ${saved.timeZone ?: "UTC"}",
                Icons.Default.Settings, { editor = "Quiet hours schedule" }.takeIf { canEdit })
            SettingsRow("Notification instructions", if (saved.notificationRule.isBlank()) "Choose what Nod should bring to you." else "Custom instructions",
                Icons.Default.Settings, { editor = "Notification instructions" }.takeIf { canEdit })
        }
    }
    editor?.let { field ->
        if (saved == null) return@let
        WorkSheet(field, { if (!action.busy) editor = null }) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkError(action.error)
                if (field == "Quiet hours schedule") {
                    var start by remember { mutableStateOf(saved.quietStart) }
                    var end by remember { mutableStateOf(saved.quietEnd) }
                    val patch = quietHoursPatch(start, end)
                    WorkActions {
                        QuietTime("From", start) { start = it }
                        QuietTime("Until", end) { end = it }
                    }
                    if (patch != null && end < start) Text("Ends the next day")
                    Text(saved.timeZone?.takeIf { it.isNotBlank() } ?: "No time zone set. Using UTC.")
                    if (patch == null) Text("Enter two times in 24-hour format.")
                    if (patch != null && start == end) Text("Matching times leave no quiet period.")
                    Button({ patch?.let(::save) }, Modifier.fillMaxWidth(), enabled = online && patch != null && !action.busy) { Text("Save") }
                } else {
                    var value by remember { mutableStateOf(saved.notificationRule) }
                    WorkField(value, { if (repository.safeInput(it)) value = it.take(4000) },
                        "What should Nod notify you about?", singleLine = false)
                    Button({ save(buildJsonObject { put("notificationRule", value) }) }, Modifier.fillMaxWidth(),
                        enabled = online && !action.busy) { Text("Save") }
                }
            }
        }
    }
}

@Composable
internal fun PrivacyPreferences(repository: CompanionRepository, online: Boolean, read: WorkRead<OwnerSession>) {
    val action = rememberWorkAction()
    var privacy by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(false) }
    var retention by remember { mutableStateOf(false) }
    var shorten by remember { mutableStateOf<Int?>(null) }
    fun save(field: String, value: JsonPrimitive) = action.perform("Couldn’t update this account setting.") {
        read.value = repository.updateAccount(field, value)
        theme = false
        retention = false
    }
    SettingsGroup("Privacy & data") {
        WorkError(action.error)
        WorkError("Couldn’t load account preferences.".takeIf { read.error }) { read.retry++ }
        if (read.value == null && !read.error) WorkLoading()
        read.value?.let { account ->
            val canEdit = online && !read.error && !action.busy
            SwitchRow("Share usage data", "Share product usage with Nod.", account.settings.usageData,
                { save("usageData", JsonPrimitive(it)) }, canEdit)
            if (account.capabilities.traces || account.settings.traces) {
                SwitchRow("Share conversation traces", "Allow Nod to use conversation traces for debugging.",
                    account.settings.traces, { save("traces", JsonPrimitive(it)) },
                    canEdit && (account.capabilities.traces || account.settings.traces))
            }
            SettingsRow("Privacy policy", "Read Nod’s data-sharing policy", Icons.Default.Info) {
                privacy = true
            }
            // Only servers from v0.11.4 on report this setting, so older ones don't show it.
            account.settings.toolOutputRetentionDays?.let { days ->
                SettingsRow("Delete saved tool outputs", (outputRetention[days] ?: "After $days days").orOffline(online),
                    io.github.ichiro786.nodandroid.ui.components.NodIcons.Clock, { retention = true }.takeIf { canEdit })
            }
            Text("Manage local files under Computer use. Remove all account data on the computer that runs Nod.", Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
    read.value?.let { account ->
        Spacer(Modifier.height(24.dp))
        SettingsGroup("Other Nod clients") {
            SettingsRow("Nod account theme", account.settings.theme.replaceFirstChar { it.uppercase() }, Icons.Default.Settings,
                { theme = true }.takeIf { online && !read.error && !action.busy })
        }
    }
    if (privacy) WorkSheet("Privacy notice", { privacy = false }) {
        val notice = workRead(repository, online) { repository.privacy() }
        WorkError("Couldn’t load the privacy notice.".takeIf { notice.error }) { notice.retry++ }
        if (notice.value == null && !notice.error) WorkLoading()
        Column(Modifier.verticalScroll(rememberScrollState())) {
            notice.value?.let { Text(it.content ?: "This server has no published privacy notice.") }
            FilledTonalButton({ privacy = false }) { Text("Close") }
        }
    }
    if (retention) WorkSheet("Delete saved tool outputs", { if (!action.busy) retention = false }) {
        WorkError(action.error)
        Text("Nod can permanently delete saved tool outputs older than this. Conversations and memory stay.")
        val saved = read.value?.settings?.toolOutputRetentionDays
        outputRetention.forEach { (days, label) ->
            FilledTonalButton({ if (days == 0) save("toolOutputRetentionDays", JsonPrimitive(0)) else shorten = days },
                Modifier.fillMaxWidth(), enabled = online && !action.busy && days != saved) {
                Text(if (days == saved) "$label · selected" else label)
            }
        }
    }
    shorten?.let { days ->
        TrustConfirm("Delete outputs older than $days days?",
            "Outputs that are already older are deleted right away. This can’t be undone.", "Delete", { shorten = null }) {
            shorten = null
            save("toolOutputRetentionDays", JsonPrimitive(days))
        }
    }
    if (theme) WorkSheet("Nod account theme", { if (!action.busy) theme = false }) {
        WorkError(action.error)
        Text("This theme applies to Nod’s web and desktop clients.")
        listOf("system", "light", "dark").forEach { mode ->
            FilledTonalButton({ save("theme", JsonPrimitive(mode)) }, Modifier.fillMaxWidth(), enabled = online && !action.busy) {
                val label = mode.replaceFirstChar { it.uppercase() }
                Text(if (read.value?.settings?.theme == mode) "$label · selected" else label)
            }
        }
    }
}


@Composable
internal fun NotificationsScreen(repository: CompanionRepository, online: Boolean, padding: PaddingValues, openAlerts: () -> Unit) {
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding) {
        item { NotificationPreferences(repository, online, openAlerts) }
    }
}
@Composable
internal fun QuietHoursSheet(
    repository: CompanionRepository, saved: PhonePreferences, online: Boolean,
    updated: (PhonePreferences) -> Unit, close: () -> Unit,
) {
    val action = rememberWorkAction()
    var enabled by remember { mutableStateOf(saved.quietHoursEnabled) }
    var start by remember { mutableStateOf(saved.quietStart) }
    var end by remember { mutableStateOf(saved.quietEnd) }
    val times = quietHoursPatch(start, end)
    // Turning quiet hours off never needs valid times; turning them on does.
    val body = when {
        times != null -> JsonObject(times + ("quietHoursEnabled" to JsonPrimitive(enabled)))
        !enabled -> buildJsonObject { put("quietHoursEnabled", false) }
        else -> null
    }
    WorkSheet("Quiet hours", { if (!action.busy) close() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkError(action.error)
            SwitchRow("Quiet hours", "Delay proactive check-ins during these hours.", enabled, { enabled = it }, !action.busy)
            WorkField(start, { if (repository.safeInput(it)) start = it.take(5) }, "From (HH:mm)", enabled && !action.busy)
            WorkField(end, { if (repository.safeInput(it)) end = it.take(5) }, "Until (HH:mm)", enabled && !action.busy)
            if (enabled && times == null) Text("Enter two times in 24-hour format.")
            if (enabled && times != null && start == end) Text("Matching times leave no quiet period.")
            Text("Times are in ${saved.timeZone ?: "UTC"}. Change the time zone under General.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({
                body?.let { patch ->
                    action.perform("Couldn’t save quiet hours.") {
                        updated(repository.updatePreferences(patch))
                        close()
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = online && body != null && !action.busy) { Text("Save") }
        }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.background, thickness = 2.dp)
}
