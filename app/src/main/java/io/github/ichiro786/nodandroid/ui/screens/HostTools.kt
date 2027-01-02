package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.time.Instant

private const val unconfirmed = "Change not confirmed. Refresh before trying again."

@Composable
internal fun HostTools(home: Home, repository: NodRepository, api: NodApi, close: () -> Unit) {
    val client = remember(api, home.thread) { HostExtensions(api) { repository.home.value } }
    var selected by remember(client) { mutableStateOf<Extension?>(null) }
    val active = selected?.takeIf { home.offers(it) }
    WorkSheet(active?.title ?: "Host controls", close, secure = true) {
        key(active) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active != null) TextButton({ selected = null }) { Text("All controls") }
                when (active) {
                    null -> {
                        Text("Controls unlock when your paired Nod advertises support. Browser controls appear in the live viewer.")
                        Extension.entries.forEachIndexed { index, feature ->
                            val ready = home.offers(feature)
                            Surface({ selected = feature }, Modifier.fillMaxWidth(), enabled = ready,
                                shape = groupShape(index, Extension.entries.size), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(feature.title, style = MaterialTheme.typography.titleMedium)
                                    Text(if (ready) "Available" else if (home.online) "Needs host support" else "Reconnect to check",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    Extension.Messages -> Text("Open Message details from a sent message. Only messages with a current revision can be changed.")
                    Extension.Grants -> BotGrants(home.bots, client)
                    Extension.Private -> PrivateMemory(client)
                    Extension.Files, Extension.Apps -> AddExclusion(active, client)
                    Extension.Issues -> ProactiveIssues(client)
                    Extension.Push -> RemoteWake(client)
                }
            }
        }
    }
}

@Composable
private fun <T : Any> ExtensionRead(client: HostExtensions, load: suspend () -> T, content: @Composable (T, () -> Unit) -> Unit) {
    var generation by remember { mutableIntStateOf(0) }
    key(generation) {
        val read = workRead(client, Unit) { load() }
        val data = read.value
        when {
            read.error -> WorkError("Couldn’t verify this data with Nod.") { generation++ }
            data == null -> WorkLoading()
            else -> content(data) { generation++ }
        }
    }
}

@Composable
private fun BotGrants(bots: List<Bot>, client: HostExtensions) {
    var botId by remember { mutableStateOf<String?>(null) }
    if (bots.isEmpty()) Text("Create a bot first.")
    bots.forEach { bot ->
        FilterChip(botId == bot.id, { botId = bot.id }, { Text(bot.name) })
    }
    val bot = bots.firstOrNull { it.id == botId } ?: return
    key(bot.id) {
        ExtensionRead(client, { client.grants(bot.id) }) { grants, reload ->
            val action = rememberWorkAction()
            var selected by remember { mutableStateOf(grants.services.toSet()) }
            Text("Allow ${bot.name} to use these services", Modifier.semantics { heading() })
            grants.available.forEach { id ->
                SwitchRow(id, "MCP service", id in selected, { selected = if (it) selected + id else selected - id })
            }
            WorkError(action.error)
            Button({ action.perform(unconfirmed) { client.saveGrants(grants, selected); reload() } },
                enabled = !action.busy && selected != grants.services.toSet()) { Text("Save access for ${bot.name}") }
        }
    }
}

@Composable
private fun PrivateMemory(client: HostExtensions) {
    ExtensionRead(client, { client.notes() }) { snapshot, reload ->
        val action = rememberWorkAction()
        var notes by remember { mutableStateOf(snapshot.notes) }
        var value by remember { mutableStateOf("") }
        Text("Only this thread. Bots sharing the thread may use these notes.")
        notes.forEachIndexed { index, note ->
            Panel {
                Text(note)
                TextButton({ notes = notes.filterIndexed { i, _ -> i != index } }) { Text("Remove note") }
            }
        }
        WorkField(value, { value = it.take(4000) }, "New private note", singleLine = false)
        TextButton({ notes = notes + value.trim(); value = "" }, enabled = value.isNotBlank() && notes.size < 100) { Text("Add to draft") }
        WorkError(action.error)
        Button({ action.perform(unconfirmed) { client.saveNotes(snapshot, notes); reload() } },
            enabled = !action.busy && notes != snapshot.notes && value.isBlank()) { Text("Save thread notes") }
    }
}

@Composable
private fun AddExclusion(feature: Extension, client: HostExtensions) {
    val action = rememberWorkAction()
    var value by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<String?>(null) }
    WorkField(value, { value = it; saved = null }, if (feature == Extension.Files) "Absolute folder path" else "App bundle ID", enabled = !action.busy)
    WorkError(action.error)
    saved?.let { Text("Host excluded $it") }
    Button({ action.perform(unconfirmed) { client.exclude(feature, value); saved = value; value = "" } },
        enabled = !action.busy && value.isNotBlank()) { Text("Keep Nod out") }
}

