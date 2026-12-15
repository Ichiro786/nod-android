package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import io.github.ichiro786.nodandroid.data.*

internal const val desktop = "Finish this on your computer"
private const val unsupportedMessage = "Open this on your computer"

@Composable
internal fun ChatScreen(home: Home, repository: NodRepository, padding: PaddingValues, schedule: Boolean, consumed: () -> Unit) {
    val list = rememberLazyListState()
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var reply by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    var lastSuccess by remember { mutableIntStateOf(home.success) }
    LaunchedEffect(home.success) {
        if (home.success > lastSuccess) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        lastSuccess = home.success
    }
    LaunchedEffect(schedule, home.canSend) {
        if (schedule && home.canSend) {
            val value = "Schedule " + draft.text
            draft = TextFieldValue(value, TextRange(value.length))
            reply = null
            focus.requestFocus()
            keyboard?.show()
            consumed()
        }
    }
    LaunchedEffect(home.messages.lastOrNull()?.id, home.outgoing.size, home.streams.active.size) {
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 && !list.isScrollInProgress) {
            list.scrollToItem(0)
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        ) {
            if (home.verification.isNotEmpty()) item { Notice(desktop) }
            items(home.streams.active.values.toList().asReversed()) { stream ->
                if (stream.turn in home.verification || sensitive.containsMatchIn(stream.text)) Notice(desktop)
                else ReplyText(stream.text)
            }
            items((home.messages + home.outgoing).asReversed(), key = { it.id }) { message ->
                Column(Modifier.fillMaxWidth().animateItem(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        message.turnId in home.verification || message.restricted -> Notice(desktop)
                        message.unsupported -> Notice(unsupportedMessage)
                        message.approval != null -> ApprovalCard(message, home, repository)
                        message.role == "user" -> {
                            Surface(Modifier.align(Alignment.End).fillMaxWidth(.86f), shape = MaterialTheme.shapes.large,
                                color = colors.primary) {
                                Text((message.displayText ?: message.text).ifBlank { unsupportedMessage }, Modifier.padding(16.dp))
                            }
                            if (message.id in home.failedSends) {
                                Text(home.failures[message.id].orEmpty(), color = colors.error)
                                TextButton({ repository.send(message.text, message.replyToMessageId, message.id) },
                                    enabled = home.canSend && message.id !in home.submitting) { Text("Retry send") }
                            } else if (message.id in home.submitting) {
                                Text("Sending…", Modifier.align(Alignment.End), color = colors.onSurfaceVariant)
                            }
                        }
                        else -> {
                            if (message.text.isNotBlank()) ReplyText(message.text)
                            else if (message.answerChoices == null) Notice(unsupportedMessage)
                            if (message.answerChoices != null) ChoicesCard(message, home, repository)
                            else if (message.text.isNotBlank()) {
                                TextButton({ reply = message.id; focus.requestFocus() }, enabled = home.canSend) { Text("Reply") }
                            }
                        }
                    }
                }
            }
            if (home.earlier) item {
                OutlinedButton(repository::history, Modifier.fillMaxWidth(), enabled = !home.paging && home.online) {
                    Text(if (home.paging) "Loading…" else "Load earlier messages")
                }
            }
            if (home.messages.isEmpty() && home.outgoing.isEmpty() && home.verification.isEmpty()) item {
                Text(if (home.online) "What can I help with?" else "Connecting to Nod…",
                    color = colors.onBackground, style = MaterialTheme.typography.headlineLarge)
            }
        }
        if (reply != null) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Replying to Nod", Modifier.weight(1f), color = colors.onSurfaceVariant)
                TextButton({ reply = null }) { Text("Cancel") }
            }
        }
        home.failures["stop"]?.let { Text(it, color = colors.error) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextField(
                draft, { if (repository.safeInput(it.text)) draft = it },
                Modifier.weight(1f).focusRequester(focus), shape = MaterialTheme.shapes.extraLarge,
                colors = TextFieldDefaults.colors(focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent),
                placeholder = { Text("Message Nod…") }, maxLines = 5, enabled = home.canSend,
            )
            if (home.working) {
                FilledTonalButton(repository::stop, enabled = home.online && "stop" !in home.submitting) { Text("Stop") }
            }
            FilledIconButton({
                if (repository.send(draft.text, reply)) {
                    draft = TextFieldValue()
                    reply = null
                }
            }, Modifier.size(48.dp), enabled = home.canSend && draft.text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send message")
            }
        }
    }
}

@Composable
private fun ReplyText(text: String) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Markdown(content = text)
    }
}

@Composable
private fun Notice(text: String) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Text(text, Modifier.padding(20.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ApprovalCard(message: Message, home: Home, repository: NodRepository) {
    val approval = message.approval ?: return
    val id = message.id
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(approval.app.ifBlank { "Nod" }, color = MaterialTheme.colorScheme.primary)
            Text(approval.title, style = MaterialTheme.typography.headlineMedium)
            approval.cardQuestion?.let { Text(it) }
            approval.fields?.forEach { Text("${it.label}  ${it.value}") }
            approval.body?.let { Text(it) }
            when {
                approval.state != "pending" -> Text(when (approval.state) {
                    "working", "done" -> "Approved · ${approval.state}"
                    "declined" -> "Declined"
                    "expired" -> "Expired"
                    else -> unsupportedMessage
                })
                id in home.answered -> Text("Answered · ${home.answered[id]}")
                home.verification.isNotEmpty() -> Text(desktop)
                else -> {
                    val enabled = home.canAnswer(message)
                    Button({ repository.approve(id, true) }, Modifier.fillMaxWidth(), enabled) { Text("Approve") }
                    OutlinedButton({ repository.approve(id, false) }, Modifier.fillMaxWidth(), enabled) { Text("Decline") }
                    ProgressOrError(home, id)
                }
            }
        }
    }
}

@Composable
private fun ChoicesCard(message: Message, home: Home, repository: NodRepository) {
    val choices = message.answerChoices ?: return
    val id = message.id
    val interaction = message.interaction
    val locked = !message.openQuestion || id in home.answered
    val enabled = home.canAnswer(message)
    var selected by remember(id) { mutableStateOf(emptyList<String>()) }
    var custom by remember(id) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.options.forEach { option ->
                FilterChip(
                    selected = option.id in (if (locked) message.selectedIds else selected),
                    onClick = {
                        selected = when {
                            option.id in selected -> selected - option.id
                            choices.multiple -> selected + option.id
                            else -> listOf(option.id)
                        }
                        if (!choices.multiple) custom = ""
                    },
                    enabled = enabled, label = { Text(option.caption) },
                )
            }
            if (locked) {
                Text(home.answered[id] ?: message.choiceAnswer?.text ?: interaction?.status ?: "Closed")
            } else {
                OutlinedTextField(custom, {
                    if (repository.safeInput(it)) {
                        custom = it
                        if (it.isNotBlank() && !choices.multiple) selected = emptyList()
                    }
                }, Modifier.fillMaxWidth(), enabled = enabled, label = { Text("Write your own answer") })
                Button({ repository.choose(id, selected, custom) }, enabled = enabled && choices.answer(selected, custom) != null) {
                    Text("Submit")
                }
                ProgressOrError(home, id)
            }
        }
    }
}

@Composable
private fun ProgressOrError(home: Home, id: String) {
    if (id in home.submitting) LinearProgressIndicator(Modifier.fillMaxWidth())
    home.failures[id]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
