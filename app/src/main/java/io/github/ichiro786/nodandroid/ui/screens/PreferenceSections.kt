package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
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
internal fun GeneralPreferences(repository: CompanionRepository, online: Boolean) {
    val read = workRead(repository, online) { repository.preferences() }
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
        if (saved == null && !read.error) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (saved != null) {
            val canEdit = online && !action.busy && !read.error
            SettingsRow("Region", saved.locale ?: "Automatic", Icons.Default.Settings, { editor = "Region" }.takeIf { canEdit })
            SettingsDivider()
            SettingsRow("Clock", clocks[saved.hourCycle] ?: saved.hourCycle, Icons.Default.Settings, { editor = "Clock" }.takeIf { canEdit })
            SettingsDivider()
            SettingsRow("Time zone", saved.timeZone ?: "Automatic · UTC for quiet hours", Icons.Default.Settings,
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
        SettingsRow("Phone alerts", "Check-ins appear in Chat while connected. Use Telegram for alerts while this app is closed.",
            Icons.Default.Info, openAlerts)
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
                Icons.Default.Settings, { editor = "Quiet hours schedule" }.takeIf { canEdit })
            SettingsDivider()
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
                    WorkField(start, { if (repository.safeInput(it)) start = it.take(5) }, "From (HH:mm)")
                    WorkField(end, { if (repository.safeInput(it)) end = it.take(5) }, "Until (HH:mm)")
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
internal fun PrivacyPreferences(repository: CompanionRepository, online: Boolean) {
    val read = workRead(repository, online) { repository.account() }
    val action = rememberWorkAction()
    var privacy by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(false) }
    fun save(field: String, value: JsonPrimitive) = action.perform("Couldn’t update this account setting.") {
        read.value = repository.updateAccount(field, value)
        theme = false
    }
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
            SettingsRow("Privacy policy", "Read Nod’s data-sharing policy", Icons.Default.Info) {
                privacy = true
            }
            SettingsDivider()
            SettingsRow("Local files and remove all data", "Computer only", Icons.Default.Lock)
        }
    }
    read.value?.let { account ->
        SettingsGroup("Other Nod clients") {
            SettingsRow("Nod account theme", account.settings.theme.replaceFirstChar { it.uppercase() }, Icons.Default.Settings,
                { theme = true }.takeIf { online && !read.error && !action.busy })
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
