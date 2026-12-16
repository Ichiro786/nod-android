package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import io.github.ichiro786.nodandroid.ui.bottomPadding
import androidx.compose.foundation.layout.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.ui.components.frosted
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.ichiro786.nodandroid.ui.components.NodAvatarStill
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import io.github.ichiro786.nodandroid.data.*

internal const val desktop = "Finish this on your computer"
private const val unsupportedMessage = "Open this on your computer"

/** A chat notice's words: a short [title] saying what to do, and the [reason] it's shown, if known. */
internal data class NoticeText(val title: String, val reason: String? = null)

internal val paymentNotice = NoticeText("This payment needs your computer", "Enter the card security code there.")
internal fun approvalNotice(title: String) =
    NoticeText("This approval needs your computer", title.ifBlank { "An action Nod can’t confirm here." })
internal val unsupportedNotice = NoticeText(unsupportedMessage, "This message can’t be shown on your phone.")
internal fun failedTurnNotice(error: String?) =
    NoticeText("Nod couldn’t finish this request", error?.takeIf { it.isNotBlank() })
// Fits the status pill (a 40 dp button plus 6 dp above and below) and the chat switcher alike.
private val StatusSlotHeight = 52.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ChatScreen(home: Home, repository: NodRepository, padding: PaddingValues, prefill: String?,
    consumed: () -> Unit, tasks: () -> Unit, chats: () -> Unit,
    openArtifacts: () -> Unit, requestedFile: Attachment?, consumedFile: () -> Unit, openLink: (String) -> Unit,
) {
    val list = rememberLazyListState()
    val haze = rememberHazeState()
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var file by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    LaunchedEffect(requestedFile) {
        if (requestedFile != null) {
            file = arrayListOf(requestedFile.id, requestedFile.name)
            consumedFile()
        }
    }
    // Server links such as /settings/models are relative: NodLinkRouter resolves them against the paired
    // server and opens the matching screen. The system handler never sees a relative URI.
    val currentOpenLink by rememberUpdatedState(openLink)
    val links = remember {
        object : UriHandler {
            override fun openUri(uri: String) {
                runCatching { currentOpenLink(uri) }
            }
        }
    }
    var reply by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    var lastSuccess by remember { mutableIntStateOf(home.success) }
    LaunchedEffect(home.success) {
        if (home.success > lastSuccess) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        lastSuccess = home.success
    }
    LaunchedEffect(prefill, home.canSend) {
        if (prefill != null && home.canSend) {
            val value = prefill + draft.text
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
    val motion = MaterialTheme.motionScheme
    val scope = rememberCoroutineScope()
    // A search jump shows the server's window around the result instead of the latest messages.
    val window = home.jumpWindow
    val messages = (window ?: (home.messages + home.outgoing)).filterNot { it.id in home.dismissed }.asReversed()
    val loaded = if (window == null) home.messages else home.messages + window
    val botName = home.bot?.name ?: "Nod"
    val audio = rememberNodAudio()
    // Saveable, so the Save a copy picker can hand its result back after the activity is recreated.
    var openedFile by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    // Remembered so rows that pass it along don't recompose for a new lambda (P6).
    val open: (Attachment) -> Unit = remember {
        { tapped: Attachment -> openedFile = arrayListOf(tapped.id, tapped.name, tapped.mimeType.orEmpty()) }
    }
    var confirmClear by remember { mutableStateOf(false) }
    // The live failed-turn notice belongs to the latest messages, not to an earlier window.
    val failedTurn = home.failedTurn.takeIf { window == null }
    // Rows above the first message in the reversed list.
    val lead = (if (home.verification.isNotEmpty()) 1 else 0) + (if (failedTurn != null) 1 else 0)
    val brief = home.briefSchedules().firstOrNull()
    val deliveries = remember(home.schedules, home.runs, home.firstBriefIds, home.botId) { home.briefMessages() + home.firstBriefIds }
    val run = brief?.let { schedule -> schedule.lastRun ?: home.runs.find { it.scheduleId == schedule.id } }
    var mediaBusy by remember { mutableStateOf(false) }
    val textEnabled = home.canSend && !mediaBusy
    fun suggest(value: String) {
        if (!repository.safeInput(value)) return
        draft = TextFieldValue(value, TextRange(value.length))
        reply = null
        focus.requestFocus()
        keyboard?.show()
    }
    val entries = chatEntries(messages, home.streams)
    fun scrollTo(id: String): Boolean {
        val index = entries.indexOfFirst { it.message.id == id }
        if (index < 0) return false
        scope.launch { list.animateScrollToItem(lead + index) }
        return true
    }
    // A search result: scroll once its row is in the list. A loaded one needs no window, so the jump ends there.
    LaunchedEffect(home.jumpTarget, window) {
        val target = home.jumpTarget ?: return@LaunchedEffect
        scrollTo(target)
        if (window == null) repository.leaveJump()
    }
    // Resolved in layout: the composer sits on the keyboard, or above the pill nav when the keyboard is closed.
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize().bottomPadding(padding)) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().hazeSource(haze), state = list, reverseLayout = true,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        ) {
            if (home.verification.isNotEmpty()) item { ChatNotice(paymentNotice, NodIcons.Card) }
            failedTurn?.let { turn ->
                item(key = "failed:${turn.id}") {
                    // Try again only when the message that started the turn is known: it's sent again as a new message.
                    val retry = retryMessage(turn, home.messages)
                    ChatNotice(failedTurnNotice(turn.error), NodIcons.Alert, NoticeTone.Error,
                        action = retry?.let { "Try again" },
                        actionEnabled = retry != null && home.canSend && !home.refusesCode(retry.text),
                        onAction = { if (retry != null) repository.tryAgain(retry) })
                }
            }
            // Streams and messages share one keyed list, so a finished reply keeps its row and composition.
            itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                val message = entry.message
                Column(Modifier.fillMaxWidth().animateItem(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val date = message.dateLabel()
                    if (date != null && date != entries.getOrNull(index + 1)?.message?.dateLabel()) {
                        Surface(Modifier.align(Alignment.CenterHorizontally), shape = MaterialTheme.shapes.extraLarge,
                            color = colors.surfaceContainer) {
                            Text(date, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    when (message.row) {
                        ChatRow.Unsupported -> ChatNotice(unsupportedNotice)
                        ChatRow.ComputerOnly -> {
                            if (message.text.isNotBlank()) ReplyText(message.text, links)
                            ChatNotice(approvalNotice(message.approval?.title.orEmpty()))
                        }
                        ChatRow.Approval -> ApprovalCard(message, home, repository)
                        ChatRow.User -> {
                            message.replyQuote(loaded, botName)?.let { quote ->
                                // Tapping scrolls to the quoted message, or loads the messages around it.
                                ReplyQuoteRow(quote, Modifier.align(Alignment.End)) {
                                    if (!scrollTo(quote.id)) repository.jumpTo(quote.id)
                                }
                            }
                            val text = message.displayText ?: message.text
                            val sent = remember(message.createdAt) { messageTime(message.createdAt) }
                            var showTime by remember(message.id) { mutableStateOf(false) }
                            if (text.isNotBlank() || message.attachments.isEmpty()) {
                                val bubble = RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp)
                                // Long-press (or tap) shows when it was sent; a message still on the phone has no time yet.
                                Surface(Modifier.align(Alignment.End).widthIn(max = 480.dp).fillMaxWidth(.84f).clip(bubble)
                                    .combinedClickable(enabled = sent != null, onClickLabel = "Show time",
                                        onLongClickLabel = "Show time", onLongClick = { showTime = !showTime },
                                        onClick = { showTime = !showTime }),
                                    shape = bubble, color = colors.primary) {
                                    Text(text.ifBlank { unsupportedMessage }, Modifier.padding(16.dp))
                                }
                            }
                            if (showTime && sent != null) Text("Sent $sent", Modifier.align(Alignment.End),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            ChatAttachments(message.attachments, repository, audio, open, Modifier.align(Alignment.End))
                            if (message.id in home.failedSends) {
                                Text(home.failures[message.id].orEmpty(), color = colors.error)
                                TextButton({ repository.send(message.text, message.replyToMessageId, message.id, message.attachments) },
                                    enabled = home.canSend && message.id !in home.submitting) { Text("Retry send") }
                            } else if (message.id in home.submitting) {
                                Text("Sending…", Modifier.align(Alignment.End), color = colors.onSurfaceVariant)
                            }
                        }
                        ChatRow.Reply -> {
                            val card = remember(message) { message.card() }
                            val content: @Composable () -> Unit = {
                                // A live row's text comes from [NodRepository.replies], read only here, so a delta
                                // recomposes this row alone. Same ReplyText call site either way: the row carries on.
                                val text = if (entry.streaming) streamingText(message.streamId.orEmpty(), repository.replies)
                                    else message.replyText
                                if (text.isNotBlank()) ReplyText(text, links)
                                if (card != null) Presentation(card, repository, links)
                                ChatAttachments(message.attachments, repository, audio, open)
                                if (text.isBlank() && card == null && message.answerChoices == null &&
                                    message.suggestions == null && message.attachments.isEmpty()) ChatNotice(unsupportedNotice)
                                if (message.answerChoices != null) ChoicesCard(message, home, repository)
                                val suggestions = message.suggestions?.tasks.orEmpty().ifEmpty {
                                    if (message.id in deliveries && message.answerChoices == null)
                                        listOf(Suggestion("What’s urgent?"), Suggestion("Plan my day"))
                                    else emptyList()
                                }
                                SuggestionsRow(suggestions, textEnabled && draft.text.isBlank(), ::suggest)
                            }
                            var actions by remember(message.id) { mutableStateOf(false) }
                            var menu by remember(message.id) { mutableStateOf(false) }
                            val canReply = message.answerChoices == null && !message.pending && !entry.streaming
                            val canDismiss = message.dismissible && !entry.streaming
                            val sent = remember(message.createdAt) { messageTime(message.createdAt) }
                            // Tap shows Reply and reactions; long-press opens the message menu, headed by its time.
                            Box(Modifier.combinedClickable(enabled = canReply || canDismiss || sent != null,
                                onClickLabel = if (canReply) "Reply or react" else null,
                                onLongClickLabel = "More actions", onLongClick = { menu = true },
                                onClick = { if (canReply) actions = !actions })) {
                                if (message.id in deliveries) Brief(message.createdAt) { content() }
                                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Drawn once: no clock or transitions per row, so scrolling never redraws it.
                                    NodAvatarStill(Modifier.size(28.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
                                }
                                DropdownMenu(menu, { menu = false }, shape = MaterialTheme.shapes.large) {
                                    sent?.let { time ->
                                        // Information only: disabled, so it reads as a label rather than an action.
                                        DropdownMenuItem(text = { Text("Sent $time") }, onClick = {}, enabled = false,
                                            leadingIcon = { Icon(NodIcons.Clock, null) })
                                        if (canReply || canDismiss) HorizontalDivider()
                                    }
                                    if (canReply) DropdownMenuItem(text = { Text("Reply") }, enabled = textEnabled, onClick = {
                                        menu = false
                                        reply = message.id
                                        focus.requestFocus()
                                    })
                                    if (canDismiss) DropdownMenuItem(text = { Text("Dismiss") },
                                        enabled = home.online && "dismiss:${message.id}" !in home.submitting,
                                        onClick = { menu = false; repository.dismiss(message) })
                                }
                            }
                            ProgressOrError(home, "dismiss:${message.id}")
                            if (canReply && (actions || message.reaction != null)) {
                                Row(Modifier.padding(start = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton({ reply = message.id; focus.requestFocus() }, enabled = textEnabled) { Text("Reply") }
                                    (listOf("👍", "❤️", "👎") + listOfNotNull(message.reaction)).distinct().forEach { emoji ->
                                        IconToggleButton(message.reaction == emoji, { repository.react(message, emoji) },
                                            enabled = home.canSend && !home.needsYou && "react:${message.id}" !in home.submitting) {
                                            val active = message.reaction == emoji
                                            Surface(shape = MaterialTheme.shapes.medium,
                                                color = if (active) colors.secondaryContainer else colors.surface) {
                                                Text(emoji, Modifier.padding(6.dp))
                                            }
                                        }
                                    }
                                }
                                ProgressOrError(home, "react:${message.id}")
                            }
                        }
                    }
                }
            }
            if (brief != null && messages.none { it.id == run?.messageId }) item {
                Brief(run?.createdAt) {
                    val preview = run?.messageText ?: run?.messagePreview
                    when {
                        preview.isNullOrBlank() -> Text(if (brief.enabled) "No brief posted yet." else "This brief is paused.")
                        else -> ReplyText(preview, links)
                    }
                }
            }
            // Paging extends the latest messages, so it waits until the owner is back from a search window.
            if (home.earlier && window == null) item {
                OutlinedButton(repository::history, Modifier.fillMaxWidth(), enabled = !home.paging && home.online) {
                    Text(if (home.paging) "Loading…" else "Load earlier messages")
                }
            }
            if (messages.isEmpty() && home.verification.isEmpty() && brief == null) item {
                Text(if (home.online) "What can I help with?" else "Connecting to Nod…",
                    color = colors.onBackground, style = MaterialTheme.typography.headlineLarge)
                if (home.online) {
                    Text(if ("Scheduled" in home.listErrors) "Couldn’t load schedules." else "No morning brief yet.")
                    SuggestionsRow(listOf(Suggestion("Plan my day"), Suggestion("What needs my attention?")), textEnabled && draft.text.isBlank(), ::suggest)
                }
            }
        }
        val pending = entries.indexOfFirst { !it.streaming && it.message.pending && it.message.id !in home.answered }
        val waiting = messages.count { it.pending && it.id !in home.answered } + home.verification.size
        val waitingTasks = home.tasks.count { it.status == "needs_you" }
        val active = home.working || waiting + waitingTasks > 0
        // One fixed-height slot above the composer: the chat switcher, or this chat's status while it runs or waits.
        // Toggling Working swaps the slot's content in place, so the list above never resizes or slides.
        AnimatedContent(
            targetState = active,
            modifier = Modifier.fillMaxWidth().heightIn(min = StatusSlotHeight),
            transitionSpec = {
                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) using null
            },
            contentAlignment = Alignment.Center,
            label = "Chat status slot",
        ) { showStatus ->
            Box(Modifier.fillMaxWidth().heightIn(min = StatusSlotHeight), contentAlignment = Alignment.Center) {
                if (showStatus) {
                    // Counts only this chat's own turn and items waiting in this conversation.
                    val running = if (home.working) maxOf(home.turns.size, 1) else 0
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        .frosted(haze, MaterialTheme.shapes.extraLarge).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatMark()
                        val needs = waiting + waitingTasks
                        Text(listOfNotNull("$running running".takeIf { running > 0 }, "$needs ${if (needs == 1) "needs" else "need"} you".takeIf { needs > 0 })
                            .joinToString(" · "), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
                        if (home.stoppable) TextButton(repository::stop, enabled = "stop" !in home.submitting,
                            contentPadding = PaddingValues(4.dp)) { Text("Stop") }
                        if (needs > 0) Button({
                            if (home.verification.isNotEmpty()) scope.launch { list.animateScrollToItem(0) }
                            else if (pending >= 0) scope.launch {
                                // Streams are rows of [entries], so [pending] already counts them.
                                list.animateScrollToItem(lead + pending)
                            }
                            else tasks()
                        }, colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer), contentPadding = PaddingValues(horizontal = 14.dp)) {
                            Text("Review")
                        }
                    }
                } else {
                    // Still reachable from the drawer while the slot shows status.
                    home.bot?.let { bot -> TextButton(chats) { Text("Chatting with ${bot.name} ▾") } }
                    // Clear chat is Nod's /clear command, which applies to the main chat only.
                    if (home.botId == null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
                        var overflow by remember { mutableStateOf(false) }
                        IconButton({ overflow = true }) { Icon(Icons.Default.MoreVert, "More chat options") }
                        DropdownMenu(overflow, { overflow = false }, shape = MaterialTheme.shapes.large) {
                            DropdownMenuItem(text = { Text("Clear chat") }, enabled = home.canSend && messages.isNotEmpty(),
                                onClick = { overflow = false; confirmClear = true })
                        }
                    }
                }
            }
        }
        if (window != null) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Showing an earlier message", Modifier.weight(1f), color = colors.onSurfaceVariant)
                TextButton(repository::leaveJump) { Text("Back to latest") }
            }
        }
        if ("jump" in home.submitting) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        home.failures["jump"]?.let { error ->
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(error, Modifier.weight(1f), color = colors.error)
                TextButton(repository::leaveJump) { Text("OK") }
            }
        }
        if (reply != null) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Replying to ${home.bot?.name ?: "Nod"}", Modifier.weight(1f), color = colors.onSurfaceVariant)
                TextButton({ reply = null }) { Text("Cancel") }
            }
        }
        home.failures["stop"]?.let { Text(it, color = colors.error) }
        ChatComposer(home, repository, haze, focus, draft, { draft = it }, reply, { mediaBusy = it },
            attachment = file?.let { Attachment(it[0], it[1]) },
            changeAttachment = { file = it?.let { value -> arrayListOf(value.id, value.name) } },
            openArtifacts = openArtifacts) {
            draft = TextFieldValue()
            reply = null
        }
    }
    openedFile?.let { saved ->
        val attachment = Attachment(saved[0], saved[1], saved[2].ifEmpty { null })
        repository.library?.let { library -> AttachmentSheet(library, attachment) { openedFile = null } }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear chat?") },
        text = { Text("Sends /clear to Nod. The main chat starts fresh and earlier messages no longer show here.") },
        confirmButton = {
            TextButton({ confirmClear = false; repository.clearChat() }, enabled = home.canSend) { Text("Clear chat") }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}

/** The message a user reply answers, quoted above the bubble. */
@Composable
private fun ReplyQuoteRow(quote: ReplyQuote, modifier: Modifier, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, modifier = modifier.widthIn(max = 420.dp), shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer) {
        Row(Modifier.height(IntrinsicSize.Min).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(colors.primary, RoundedCornerShape(2.dp)))
            Column {
                Text(quote.author?.let { "Replying to $it" } ?: "Replying to an earlier message",
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                quote.excerpt?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SuggestionsRow(suggestions: List<Suggestion>, enabled: Boolean, suggest: (String) -> Unit) {
    if (suggestions.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEachIndexed { index, suggestion ->
            val value = suggestion.request?.takeIf { it.isNotBlank() } ?: suggestion.title
            if (index == 0) FilledTonalButton({ suggest(value) }, enabled = enabled, shape = MaterialTheme.shapes.extraSmall) {
                Text(suggestion.title)
            } else OutlinedButton({ suggest(value) }, enabled = enabled, shape = MaterialTheme.shapes.extraSmall) {
                Text(suggestion.title)
            }
        }
    }
}

/**
 * A streaming reply's text, updated at most every [StreamRenderMs] (the newest text always lands), so Markdown
 * re-parses about ten times a second instead of on every 16 ms delta frame. The saved reply replaces it in full.
 */
@Composable
private fun streamingText(streamId: String, replies: StateFlow<Map<String, String>>): String {
    val text by produceState(replies.value[streamId].orEmpty(), streamId, replies) {
        replies.mapNotNull { it[streamId] }.distinctUntilChanged().throttleLatest(StreamRenderMs).collect { value = it }
    }
    return text
}

@Composable
private fun ReplyText(text: String, links: UriHandler) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, LocalUriHandler provides links) {
        Markdown(content = text)
    }
}

/** The shared [Notice] (icon, title, reason, action) for a chat [NoticeText]; computer-only by default. */
@Composable
private fun ChatNotice(
    text: NoticeText, icon: ImageVector = NodIcons.Monitor, tone: NoticeTone = NoticeTone.Info,
    action: String? = null, actionEnabled: Boolean = true, onAction: (() -> Unit)? = null,
) = Notice(text.title, text.reason, icon, tone, action, actionEnabled, onAction)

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
internal fun ProgressOrError(home: Home, id: String) {
    if (id in home.submitting) LinearProgressIndicator(Modifier.fillMaxWidth())
    home.failures[id]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
