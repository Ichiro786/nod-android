package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreparedScreen(
    id: String,
    home: Home,
    repository: CompanionRepository,
    padding: PaddingValues,
    nod: NodRepository,
) {
    val read = workRead(repository, id to home.online) { repository.prepared(id) }
    val data = read.value
    val api = nod.remote
    val client = if (api != null && home.offers(Extension.Issues)) remember(api, home.thread) {
        HostExtensions(api) { nod.home.value }
    } else null
    val issues = client?.let { workRead(it, id) { it.issues() } }
    var confirmed by remember(id) { mutableStateOf(false) }
    val context = LocalContext.current
    val links = rememberWorkAction()
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding.workContent(16),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Prepared work", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            WorkError("Couldn’t load this prepared work.".takeIf { read.error }) { read.retry++ }
            if (!home.online) Text("Reconnect to load prepared work and check available actions.")
            else if (data == null && !read.error) WorkLoading()
        }
        if (data != null) {
            item {
                Panel {
                    Text(data.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            when (data.state) {
                                "open" -> "Open"
                                "offered" -> "Offered"
                                "resolved" -> "Resolved"
                                "dismissed" -> "Dismissed"
                                else -> data.state.statusLabel()
                            },
                            quiet = data.state in setOf("resolved", "dismissed"),
                        )
                        data.impact?.takeIf { it.isNotBlank() }?.let { impact ->
                            StatusPill(
                                "${impact.statusLabel()} impact",
                                warning = impact == "high",
                                quiet = impact == "low",
                            )
                        }
                        data.category?.takeIf { it.isNotBlank() }?.let { category ->
                            StatusPill(category, quiet = true)
                        }
                    }
                    Text("Updated ${local(data.updatedAt)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val scheduleFacts = listOfNotNull(
                        data.deadline?.let { "Act by · ${local(it)}" },
                        data.nextCheck?.let { "Next check · ${local(it)}" },
                        data.notifiedAt?.let { "Sent · ${local(it)}" },
                        data.snoozedUntil?.let { "Snoozed until · ${local(it)}" },
                        when (data.feedback) {
                            "useful" -> "Feedback · Useful"
                            "not_useful" -> "Feedback · Not useful"
                            else -> null
                        },
                    )
                    if (scheduleFacts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            scheduleFacts.forEach { fact ->
                                Text(fact, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    data.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                        SelectionContainer { Text(summary, style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
            item {
                Panel {
                    if (confirmed) Text("Feedback saved.")
                    val issue = issues?.value?.firstOrNull { it.id == id }
                    when {
                        !home.online -> Unit
                        client == null || issues == null -> Text("Feedback and snooze · Needs host support (proactive-v1).")
                        issues.error -> WorkError("Couldn’t check available actions.") { issues.retry++ }
                        issues.value == null -> WorkLoading()
                        issue == null -> Text("No actions offered for this item.")
                        else -> IssueActions(client, issue) {
                            confirmed = true
                            issues.value = null
                            issues.retry++
                            read.retry++
                        }
                    }
                }
            }
            if (!data.benefit.isNullOrBlank() || !data.delayCost.isNullOrBlank()) item {
                Panel {
                    data.benefit?.takeIf { it.isNotBlank() }?.let { benefit ->
                        Text("What this helps with", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        Text(benefit)
                    }
                    data.delayCost?.takeIf { it.isNotBlank() }?.let { delayCost ->
                        Text("If it waits", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        Text(delayCost)
                    }
                }
            }
            if (data.draft.isNotBlank()) item {
                Panel {
                    Text("Prepared draft", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    SelectionContainer { Text(data.draft) }
                }
            }
            if (data.unknowns.isNotEmpty()) item {
                Panel {
                    Text("Needs checking", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    data.unknowns.forEach { Text(it) }
                }
            }
            if (data.sources.isNotEmpty()) item {
                Panel {
                    Text("Sources", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    WorkError(links.error)
                    data.sources.forEach { source ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val url = source.url?.takeIf { httpsAddress(it) != null && repository.safeInput(it) }
                            if (url == null) Text(source.label, style = MaterialTheme.typography.bodyLarge)
                            else FilledTonalButton({
                                if (!openModelLink(context, url)) links.error = "Couldn’t open this source."
                            }, Modifier.heightIn(min = 48.dp)) { Text(source.label) }
                            source.checkedAt?.takeIf { it.isNotBlank() }?.let { checkedAt ->
                                Text("Checked ${local(checkedAt)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
