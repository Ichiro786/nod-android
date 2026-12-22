package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.serialization.json.*

@Composable
internal fun ComputerSheet(api: NodApi, close: () -> Unit) {
    WorkSheet("Computer use", close, secure = true) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (LocalConnection.current != Connection.Connected) Text("Reconnect to check or change access.")
            AccessPanel<ComputerAccess>(api, "computer-use", "Desktop apps") { state, enabled, save ->
                AppControls(state, enabled, save)
            }
            AccessPanel<ChromeAccess>(api, "chrome-browser", "Personal Chrome") { state, enabled, save ->
                ChromeControls(api, state, enabled, save)
            }
            TextButton(close) { Text("Close") }
        }
    }
}

private typealias SaveAccess = (String, String, JsonObject) -> Unit

@Composable
private inline fun <reified T : Any> AccessPanel(
    api: NodApi, path: String, title: String,
    crossinline controls: @Composable (T, Boolean, SaveAccess) -> Unit,
) {
    val online = LocalConnection.current == Connection.Connected
    val read = workRead(api, Unit) { api.get<T>(path) }
    val action = rememberWorkAction()
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({
                action.perform("Couldn’t refresh access. Try again.") {
                    read.value = api.get<T>(path)
                    read.error = false
                }
            }, enabled = online && !action.busy && (read.value != null || read.error)) { Text("Refresh") }
        }
        if (action.busy || (online && read.value == null && !read.error)) WorkLoading()
        if (read.error) Text("Couldn’t check access. Refresh to try again.")
        WorkError(action.error)
        read.value?.let { state ->
            controls(state, online && !action.busy && !read.error) { suffix, method, body ->
                if (online) action.perform("Couldn’t change access. Refresh to check the current settings.") {
                    require(api.pair.safeInput(body.toString()))
                    read.value = wire.decodeFromString<T>(api.request(path + suffix, body, method))
                }
            }
        }
    }
}

@Composable
private fun AppControls(state: ComputerAccess, enabled: Boolean, save: SaveAccess) {
    if (!state.available) {
        Text("App access requires Nod Desktop on the paired computer.")
        return
    }
    var remove by remember(state, enabled) { mutableStateOf<String?>(null) }
    SwitchRow("Let Nod use apps", "Experimental. Nod can read windows and operate controls.",
        state.enabled, { save("", "PATCH", buildJsonObject { put("enabled", it) }) }, enabled)
    val permissions = state.permissions
    if (state.enabled) {
        if (state.platform == "linux" && !permissions.ready) {
            Text(if (permissions.sandboxed) "The desktop sandbox blocks app access."
                else "Enable assistive technologies on Linux and check that at-spi2-core is installed.")
        }
        for ((which, status) in listOf("accessibility" to permissions.accessibility, "screen" to permissions.screen)) {
            if (status == "not_required" || (which == "screen" && state.platform != "darwin")) continue
            val name = if (which == "screen") "Screen recording" else "Accessibility"
            Text("$name · ${status.statusLabel()}", style = MaterialTheme.typography.labelLarge)
            if (state.canRequest(which)) {
                if (which == "screen") Text("Lets Nod capture an app window. You may need to restart Nod.")
                FilledTonalButton({
                    save("/permission", "POST", buildJsonObject { put("which", which) })
                }, enabled = enabled) { Text("Request $name on Mac") }
                Text("Finish in System Settings on your Mac, then refresh here.")
            }
        }
    }
    Text("Keep-out list · ${state.keptOut.size}", style = MaterialTheme.typography.titleSmall)
    Text("Ask Nod to keep an app out. Only you can remove it here.")
    AccessList(state.keptOut, enabled) { remove = it }
    remove?.let { bundle ->
        TrustConfirm("Allow this app again?", "Removing $bundle from the keep-out list lets Nod use it again.",
            "Remove", { remove = null }) {
            remove = null
            save("/keep-out", "DELETE", buildJsonObject { put("bundle", bundle) })
        }
    }
}

@Composable
private fun ChromeControls(api: NodApi, state: ChromeAccess, enabled: Boolean, save: SaveAccess) {
    if (!state.available) {
        Text("Personal Chrome access requires Nod Desktop on the paired computer.")
        return
    }
    var allowAll by remember(state, enabled) { mutableStateOf<String?>(null) }
    fun toggle(field: String, checked: Boolean) = save("", "PATCH", buildJsonObject { put(field, checked) })
    SwitchRow("Use my Chrome", if (state.allowAllSites) "Nod can read all public sites, including signed-in pages."
        else "Nod can read allowed sites, including signed-in pages.",
        state.enabled, { if (it && state.allowAllSites) allowAll = "enabled" else toggle("enabled", it) }, enabled)
    allowAll?.let { field ->
        TrustConfirm("Allow all public sites?", "Nod could read signed-in pages outside the allowed list.",
            "Allow all", { allowAll = null }) {
            allowAll = null
            toggle(field, true)
        }
    }
    if (state.enabled) {
        Text(when {
            state.connected -> "Connected"
            state.bridgeError != null -> "Chrome bridge unavailable. Check Nod Desktop."
            !state.chromeInstalled -> "Chrome wasn’t detected on the computer."
            else -> "Disconnected. Install or reconnect the Nod extension on the computer, then refresh."
        })
        state.activeTab?.host?.takeIf { it.isNotBlank() }?.let { Text("Active site · $it") }
        WorkActions {
            if (state.activeTab != null || state.connected) {
                Button({ save("/stop", "POST", buildJsonObject {}) }, enabled = enabled) { Text("Stop task") }
            }
            if (state.connected) {
                FilledTonalButton({ save("/disconnect", "POST", buildJsonObject {}) }, enabled = enabled) { Text("Disconnect") }
            } else {
                FilledTonalButton({ save("/connect", "POST", buildJsonObject {}) },
                    enabled = enabled && state.chromeInstalled) { Text("Connect Chrome") }
            }
        }
    }
    SwitchRow("Allow all public sites", "Private and local addresses stay blocked.", state.allowAllSites,
        { if (it) allowAll = "allowAllSites" else toggle("allowAllSites", false) }, enabled)
    if (state.allowAllSites || !state.enabled) return
    var input by remember { mutableStateOf("") }
    val domain = api.pair.chromeDomain(input)
    val grants = (state.allowedHosts + state.onceHosts).distinct()
    WorkField(input, { input = it }, "Public domain", enabled)
    if (input.isNotBlank() && domain == null) Text("Enter a domain like example.com without a URL or path.")
    Text("Temporary grants clear when you disconnect Chrome here or turn off access.")
    WorkActions {
        for ((mode, label) in listOf("once" to "Temporary", "always" to "Always")) {
            FilledTonalButton({
                save("/allow-host", "POST", buildJsonObject { put("host", domain); put("mode", mode) })
            }, enabled = enabled && domain != null && domain !in grants) { Text(label) }
        }
    }
    Text("Allowed sites · ${grants.size}", style = MaterialTheme.typography.titleSmall)
    AccessList(grants, enabled, state.onceHosts) {
        save("/allow-host", "DELETE", buildJsonObject { put("host", it) })
    }
}

@Composable
private fun AccessList(items: List<String>, enabled: Boolean, temporary: List<String> = emptyList(), remove: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    (if (expanded) items else items.take(3)).forEach { item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (item in temporary) "$item · Temporary" else item, Modifier.weight(1f))
            TextButton({ remove(item) }, enabled = enabled) { Text("Remove") }
        }
    }
    if (items.size > 3) TextButton({ expanded = !expanded }) { Text(if (expanded) "Show less" else "View all") }
}
