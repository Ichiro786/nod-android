package io.github.ichiro786.nodandroid.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.CancellationException

private fun Context.linkChoices() = getSharedPreferences("declined_link_origins", Context.MODE_PRIVATE)

@Composable
internal fun LinkSharingReset() {
    val choices = LocalContext.current.linkChoices()
    var count by remember(choices) { mutableIntStateOf(choices.all.size) }
    if (count > 0) SettingsRow("Reset link sharing prompts", "Ask again for $count declined sites on this phone", Icons.Default.Lock) {
        choices.edit().clear().apply()
        count = 0
    }
}

@Composable
internal fun LinkConsent(api: NodApi, origin: String, source: LinkSource, close: () -> Unit) {
    val choices = LocalContext.current.linkChoices()
    if (choices.contains(origin)) {
        LaunchedEffect(origin) { close() }
        return
    }
    key(api, origin, source) {
        val action = rememberWorkAction()
        var gates by remember { mutableStateOf<LinkGates?>(null) }
        var asking by remember { mutableStateOf(false) }
        fun checkSettings(enable: Boolean = false) {
            gates = null
            var step = if (enable) "enabling account usage data" else "checking sharing settings"
            action.perform("Couldn’t check sharing settings.", { linkFailure(it, step) }) {
                if (enable) {
                    api.enableLinkUsageData()
                    step = "verifying account usage data"
                }
                gates = api.linkGates()
            }
        }
        // Check before showing anything. Opening a link must not lead to a prompt that cannot end in sharing.
        LaunchedEffect(Unit) {
            val found = try {
                api.linkGates()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (found?.askable == true) {
                gates = found
                asking = true
            } else close()
        }
        val current = gates
        if (asking) AlertDialog(onDismissRequest = { if (!action.busy) close() }, title = { Text("Share this site for analytics?") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Send $origin and the link source (${source.wireName}) to your paired host as analytics telemetry once. No path, query or fragment is sent.")
                current?.blocker?.let { Text(it) }
                if (current?.usageData == false) Text("Enabling usage data turns on account-wide product usage sharing until you turn it off. You’ll still choose whether to share this site.")
                else if (current?.analytics == false) Text("Enable analytics on your paired host, then check again.")
                if (current == null && action.error == null) Text("Checking sharing settings…")
                Text("Don’t share remembers this site on this phone. Reset in Settings → Privacy & data.")
                WorkError(action.error)
            }
        }, confirmButton = {
            when {
                current?.usageData == false -> TextButton({ checkSettings(true) }, enabled = !action.busy) { Text("Enable usage data") }
                current == null || current.blocker != null -> TextButton({ checkSettings() }, enabled = !action.busy) { Text("Check again") }
                else -> TextButton({
                    action.perform("Couldn’t confirm site sharing.", { linkFailure(it, "sharing the site") }) {
                        try {
                            api.reportOpenedLink(origin, true, source)
                            close()
                        } catch (blocked: LinkBlocked) {
                            gates = blocked.gates
                        }
                    }
                }, enabled = !action.busy) { Text("Share once") }
            }
        }, dismissButton = {
            TextButton({
                choices.edit().putBoolean(origin, true).apply()
                close()
            }, enabled = !action.busy || current == null) { Text("Don’t share") }
        })
    }
}

internal fun linkFailure(error: Exception, step: String): String = when (error) {
    is HttpFailure -> "Host rejected the request while $step (HTTP ${error.code})." + error.message?.let { " $it" }.orEmpty()
    is java.io.IOException -> "Lost contact with the paired host while $step. Check the connection."
    else -> "Invalid host response while $step."
}
