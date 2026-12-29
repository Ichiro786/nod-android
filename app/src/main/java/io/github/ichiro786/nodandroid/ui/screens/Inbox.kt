package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.GrowSpot
import io.github.ichiro786.nodandroid.ui.components.*

/** One thing waiting on the owner or sent to them: a message in this chat, or a task. */
internal data class InboxItem(val id: String, val title: String, val detail: String, val at: String, val message: Message? = null, val task: Task? = null) {
    val pending get() = task != null || message?.pending == true
}

/** Decisions first, then what schedules delivered. A task is left out when its own question is already listed. */
internal fun Home.inboxItems(): List<InboxItem> {
    val rows = inbox()
    val name = bot?.name ?: "Nod"
    val asked = rows.map { it.id }.toSet()
    val messages = rows.map {
        InboxItem(it.id, when {
            it.approval != null -> it.approval.title.ifBlank { "Approval requested" }
            it.openQuestion -> it.replyText.lineSequence().firstOrNull { line -> line.isNotBlank() }?.trim() ?: "Waiting for your answer"
            else -> "Schedule delivery"
        }, listOfNotNull(it.approval?.app?.ifBlank { null }, it.speakerName ?: name).distinct().joinToString(" · "), it.createdAt, message = it)
    }
    val waiting = tasks.filter { it.status == "needs_you" && it.questionMessageId !in asked }
        .map { InboxItem(it.id, it.title, it.question ?: it.now, it.updatedAt, task = it) }
    return (messages.filter { it.pending } + waiting) + messages.filterNot { it.pending }
}

@Composable
internal fun Inbox(home: Home, repository: NodRepository, openTask: (String, TransformOrigin?) -> Unit, openChat: () -> Unit) {
    val rows = remember(home.messages, home.tasks, home.runs, home.answered, home.hidden, home.verification, home.firstBriefIds) {
        home.inboxItems()
    }
    var all by remember(home.botId) { mutableStateOf(false) }
    val action = rememberWorkAction()
    fun open(item: InboxItem, origin: TransformOrigin?) {
        if (item.task != null) { all = false; openTask(item.task.id, origin) }
        else action.perform("This message is no longer available.") {
            repository.jumpTo(item.id)
            all = false
            openChat()
        }
    }
    @Composable fun Mark(item: InboxItem) = WorkShape(if (item.pending) "needs_you" else "done", raised = item.pending)
    val (pending, delivered) = rows.partition { it.pending }
    val colors = MaterialTheme.colorScheme
    Column {
        if (pending.isEmpty()) Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.tertiaryContainer,
            contentColor = colors.onTertiaryContainer) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Check, null)
                Text(if (home.online) "Nothing needs your nod" else "Nothing was waiting when Nod was last connected",
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        val view: (() -> Unit)? = if (rows.size > 2) ({ all = true }) else null
        if (pending.isNotEmpty()) Rail("Needs your nod", pending.take(8), { it.id }, pending.size, view) { item ->
            val spot = remember { GrowSpot() }
            RailCard(item.title, item.detail, moment(item.at), Modifier.onPlaced(spot::place), urgent = true, enabled = !action.busy,
                mark = { Mark(item) }) { open(item, spot.origin()) }
        }
        if (delivered.isNotEmpty()) Rail("Delivered", delivered.take(8), { it.id }, all = view.takeIf { pending.isEmpty() }) { item ->
            RailCard(item.title, item.detail, moment(item.at), enabled = !action.busy, mark = { Mark(item) }) { open(item, null) }
        }
        WorkError(action.error)
    }
    if (all) WorkSheet("Inbox", { all = false }) {
        WorkError(action.error)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(rows, key = { it.id }) { item ->
                Surface({ open(item, null) }, Modifier.fillMaxWidth(), shape = groupShape(rows.indexOf(item), rows.size), enabled = !action.busy,
                    color = if (item.pending) colors.secondaryContainer else colors.surfaceContainer) {
                    Row(Modifier.heightIn(min = 72.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Mark(item)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text("${item.detail} · ${moment(item.at)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
