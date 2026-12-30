package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.serialization.json.*

@Composable
internal fun HostDiagnosticsSheet(api: NodApi, revision: Long, close: () -> Unit) {
    var tab by remember { mutableStateOf(DiagnosticView.Health) }
    var turn by remember { mutableStateOf<String?>(null) }
    WorkSheet("Host diagnostics", close, secure = true) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiagnosticView.entries.forEach { item ->
                FilterChip(item == tab, { turn = null; tab = item }, { Text(item.title) })
            }
        }
        key(tab, turn) {
            val selected = turn
            val traces = tab == DiagnosticView.Traces
            val read = workRead(api, if (traces) revision else 0L) {
                if (selected != null) api.trace(selected) else api.get<JsonObject>(tab.path)
            }
            Text("Read-only on this phone. Prompts, inputs and outputs are hidden. Nothing is submitted as feedback.",
                style = MaterialTheme.typography.bodySmall)
            Row {
                if (selected != null) TextButton({ turn = null }) { Text("All turns") }
                TextButton({ read.retry++ }) { Text("Refresh") }
            }
            val payload = read.value
            if (read.error) WorkError("Unavailable. This host may not have ${tab.title.lowercase()} enabled.")
            else if (payload == null) WorkLoading()
            else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (traces && selected == null) {
                    val list = payload.traceSummaries()
                    if (list.isEmpty()) item { Text("No recent turns") }
                    items(list) { row ->
                        Surface({ turn = row.text("id") }, shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Text(listOfNotNull(row.text("source"), row.text("status"), row.text("startedAt")?.let(::local)).joinToString(" · "),
                                Modifier.padding(16.dp))
                        }
                    }
                } else {
                    val summary = (payload["turn"] as? JsonObject) ?: payload
                    item { DiagnosticRows(if (selected == null) tab.title else "Turn", summary) }
                    (payload["next"] as? JsonObject)?.let { next -> item { DiagnosticRows("Next schedule", next) } }
                    (payload["channels"] as? JsonArray)?.let { channels -> item {
                        Text("Channels: " + channels.mapNotNull { (it as? JsonPrimitive)?.content }.joinToString().ifBlank { "None" })
                    } }
                    for (name in listOf("running", "calls", "steps")) {
                        val rows = payload.objects(name)
                        if (rows.isNotEmpty() || selected != null && name != "running") item {
                            Text("${rows.size} $name", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        }
                        items(rows) { row -> DiagnosticRows(row.text("model") ?: row.text("type") ?: "Run", row) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRows(title: String, row: JsonObject) {
    Panel {
        Text(title, style = MaterialTheme.typography.titleMedium)
        row.diagnosticLines().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
internal fun LinkConsent(api: NodApi, origin: String, close: () -> Unit) {
    val action = rememberWorkAction()
    AlertDialog(onDismissRequest = close, title = { Text("Share this site with Nod?") }, text = {
        Column {
            Text("You opened $origin. Send just the site and link source to your paired computer this once? Sharing also requires usage data to be enabled.")
            WorkError(action.error)
        }
    }, confirmButton = {
        TextButton({ action.perform("Not confirmed. Check usage data settings.") {
            api.reportOpenedLink(origin, true)
            close()
        } }, enabled = !action.busy) { Text("Share once") }
    }, dismissButton = { TextButton(close) { Text("Don’t share") } })
}
