package io.github.ichiro786.nodandroid.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Message

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MessageActions(
    message: Message, selected: Boolean, select: (Boolean) -> Unit, reply: (() -> Unit)?,
    pinned: Boolean, pin: () -> Unit, unread: () -> Unit, read: (String) -> Unit,
    recent: List<String>, react: ((String) -> Unit)?, content: @Composable () -> Unit,
) {
    val mine = message.role == "user"
    val text = if (mine) message.displayText ?: message.text else message.replyText
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    var anchor by remember { mutableStateOf(IntOffset.Zero) }
    var picker by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val lift by animateFloatAsState(if (selected) 1.025f else 1f, spatial, label = "Lift message")
    fun open(point: IntOffset) {
        anchor = point
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        focus.clearFocus()
        keyboard?.hide()
        select(true)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.graphicsLayer { scaleX = lift; scaleY = lift }
            .semantics { onLongClick("Message options") { open(IntOffset.Zero); true } }
            .pointerInput(message.id) {
                detectTapGestures(onLongPress = { open(IntOffset(it.x.toInt(), it.y.toInt())) })
            }) {
            content()
        }
        if (selected) Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { anchor }) {
            DisposableEffect(message.id) { onDispose { select(false) } }
            var drag by remember { mutableStateOf<Float?>(null) }
            val slide by animateFloatAsState(drag ?: 0f, spatial, label = "Settle options")
            val pop = remember { Animatable(.8f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, spatial) }
            DropdownMenu(true, { select(false) }, shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.widthIn(max = 320.dp).heightIn(max = 408.dp)
                    .graphicsLayer { translationX = drag ?: slide }.pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragStart = { drag = 0f },
                        onDragEnd = {
                            if (kotlin.math.abs(drag ?: 0f) > 56.dp.toPx()) select(false)
                            drag = null
                        }, onDragCancel = { drag = null },
                        onHorizontalDrag = { _, amount -> drag = (drag ?: 0f) + amount })
                }) {
                if (react != null) {
                    FlowRow(Modifier.padding(horizontal = 8.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
                        quickReactions(message.reaction, recent).forEach { emoji ->
                            val active = message.reaction == emoji
                            FilledTonalIconToggleButton(active, { select(false); react(emoji) },
                                modifier = Modifier.semantics {
                                    contentDescription = if (active) "Remove $emoji reaction" else "React with $emoji"
                                }) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                        }
                        FilledTonalIconButton({ select(false); picker = true }) {
                            Icon(Icons.Default.Add, "All emoji")
                        }
                    }
                }
                messageTime(message.createdAt)?.let {
                    Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (reply != null) DropdownMenuItem({ Text("Reply") }, { select(false); reply() })
                if (text.isNotBlank()) {
                    DropdownMenuItem({ Text("Copy") }, { select(false); clipboard.setText(AnnotatedString(text)) })
                    DropdownMenuItem({ Text("Select text") }, { select(false); selecting = true })
                    DropdownMenuItem({ Text("Share") }, {
                        select(false)
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        runCatching { context.startActivity(Intent.createChooser(send, "Share message")) }
                            .onFailure { Toast.makeText(context, "Couldn’t share message", Toast.LENGTH_SHORT).show() }
                    })
                    DropdownMenuItem({ Text("Read aloud") }, { select(false); read(text) })
                }
                DropdownMenuItem({ Text(if (pinned) "Unpin" else "Pin in this chat") }, { select(false); pin() })
                DropdownMenuItem({ Text("Mark unread") }, { select(false); unread() })
            }
        }
    }
    if (picker && react != null) EmojiSheet(recent.distinct(), { picker = false }) { picker = false; react(it) }
    if (selecting) AlertDialog(onDismissRequest = { selecting = false },
        title = { Text("Select text") },
        text = { SelectionContainer { Text(text, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = { TextButton({ selecting = false }) { Text("Done") } })
}

@Composable
internal fun ReactionPills(message: Message, react: ((String) -> Unit)?) {
    val counts = remember(message.reactions, message.reaction) {
        val emoji = message.reactions.map { it.reaction }.toMutableList()
        if (message.reactions.none { it.actor == "user" }) message.reaction?.let { emoji.add(it) }
        emoji.groupingBy { it }.eachCount()
    }
    if (counts.isEmpty()) return
    val mine = message.role == "user"
    Row(Modifier.fillMaxWidth().padding(start = if (mine) 0.dp else 48.dp, end = if (mine) 12.dp else 0.dp)
        .offset(y = (-12).dp), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        counts.forEach { (emoji, count) ->
            val color = if (message.reaction == emoji) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            Surface(onClick = { react?.invoke(emoji) }, enabled = react != null,
                shape = MaterialTheme.shapes.extraLarge, color = color, shadowElevation = 1.dp) {
                Text("$emoji $count", Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}
