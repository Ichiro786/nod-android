package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*

@Composable
internal fun Inbox(home: Home, repository: NodRepository, openChat: () -> Unit) {
    val rows = remember(home.messages, home.runs, home.answered, home.hidden, home.verification, home.firstBriefIds) {
        home.inbox()
    }
    var all by remember(home.botId) { mutableStateOf(false) }
    val action = rememberWorkAction()
    @Composable fun Entry(message: Message, modifier: Modifier) {
        val heading = when {
            message.approval != null -> "Approval requested"
            message.openQuestion -> "Waiting for your answer"
            else -> "Schedule delivery"
        }
        Surface(onClick = {
            action.perform("This message is no longer available.") {
                repository.jumpTo(message.id)
                all = false
                openChat()
            }
        }, modifier = modifier, shape = MaterialTheme.shapes.large, enabled = !action.busy,
            color = if (message.pending) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(heading, style = MaterialTheme.typography.titleMedium)
                Text(message.speakerName ?: home.bot?.name ?: "Nod", maxLines = 1)
                Text(message.createdAt.take(10), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Inbox · ${rows.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (rows.isNotEmpty()) TextButton({ all = true }) { Text("View all") }
        }
        if (rows.isEmpty()) Text("No requests or deliveries in this chat.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rows.take(6), key = { it.id }) { Entry(it, Modifier.width(220.dp)) }
        }
        WorkError(action.error)
    }
    if (all) WorkSheet("Inbox", { all = false }) {
        WorkError(action.error)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.id }) { Entry(it, Modifier.fillMaxWidth()) }
        }
    }
}
