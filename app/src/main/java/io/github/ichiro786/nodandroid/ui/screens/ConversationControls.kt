package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*

@Composable
internal fun QuoteButton(message: Message, select: (String?) -> Unit) {
    var open by remember(message.id) { mutableStateOf(false) }
    TextButton({ open = true }) { Text("Quote") }
    if (!open) return
    var value by remember(message.quotable) { mutableStateOf(TextFieldValue(message.quotable)) }
    val quote = value.text.quoteRange(value.selection.start, value.selection.end)
    WorkSheet("Quote part of this message", { open = false }) {
        Text("Touch and hold to select up to 4,000 characters.")
        OutlinedTextField(value, { value = it }, readOnly = true, maxLines = 9,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), label = { Text("Original message") })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ select(null); open = false }) { Text("Whole message") }
            Button({ select(quote); open = false }, enabled = quote != null) { Text("Quote selection") }
        }
    }
}

@Composable
internal fun ConversationNotices(home: Home, repository: NodRepository) {
    val state = home.context
    if (home.botId != null) return
    state.planning?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium) }
    if (state.recovery == null && !state.sleepNotice) return
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            if (state.recovery != null) {
                Text("This chat reached its model context limit.")
                ConversationButton(home, repository, ConversationCommand.Restart)
            } else {
                Text("Scheduled checks need your computer awake and Nod running.")
                ConversationButton(home, repository, ConversationCommand.Sleep)
            }
        }
    }
}

@Composable
internal fun ConversationSheet(home: Home, repository: NodRepository, close: () -> Unit) {
    WorkSheet("Conversation", close, secure = true) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (home.context.hidden > 0) Text("${home.context.hidden} hidden messages")
            ConversationButton(home, repository, ConversationCommand.StopAll)
            HorizontalDivider()
            Text("Reset archives the thread. Clear chat in the attachment menu only starts a fresh context.")
            if (!home.context.resetEnabled) Text(if (home.botId != null) "Open the main chat for reset options." else "Reset is disabled on this host.")
            ConversationButton(home, repository, ConversationCommand.Reset)
            ConversationButton(home, repository, ConversationCommand.Forget)
            if (home.context.recovery != null) ConversationButton(home, repository, ConversationCommand.Restart)
        }
    }
}

@Composable
private fun ConversationButton(home: Home, repository: NodRepository, command: ConversationCommand) {
    val action = rememberWorkAction()
    var pending by remember(home.thread, home.botId, command) { mutableStateOf<Home?>(null) }
    var result by remember(home.thread, home.botId, command) { mutableStateOf<String?>(null) }
    val enabled = !action.busy && runCatching { home.commandBody(command) }.isSuccess
    TextButton({ pending = home }, enabled = enabled) { Text(command.title) }
    action.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    result?.let { Text(it) }
    pending?.let { snapshot ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(command.title + "?") }, text = { Text(command.detail) },
            dismissButton = { TextButton({ pending = null }) { Text("Cancel") } }, confirmButton = {
                Button({
                    pending = null
                    result = null
                    action.perform("Not confirmed. Check pending messages and refresh before trying again.") {
                        repository.changeContext(snapshot, command)
                        result = "Confirmed by Nod."
                    }
                }, enabled = enabled) { Text(command.title) }
            })
    }
}
