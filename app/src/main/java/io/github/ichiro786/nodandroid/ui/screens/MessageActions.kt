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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.window.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.stateDescription
import io.github.ichiro786.nodandroid.data.*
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
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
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
    var bubbleOffset by remember { mutableStateOf(IntOffset.Zero) }
    var anchor by remember { mutableStateOf(IntOffset.Zero) }
    var picker by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val lift by animateFloatAsState(if (selected) 1.025f else 1f, spatial, label = "Lift message")
    fun open(point: IntOffset) {
        anchor = bubbleOffset + point
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        focus.clearFocus()
        keyboard?.hide()
        select(true)
    }
    val latestReact by rememberUpdatedState(react)
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.onPlaced { coordinates ->
            val origin = coordinates.positionInParent()
            bubbleOffset = IntOffset(origin.x.toInt(), origin.y.toInt())
        }.graphicsLayer { scaleX = lift; scaleY = lift }
            .semantics { onLongClick("Message options") { open(IntOffset.Zero); true } }
            .pointerInput(message.id, react != null) {
                detectTapGestures(onDoubleTap = if (react == null) null else ({ latestReact?.invoke("👍") }),
                    onLongPress = { open(IntOffset(it.x.toInt(), it.y.toInt())) })
            }) {
            content()
        }
        if (selected) {
            DisposableEffect(message.id) { onDispose { select(false) } }
            val margin = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.roundToPx() }
            val colors = MaterialTheme.colorScheme
            val pop = remember { Animatable(.82f) }
            var drag by remember { mutableFloatStateOf(0f) }
            val slide by animateFloatAsState(drag, spatial, label = "Settle options")
            LaunchedEffect(Unit) { pop.animateTo(1f, spatial) }
            Popup(popupPositionProvider = MessagePosition(anchor, margin),
                onDismissRequest = { select(false) }, properties = PopupProperties(focusable = true)) {
                Surface(Modifier.padding(8.dp).widthIn(max = 316.dp).heightIn(max = 360.dp)
                    .graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                        translationX = if (drag != 0f) drag else slide
                    }.pointerInput(message.id) {
                        detectHorizontalDragGestures(onDragEnd = {
                            if (kotlin.math.abs(drag) > 56.dp.toPx()) select(false)
                            drag = 0f
                        }, onDragCancel = { drag = 0f }) { _, amount -> drag += amount }
                    }, shape = MaterialTheme.shapes.extraLarge, shadowElevation = 8.dp,
                    color = colors.surfaceContainerHigh) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (react != null) {
                            FlowRow(Modifier.fillMaxWidth().background(colors.surfaceContainerLowest, MaterialTheme.shapes.large)
                                .padding(4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                                quickReactions(message.reaction, recent).forEach { emoji ->
                                    val active = message.reaction == emoji
                                    FilledTonalIconToggleButton(active, { select(false); react(emoji) },
                                        modifier = Modifier.size(48.dp).semantics {
                                            contentDescription = if (active) "Remove $emoji reaction" else "React with $emoji"
                                        }) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                                }
                                IconButton({ select(false); picker = true }, Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Add, "All emoji")
                                }
                            }
                        }
                        if (text.isNotBlank()) {
                            Row(Modifier.fillMaxWidth()) {
                                if (reply != null) OptionTile("Reply", Icons.AutoMirrored.Filled.ArrowBack) { select(false); reply() }
                                OptionTile("Copy", Icons.Default.List) {
                                    select(false)
                                    clipboard.setText(AnnotatedString(text))
                                }
                                OptionTile("Select", Icons.Default.Edit) { select(false); selecting = true }
                                OptionTile("Share", Icons.Default.Share) {
                                    select(false)
                                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                                    runCatching { context.startActivity(Intent.createChooser(send, "Share message")) }
                                        .onFailure { Toast.makeText(context, "Couldn’t share message", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                        Row(Modifier.fillMaxWidth()) {
                            if (text.isBlank() && reply != null) OptionTile("Reply", Icons.AutoMirrored.Filled.ArrowBack) { select(false); reply() }
                            if (text.isNotBlank()) OptionTile("Read aloud", Icons.Default.PlayArrow) { select(false); read(text) }
                            OptionTile(if (pinned) "Unpin" else "Pin", Icons.Default.Star) { select(false); pin() }
                            OptionTile("Mark unread", Icons.Default.MailOutline) { select(false); unread() }
                        }
                    }
                }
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
private fun RowScope.OptionTile(label: String, icon: ImageVector, click: () -> Unit) {
    Surface(click, Modifier.weight(1f).heightIn(min = 60.dp), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

internal data class MessagePosition(val touch: IntOffset, val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset {
        val point = anchorBounds.topLeft + touch
        val above = point.y - popupContentSize.height - margin
        val y = if (above >= margin) above else point.y + margin
        fun fit(position: Int, limit: Int): Int {
            val available = limit.coerceAtLeast(0)
            val inset = margin.coerceAtMost(available / 2)
            return position.coerceIn(inset, available - inset)
        }
        return IntOffset(fit(point.x - popupContentSize.width / 2, windowSize.width - popupContentSize.width),
            fit(y, windowSize.height - popupContentSize.height))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReactionPills(message: Message, react: ((String) -> Unit)?) {
    val grouped = remember(message.reactions, message.reaction) { message.reactionActors() }
    if (grouped.isEmpty()) return
    var inspect by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp).offset(y = (-16).dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp,
            if (message.role == "user") Alignment.End else Alignment.Start)) {
        grouped.forEach { (emoji, actors) ->
            key(emoji) {
                val selected = "user" in actors
                val scale = remember { Animatable(.8f) }
                val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
                LaunchedEffect(selected) { scale.animateTo(1f, spring) }
                Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).combinedClickable(
                    onClick = { if (react != null) react(emoji) else inspect = emoji },
                    onLongClickLabel = "Show reactions", onLongClick = { inspect = emoji },
                ).semantics { stateDescription = if (selected) "You reacted" else "Reaction" },
                    contentAlignment = Alignment.Center) {
                    Surface(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
                        shape = CircleShape, color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant)) {
                        Text("$emoji  ${actors.size}", Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
        }
    }
    inspect?.let { emoji ->
        WorkSheet("Reactions", { inspect = null }) {
            grouped[emoji].orEmpty().forEach { actor ->
                Text("$emoji   " + when (actor) {
                    "user" -> "You"
                    "assistant" -> "Nod"
                    else -> "Unknown participant"
                }, Modifier.padding(vertical = 12.dp))
            }
        }
    }
}
