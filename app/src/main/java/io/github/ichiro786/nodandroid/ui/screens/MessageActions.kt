package io.github.ichiro786.nodandroid.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.*

/** What a message that never reached the server can still do. */
internal class FailedSend(val retry: (() -> Unit)?, val edit: () -> Unit, val discard: () -> Unit)

/**
 * Long-press lifts the message out of the list in place, with reactions and actions beside it. An action is listed only
 * when it can run now. The host has no way to edit or delete a sent message, so neither is offered.
 */
@Composable
internal fun MessageActions(
    message: Message, groups: List<ReactionGroup>, own: String?, reply: (() -> Unit)?,
    pinned: Boolean, pin: () -> Unit, unread: () -> Unit, read: (String) -> Unit,
    recent: List<String>, react: ((String) -> Unit)?, failed: FailedSend? = null, repository: NodRepository? = null, content: @Composable () -> Unit,
) {
    val mine = message.role == "user"
    val text = if (mine) message.displayText ?: message.text else message.replyText
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    val popout = LocalPopout.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var picker by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    fun open(point: Offset?) {
        val placed = place[0]?.takeIf { it.isAttached } ?: return
        val state = popout ?: return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        focus.clearFocus()
        keyboard?.hide()
        val bounds = Rect(placed.positionInRoot(), Size(placed.size.width.toFloat(), placed.size.height.toFloat()))
        state.open(Popout(message.id, bounds, point?.let(placed::localToRoot) ?: placed.boundsInRoot().center, mine,
            messageTime(message.createdAt),
            react?.let { PopoutReactions(quickReactions(own, recent, limit = 5), own, it) { picker = true } },
            listOf(
                if (failed == null) emptyList() else listOfNotNull(
                    failed.retry?.let { PopoutAction("Retry send", Icons.Default.Refresh, run = it) },
                    PopoutAction("Edit and send again", Icons.Default.Edit, run = failed.edit),
                    PopoutAction("Discard", Icons.Default.Delete, warning = true, run = failed.discard),
                ),
                listOfNotNull(
                    reply?.let { PopoutAction("Reply", NodIcons.Reply, run = it) },
                    PopoutAction("Copy", NodIcons.Copy) { clipboard.setText(AnnotatedString(text)) }.takeIf { text.isNotBlank() },
                    PopoutAction("Select text", NodIcons.Text) { selecting = true }.takeIf { text.isNotBlank() },
                    PopoutAction("Share", Icons.Default.Share) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        runCatching { context.startActivity(Intent.createChooser(send, "Share message")) }
                            .onFailure { Toast.makeText(context, "Couldn’t share message", Toast.LENGTH_SHORT).show() }
                    }.takeIf { text.isNotBlank() },
                    PopoutAction("Read aloud", NodIcons.Speak) { read(text) }.takeIf { text.isNotBlank() },
                ),
                if (failed != null) emptyList() else listOf(
                    PopoutAction(if (pinned) "Unpin" else "Pin in this chat", NodIcons.Pin, run = pin),
                    PopoutAction("Mark unread", NodIcons.Unread, run = unread),
                    PopoutAction("Details", Icons.Default.Info) { details = true },
                ),
            )))
    }
    val lifted = popout?.holds(message.id) == true
    if (lifted) DisposableEffect(message.id) { onDispose { popout?.close(message.id) } }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.onPlaced { place[0] = it }
            .drawWithContent {
                // While lifted, the row draws into the popout's layer and leaves its own place empty.
                val layer = popout?.takeIf { lifted }?.layer
                if (layer == null) drawContent() else layer.record { this@drawWithContent.drawContent() }
            }
            .semantics { onLongClick("Message options") { open(null); true } }
            .pointerInput(message.id) { detectTapGestures(onLongPress = { open(it) }) }) { content() }
    }
    if (picker && react != null) EmojiSheet(recent.distinct(), own, { picker = false }) { picker = false; react(it) }
    if (selecting) AlertDialog(onDismissRequest = { selecting = false },
        title = { Text("Select text") },
        text = { SelectionContainer { Text(text, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = { TextButton({ selecting = false }) { Text("Done") } })
    if (details) MessageDetails(message, groups, repository) { details = false }
}

@Composable
private fun MessageDetails(message: Message, groups: List<ReactionGroup>, repository: NodRepository?, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    WorkSheet("Message details", close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            @Composable fun line(label: String, value: String) = Row(Modifier.fillMaxWidth()) {
                Text(label, Modifier.width(104.dp), color = colors.onSurfaceVariant)
                Text(value, Modifier.weight(1f))
            }
            line("From", if (message.role == "user") "You" else message.speakerName?.ifBlank { null } ?: "Nod")
            line("Time", local(message.createdAt))
            if (message.cardAnswer || message.cardChoice) line("Card", if (message.cardChoice) "Selection" else "Answer")
            message.scheduleId?.let { line("Schedule", it) }
            message.work?.let { line(it.kind, it.title) }
            message.quotedText?.let { line("Quoted", it) }
            message.mentions.orEmpty().forEach { line("Mention", "@${it.name}") }
            message.attachments.forEach { file ->
                file.size?.let { line(file.name, "$it bytes") }
                file.source?.let { line("Source", it) }
                file.version?.get("version")?.toString()?.let { line("Version", it) }
            }
            groups.forEach { line("Reaction", "${it.emoji} ${it.who}") }
            if (message.attachments.isNotEmpty()) line("Attached", message.attachments.joinToString { it.name })
            if (repository != null) RevisionControls(message, repository, close)
            val raw = message.text.ifBlank { message.replyText }
            if (raw.isNotBlank()) {
                Text("Original text", style = MaterialTheme.typography.titleSmall)
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                    SelectionContainer { Text(raw, Modifier.padding(16.dp), style = io.github.ichiro786.nodandroid.ui.theme.NodMono) }
                }
            }
        }
    }
}

/** Reactions sit just under the message they belong to. Yours is tinted; Nod's carries its face. */
@Composable
internal fun ReactionPills(message: Message, groups: List<ReactionGroup>, react: ((String) -> Unit)?) {
    if (groups.isEmpty()) return
    val mine = message.role == "user"
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = if (mine) 0.dp else ReplyGutter), horizontalArrangement =
        Arrangement.spacedBy(6.dp, if (mine) Alignment.End else Alignment.Start)) {
        groups.forEach { group ->
            val label = "${group.emoji}, ${group.who}" + if (group.waiting) ", saving" else ""
            val body: @Composable () -> Unit = {
                Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(group.emoji, style = MaterialTheme.typography.bodyLarge)
                    if (group.nod) NodAvatar(NodState.Idle, Modifier.size(16.dp), animated = false)
                    if (group.actors.size > 1) Text("${group.actors.size}", style = MaterialTheme.typography.labelLarge)
                }
            }
            val shape = MaterialTheme.shapes.large
            val fill = if (group.mine) colors.secondaryContainer else colors.surfaceContainerHigh
            val modifier = Modifier.alpha(if (group.waiting) .6f else 1f).semantics { contentDescription = label }
            if (react == null) Surface(modifier, shape = shape, color = fill, content = body)
            else Surface({ react(group.emoji) }, modifier.semantics { role = Role.Button }, shape = shape, color = fill, content = body)
        }
    }
}
