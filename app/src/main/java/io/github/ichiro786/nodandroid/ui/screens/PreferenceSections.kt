package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.*

/** Region, clock and time zone. [read] is shared with Settings, which also summarises quiet hours from it. */
@Composable
internal fun GeneralPreferences(repository: CompanionRepository, online: Boolean, read: WorkRead<PhonePreferences>) {
    val action = rememberWorkAction()
    var editor by remember { mutableStateOf<String?>(null) }
    val saved = read.value
    fun save(patch: JsonObject) = action.perform("Couldn’t save this preference.") {
        read.value = repository.updatePreferences(patch)
        editor = null
    }
    SettingsGroup("General") {
        WorkError(action.error)
        WorkError("Couldn’t load regional preferences.".takeIf { read.error }) { read.retry++ }
        if (saved == null && !read.error) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (saved != null) {
            val canEdit = online && !action.busy && !read.error
            SettingsRow("Region", saved.locale ?: "Automatic", Icons.Outlined.Place, { editor = "Region" }.takeIf { canEdit })
            SettingsDivider()
            SettingsRow("Clock", clocks[saved.hourCycle] ?: saved.hourCycle, Icons.Outlined.DateRange,
                { editor = "Clock" }.takeIf { canEdit })
            SettingsDivider()
            SettingsRow("Time zone", saved.timeZone ?: "Automatic · UTC for quiet hours", Icons.Outlined.LocationOn,
                { editor = "Time zone" }.takeIf { canEdit })
        }
    }
    editor?.let { field ->
        if (saved == null) return@let
        WorkSheet(field, { if (!action.busy) editor = null }) {
            WorkError(action.error)
            when (field) {
                "Clock" -> clocks.forEach { (value, label) ->
                    TextButton({ save(buildJsonObject { put("hourCycle", value) }) }, enabled = online && !action.busy,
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

/** The Notifications page Settings pushes, under the Settings header. */
@Composable
internal fun NotificationsScreen(repository: CompanionRepository, online: Boolean, padding: PaddingValues, openAlerts: () -> Unit) {
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding) {
        item { NotificationPreferences(repository, online, openAlerts) }
    }
}

/** Alerts, automatic preparation, quiet hours and notification instructions. */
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
    SettingsGroup("Check-ins") {
        SettingsRow("Phone alerts", "Check-ins appear in Chat while connected. Use Telegram for alerts while this app is closed.",
            Icons.Outlined.Notifications, openAlerts)
        SettingsDivider()
        WorkError(action.error)
        WorkError("Couldn’t load notification preferences.".takeIf { read.error }) { read.retry++ }
        if (saved == null && !read.error) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (saved != null) {
            val canEdit = online && !action.busy && !read.error
            SwitchRow("Automatic preparation", "Nod can prepare work before you ask.", !saved.proactivePaused,
                { enabled -> save(buildJsonObject { put("proactivePaused", !enabled) }) }, canEdit)
            SettingsDivider()
            SwitchRow("Quiet hours", "Delay proactive check-ins during these hours.", saved.quietHoursEnabled,
                { enabled -> save(buildJsonObject { put("quietHoursEnabled", enabled) }) }, canEdit)
            SettingsDivider()
            SettingsRow("Quiet hours schedule", "${saved.quietStart}–${saved.quietEnd} · ${saved.timeZone ?: "UTC"}",
                Icons.Outlined.DateRange, { editor = "Quiet hours schedule" }.takeIf { canEdit })
            SettingsDivider()
            SettingsRow("Notification instructions", if (saved.notificationRule.isBlank()) "Choose what Nod should bring to you." else "Custom instructions",
                Icons.Outlined.Create, { editor = "Notification instructions" }.takeIf { canEdit })
        }
    }
    val current = saved ?: return
    when (editor) {
        "Quiet hours schedule" -> QuietHoursSheet(repository, current, online, { read.value = it }) { editor = null }
        "Notification instructions" -> WorkSheet("Notification instructions", { if (!action.busy) editor = null }) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkError(action.error)
                var value by remember { mutableStateOf(current.notificationRule) }
                WorkField(value, { if (repository.safeInput(it)) value = it.take(4000) },
                    "What should Nod notify you about?", singleLine = false)
                Button({ save(buildJsonObject { put("notificationRule", value) }) }, Modifier.fillMaxWidth(),
                    enabled = online && !action.busy) { Text("Save") }
            }
        }
    }
}

/** Quiet hours on and off plus its times, saved together. Used by Settings and the Notifications page. */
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
internal fun PrivacyPreferences(repository: CompanionRepository, online: Boolean) {
    val read = workRead(repository, online) { repository.account() }
    val action = rememberWorkAction()
    var privacy by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(false) }
    fun save(field: String, value: JsonPrimitive) = action.perform("Couldn’t update this account setting.") {
        read.value = repository.updateAccount(field, value)
        theme = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsGroup("Privacy & data") {
            WorkError(action.error)
            WorkError("Couldn’t load account preferences.".takeIf { read.error }) { read.retry++ }
            if (read.value == null && !read.error) LinearProgressIndicator(Modifier.fillMaxWidth())
            read.value?.let { account ->
                val canEdit = online && !read.error && !action.busy
                SwitchRow("Share usage data", "Share product usage with Nod.", account.settings.usageData,
                    { save("usageData", JsonPrimitive(it)) }, canEdit)
                SettingsDivider()
                if (account.capabilities.traces || account.settings.traces) {
                    SwitchRow("Share conversation traces", "Allow Nod to use conversation traces for debugging.",
                        account.settings.traces, { save("traces", JsonPrimitive(it)) },
                        canEdit && (account.capabilities.traces || account.settings.traces))
                    SettingsDivider()
                }
                SettingsRow("Privacy policy", "Read Nod’s data-sharing policy", Icons.Outlined.Info) {
                    privacy = true
                }
                SettingsDivider()
                SettingsInfoRow("Local files and remove all data", "", Icons.Outlined.Delete, ComputerOnlyChip)
            }
        }
        read.value?.let { account ->
            SettingsGroup("Other Nod clients") {
                SettingsRow("Nod account theme", account.settings.theme.replaceFirstChar { it.uppercase() }, Icons.Outlined.Refresh,
                    { theme = true }.takeIf { online && !read.error && !action.busy })
            }
        }
    }
    if (privacy) WorkSheet("Privacy notice", { privacy = false }) {
        val notice = workRead(repository, online) { repository.privacy() }
        WorkError("Couldn’t load the privacy notice.".takeIf { notice.error }) { notice.retry++ }
        if (notice.value == null && !notice.error) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.verticalScroll(rememberScrollState())) {
            notice.value?.let { Text(it.content ?: "This server has no published privacy notice.") }
            TextButton({ privacy = false }) { Text("Close") }
        }
    }
    if (theme) WorkSheet("Nod account theme", { if (!action.busy) theme = false }) {
        WorkError(action.error)
        Text("This theme applies to Nod’s web and desktop clients.")
        listOf("system", "light", "dark").forEach { mode ->
            TextButton({ save("theme", JsonPrimitive(mode)) }, Modifier.fillMaxWidth(), enabled = online && !action.busy) {
                val label = mode.replaceFirstChar { it.uppercase() }
                Text(if (read.value?.settings?.theme == mode) "$label · selected" else label)
            }
        }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.background, thickness = 2.dp)
}
