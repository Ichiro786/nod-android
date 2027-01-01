package io.github.ichiro786.nodandroid.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.PhoneAlerts
import io.github.ichiro786.nodandroid.data.NodApplication
import io.github.ichiro786.nodandroid.data.stopDelivery
import io.github.ichiro786.nodandroid.data.remoteDevice
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.util.Locale

@Composable
internal fun AlertOptions(prompt: Boolean = false) {
    val context = LocalContext.current
    val alerts = remember(context) { PhoneAlerts(context.applicationContext) }
    var enabled by remember { mutableStateOf(alerts.enabled) }
    var allowed by remember { mutableStateOf(alerts.allowed) }
    var dismissed by remember { mutableStateOf(alerts.prefs.getBoolean("dismissed", false)) }
    var asked by remember { mutableStateOf(alerts.prefs.getBoolean("asked", false)) }
    var ongoing by remember { mutableStateOf(alerts.prefs.getBoolean("ongoing", false)) }
    var promoted by remember { mutableStateOf(alerts.promotionAllowed) }
    val scope = rememberCoroutineScope()
    var stopping by remember { mutableStateOf(false) }
    var remoteFailure by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = alerts.allowed
        enabled = alerts.enabled
        promoted = alerts.promotionAllowed
    }
    fun enable() {
        enabled = alerts.enable()
        failed = !enabled
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (it) enable()
    }
    if (prompt && (dismissed || enabled || asked)) return
    Panel {
        Text(if (prompt) "Get notified when Nod needs you" else "Alerts on this phone", style = MaterialTheme.typography.titleMedium)
        Text("This phone looks for anything waiting on you about every 15 minutes. Android may stretch that to save battery, and quiet hours apply. For data-only remote wake-ups, check Host controls in Settings.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (failed) Text("Couldn’t schedule alerts. Try again.")
        if (!allowed && (asked || Build.VERSION.SDK_INT < 33)) {
            FilledTonalButton({
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text("Alerts are off. Open Android settings") }
        } else if (!enabled) {
            Button({
                if (Build.VERSION.SDK_INT >= 33 && !allowed) {
                    asked = true
                    alerts.prefs.edit().putBoolean("asked", true).apply()
                    permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else enable()
            }) { Text("Turn on alerts") }
        } else {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(ongoing, {
                    ongoing = it
                    alerts.setLive(it)
                })
                Text("Live Alerts for work in progress")
            }
            if (Build.VERSION.SDK_INT >= 36) {
                TextButton({
                    fun open(action: String) = runCatching {
                        context.startActivity(Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                    open(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .onFailure { open(Settings.ACTION_APP_NOTIFICATION_SETTINGS) }
                }) { Text(if (promoted) "Live updates allowed · Manage" else "Live updates off · Open Android settings") }
            } else Text("This Android version shows ongoing notifications without a status chip.")
        }
        if (remoteFailure) Text("Local alerts are off. The host did not confirm device removal. Revoke this phone on your computer.")
        if (enabled || prompt) FilledTonalButton({
            if (enabled && alerts.remoteDevice != null) {
                stopping = true
                scope.launch {
                    try {
                        remoteFailure = !alerts.stopDelivery((context.applicationContext as NodApplication).repository)
                    } finally {
                        enabled = alerts.enabled
                        stopping = false
                    }
                }
            } else {
                if (enabled) alerts.clear()
                enabled = false
            }
            ongoing = false
            dismissed = true
            alerts.prefs.edit().putBoolean("dismissed", true).apply()
        }, enabled = !stopping) { Text(if (prompt) "Not now" else "Turn off alerts") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuietTime(label: String, value: String, update: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FilledTonalButton({ open = true }, Modifier.heightIn(min = 48.dp)) { Text("$label $value") }
    if (open) {
        val time = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.MIDNIGHT)
        val picker = rememberTimePickerState(time.hour, time.minute, true)
        AlertDialog(onDismissRequest = { open = false }, text = { TimePicker(picker) },
            confirmButton = { TextButton({
                update(String.format(Locale.ROOT, "%02d:%02d", picker.hour, picker.minute))
                open = false
            }) { Text("OK") } },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } })
    }
}