@Composable
private fun ProactiveIssues(client: HostExtensions) {
    ExtensionRead(client, { client.issues() }) { issues, reload ->
        if (issues.isEmpty()) Text("No pending check-ins.")
        issues.forEach { issue ->
            key(issue.id) {
                Panel {
                    Text(issue.title, style = MaterialTheme.typography.titleMedium)
                    IssueActions(client, issue, reload)
                }
            }
        }
    }
}

private val feedbackLabels = mapOf("useful" to "Useful", "not_useful" to "Not useful", "dismiss" to "Dismiss")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IssueActions(client: HostExtensions, issue: ProactiveIssue, reload: () -> Unit) {
    val action = rememberWorkAction()
    var choosing by remember(issue.id) { mutableStateOf(false) }
    fun send(name: String, until: Instant? = null) {
        choosing = false
        action.perform(unconfirmed) {
            client.feedback(issue, name, until)
            reload()
        }
    }
    WorkError(action.error)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if ("snooze" in issue.actions) {
            FilledTonalButton({ choosing = true }, enabled = !action.busy) { Text("Snooze") }
        }
        feedbackLabels.forEach { (name, label) ->
            if (name in issue.actions) TextButton({ send(name) }, enabled = !action.busy) { Text(label) }
        }
        if (issue.actions.none { it in feedbackLabels || it == "snooze" }) Text("No actions offered by this host.")
    }
    if (choosing && "snooze" in issue.actions) AlertDialog(
        onDismissRequest = { choosing = false }, title = { Text("Snooze for") },
        text = {
            Column {
                for ((hours, label) in listOf(1L to "1 hour", 4L to "4 hours", 24L to "24 hours", 168L to "1 week")) {
                    TextButton({ send("snooze", Instant.now().plusSeconds(hours * 3600)) }) { Text(label) }
                }
            }
        },
        confirmButton = { TextButton({ choosing = false }) { Text("Cancel") } },
    )
}

@Composable
private fun RemoteWake(client: HostExtensions) {
    val context = LocalContext.current.applicationContext
    val alerts = remember(context) { PhoneAlerts(context) }
    val action = rememberWorkAction()
    var bound by remember { mutableStateOf(alerts.remoteDevice != null) }
    val available = PushConfig.available(context) && alerts.allowed && alerts.enabled
    Text("Send this installation’s Firebase token to your paired host for data-only refresh alerts. No message text is needed.")
    if (!available) Text("Requires a Firebase-configured build and enabled local alerts.")
    WorkError(action.error)
    Button({ action.perform(unconfirmed) {
        if (bound) alerts.revoke(client) else alerts.register(client)
        bound = alerts.remoteDevice != null
    } }, enabled = !action.busy && (available || bound)) { Text(if (bound) "Revoke this device" else "Register this device") }
}

@Composable
internal fun RevisionControls(message: Message, repository: NodRepository, close: () -> Unit) {
    val home by repository.home.collectAsState()
    val api = repository.remote ?: return
    val action = rememberWorkAction()
    var pending by remember(message) { mutableStateOf<RevisionAction?>(null) }
    var draft by remember(message) { mutableStateOf(message.displayText ?: message.text) }
    if (!home.offers(Extension.Messages)) Text("Changing sent messages requires host support.", style = MaterialTheme.typography.bodySmall)
    RevisionAction.entries.filter { (it == RevisionAction.Regenerate) == (message.role == "assistant") }.forEach { option ->
        OutlinedButton({ pending = option }, enabled = home.canRevise(message, option) && !action.busy) { Text(option.title) }
    }
    WorkError(action.error)
    pending?.let { option ->
        AlertDialog({ pending = null }, title = { Text("${option.title} this message?") }, text = {
            if (option == RevisionAction.Edit) WorkField(draft, { draft = it }, "New text", singleLine = false)
            else Text(if (option == RevisionAction.Regenerate) "This starts a new model run and may incur costs." else "This cannot be undone.")
        }, confirmButton = {
            Button({
                pending = null
                action.perform(unconfirmed) {
                    HostExtensions(api) { repository.home.value }.revise(message, option, draft)
                    repository.refresh()
                    close()
                }
            }, enabled = home.canRevise(message, option) && (option != RevisionAction.Edit || draft.isNotBlank())) { Text(option.title) }
        }, dismissButton = { TextButton({ pending = null }) { Text("Cancel") } })
    }
}
