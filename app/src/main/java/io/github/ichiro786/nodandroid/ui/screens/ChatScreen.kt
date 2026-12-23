package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import io.github.ichiro786.nodandroid.ui.theme.transcriptEdges
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.ui.components.frosted
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.ichiro786.nodandroid.ui.components.NodAvatar
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import androidx.compose.ui.text.style.TextDecoration
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import io.github.ichiro786.nodandroid.data.*

@Composable
internal fun ChatScreen(home: Home, repository: NodRepository, padding: PaddingValues, prefill: String?,
    consumed: () -> Unit, tasks: () -> Unit, chats: () -> Unit,
    openModels: () -> Unit, openSettings: () -> Unit, openArtifacts: () -> Unit, requestedFile: Attachment?, consumedFile: () -> Unit, openChannel: (String) -> Unit, openDiscovery: (String) -> Unit,
) {
    var handoff by remember(repository.remote, home.botId) { mutableStateOf<String?>(null) }
    handoff?.let { HandoffViewer(it, repository) { handoff = null } }
    val list = rememberLazyListState()
    val haze = rememberHazeState()
    val audio = rememberNodAudio()
    var openedFile by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val openFile: (Attachment) -> Unit = remember {
        { openedFile = arrayListOf(it.id, it.name, it.mimeType.orEmpty()) }
    }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var file by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    LaunchedEffect(requestedFile) {
        if (requestedFile != null) {
            file = arrayListOf(requestedFile.id, requestedFile.name, requestedFile.mimeType.orEmpty())
            consumedFile()
        }
    }
    val systemLinks = LocalUriHandler.current
    val openProposal by rememberUpdatedState(openDiscovery)
    val origin = home.origin
    val links = remember(systemLinks, origin) {
        object : UriHandler {
            override fun openUri(uri: String) {
                origin?.let { artifactLinkId(uri, it) }?.let { openFile(Attachment(it, "Artifact")); return }
                val id = origin?.let { discoveryId(uri, it) }
                if (id != null) {
                    openProposal(id)
                    return
                }
                val target = if (origin == null) uri
                    else runCatching { java.net.URI(origin).resolve(uri).toString() }.getOrNull()
                if (target != null && runCatching { java.net.URI(target).scheme?.lowercase() }.getOrNull() in
                    setOf("http", "https", "mailto", "tel")) runCatching { systemLinks.openUri(target) }
            }
        }
    }
    var reply by rememberSaveable(home.cleared) { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    var lastSuccess by remember { mutableIntStateOf(home.success) }
    LaunchedEffect(home.success) {
        if (home.success > lastSuccess) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        lastSuccess = home.success
    }
    var mediaBusy by remember { mutableStateOf(false) }
    LaunchedEffect(prefill, home.canSend, mediaBusy) {
        if (prefill != null && home.canSend && !mediaBusy) {
            val value = prefill + draft.text
            draft = TextFieldValue(value, TextRange(value.length))
            reply = null
            focus.requestFocus()
            keyboard?.show()
            consumed()
        }
    }
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val messages = remember(home.messages, home.outgoing) {
        (home.messages + home.outgoing).distinctBy { it.id }.asReversed()
    }
    val structure = home.streams
    val entries = remember(messages, structure) { chatEntries(messages, structure) }
    val offset = (if (home.phoneOffer != null) 1 else 0) + (if (home.failedTurn != null) 1 else 0) + (if (home.verification.isNotEmpty()) 1 else 0)
    val atBottom by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 } }
    var unread by rememberSaveable(home.cleared) { mutableStateOf<String?>(null) }
    var latest by rememberSaveable(home.cleared) { mutableStateOf(messages.firstOrNull()?.id) }
    var pinned by rememberSaveable(home.cleared) { mutableStateOf<String?>(null) }
    var selectedMessage by remember { mutableStateOf<String?>(null) }
    var speaking by remember(repository.remote, home.thread, home.botId, home.cleared) { mutableStateOf<ChatEntry?>(null) }
    var recent by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var highlight by remember { mutableStateOf<String?>(null) }
    val unreadIndex = remember(entries, unread) { entries.indexOfFirst { it.message.id == unread } }
    LaunchedEffect(messages.firstOrNull()?.id, atBottom) {
        val newest = messages.firstOrNull()?.id
        if (!atBottom && unread == null && newest != latest) unread = firstUnseen(messages.map { it.id }, latest)
        if (atBottom && !list.isScrollInProgress) unread = null
        latest = newest
    }
    LaunchedEffect(list) {
        snapshotFlow { atBottom && !list.isScrollInProgress }.collect { if (it) unread = null }
    }
    LaunchedEffect(highlight) {
        if (highlight != null) { delay(1600); highlight = null }
    }
    val context = LocalContext.current
    val jumpIndex = home.jump?.let { id -> entries.indexOfFirst { it.message.id == id } } ?: -1
    LaunchedEffect(home.jump, home.online, jumpIndex >= 0) {
        val target = home.jump ?: return@LaunchedEffect
        if (jumpIndex >= 0) {
            list.scrollToItem(offset + jumpIndex)
            highlight = target
        } else {
            if (!home.online) return@LaunchedEffect
            try {
                repository.jumpTo(target)
                return@LaunchedEffect
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "Message unavailable", Toast.LENGTH_SHORT).show()
            }
        }
        repository.consumedJump()
    }
    val brief = home.briefSchedules().firstOrNull()
    val deliveries = remember(home.schedules, home.runs, home.firstBriefIds, home.botId) { home.briefMessages() + home.firstBriefIds }
    val run = brief?.let { schedule -> schedule.lastRun ?: home.runs.find { it.scheduleId == schedule.id } }
    fun joins(newer: Message?, older: Message?): Boolean {
        fun eligible(m: Message) = m.id !in deliveries && m.turnId !in home.verification &&
            m.id !in home.failedSends && m.id !in home.submitting && m.plainBubble()
        return newer != null && older != null && eligible(newer) && eligible(older) && newer.joinsBubble(older)
    }
    val textEnabled = home.canQueue && !mediaBusy
    val canRead = home.verification.isEmpty() && !mediaBusy && handoff == null
    fun read(entry: ChatEntry) {
        if (!canRead) {
            Toast.makeText(context, "Reading is unavailable right now.", Toast.LENGTH_SHORT).show()
            return
        }
        audio.stop()
        speaking = entry
    }
    fun startReply(message: Message) {
        reply = message.id
        focus.requestFocus()
        keyboard?.show()
    }
    fun suggest(value: String) {
        if (!repository.safeInput(value)) return
        draft = TextFieldValue(value, TextRange(value.length))
        reply = null
        focus.requestFocus()
        keyboard?.show()
    }
    val density = LocalDensity.current
    var dock by remember { mutableStateOf(68.dp) }
    val top = padding.calculateTopPadding()
    val bottom = padding.calculateBottomPadding()
    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gutter = if (maxWidth < 350.dp) 10.dp else 14.dp
            val available = maxWidth - gutter * 2
            val clearance = bottom + dock
            LazyColumn(
                Modifier.fillMaxSize().transcriptEdges(top, clearance).hazeSource(haze), state = list, reverseLayout = true,
                contentPadding = PaddingValues(start = gutter, end = gutter, top = top + 14.dp, bottom = clearance + 14.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (home.verification.isNotEmpty()) item(key = "payment-status") {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val api = repository.remote
                        if (home.paymentRequests.isEmpty() || api == null) ChatNotice(paymentNotice)
                        else home.paymentRequests.forEach { request ->
                            key(request.id) { PaymentCard(request, api, home.refreshCount) }
                        }
                    }
                }
                home.failedTurn?.let { turn ->
                    item(key = "failed:${turn.id}") {
                        val retry = retryMessage(turn, home.messages)
                        RecoveryCard(replyIssue(turn.error), openModels, openSettings,
                            retry?.takeIf { home.canSend && !home.refusesCode(it.text) }?.let { message ->
                                { repository.tryAgain(message) }
                            })
                    }
                }
                home.phoneOffer?.let { offer ->
                    item(key = "phone-offer") { PhoneOfferCard(offer, repository, openChannel) }
                }
                itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                    val original = entry.message
                    val message = if (original.id in home.pendingReactions)
                        original.withMyReaction(home.pendingReactions[original.id]) else original
                    val older = unread != message.id && joins(message, entries.getOrNull(index + 1)?.message)
                    val previous = entries.getOrNull(index - 1)?.message
                    val newer = unread != previous?.id && joins(previous, message)
                    val tint by animateColorAsState(if (highlight == message.id) colors.primaryContainer
                        else androidx.compose.ui.graphics.Color.Transparent, label = "Original message")
                    val opacity by animateFloatAsState(if (selectedMessage == null || selectedMessage == message.id)
                        1f else .36f, label = "Dim other messages")
                    Column(Modifier.fillMaxWidth().animateItem().graphicsLayer { alpha = opacity }
                        .then(if (selectedMessage != null && selectedMessage != message.id) Modifier.blur(5.dp) else Modifier)
                        .padding(top = if (older) 4.dp else 12.dp)
                        .background(tint, MaterialTheme.shapes.large), verticalArrangement = Arrangement.spacedBy(6.dp)) row@{
                        if (entry.streaming) {
                            Bubble(available, streaming = true) {
                                val rendered = streamText(repository, message).orEmpty()
                                if (rendered.isBlank()) ThinkingIndicator()
                                else LiveReply(rendered, links)
                            }
                            if (canRead && speaking?.key != entry.key && message.turnId !in home.background) {
                                TextButton({ read(entry) }) { Text("Read live reply") }
                            }
                            return@row
                        }
                        if (message.id == unread) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                HorizontalDivider(Modifier.weight(1f), color = colors.primary)
                                Text("NEW", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                                HorizontalDivider(Modifier.weight(1f), color = colors.primary)
                            }
                        }
                        val date = message.dateLabel()
                        if (date != null && date != entries.getOrNull(index + 1)?.message?.dateLabel()) {
                            Surface(Modifier.align(Alignment.CenterHorizontally), shape = MaterialTheme.shapes.extraLarge,
                                color = colors.surfaceContainer) {
                                Text(date, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        val quote = remember(message, messages, home.bot?.name) {
                            if (message.computerOnly || message.unsupported) null
                            else message.replyQuote(messages, home.bot?.name ?: "Nod")
                        }
                        val quoteBlock: @Composable () -> Unit = {
                            if (quote != null && message.turnId !in home.verification) {
                                var missing by remember(quote.id) { mutableStateOf(false) }
                                ReplyQuoteRow(quote, Modifier, missing) {
                                    scope.launch {
                                        try { repository.jumpTo(quote.id) }
                                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                        catch (_: Exception) { missing = true }
                                    }
                                }
                            }
                        }
                        val canReply = message.answerChoices == null && !message.pending && message.id !in home.hidden &&
                            message.turnId !in home.verification && message.id !in home.failedSends
                        val react: ((String) -> Unit)? = if (message.row == ChatRow.Reply && canReply &&
                            home.canSend && !home.needsYou && "react:${message.id}" !in home.submitting) {
                            { emoji ->
                                if (emoji != message.reaction) recent = ArrayList((listOf(emoji) + recent).take(64))
                                repository.react(message, emoji)
                            }
                        } else null
                        @Composable fun Actions(content: @Composable () -> Unit) {
                            if (message.turnId in home.verification) {
                                content()
                                return
                            }
                            MessageActions(message, selectedMessage == message.id, { active ->
                                if (active) selectedMessage = message.id
                                else if (selectedMessage == message.id) selectedMessage = null
                            }, reply = if (canReply && textEnabled) ({ startReply(message) }) else null,
                                pinned = pinned == message.id,
                                pin = { pinned = if (pinned == message.id) null else message.id },
                                unread = { unread = message.id },
                                read = { read(entry) },
                                recent = recent, react = react, content = content)
                            ReactionPills(message, react)
                        }
                        if (message.row == ChatRow.Approval) quoteBlock()
                        when (message.row) {
                            ChatRow.Unsupported -> ChatNotice(unsupportedNotice)
                            ChatRow.ComputerOnly -> {
                                if (message.text.isNotBlank()) ReplyText(message.text, links)
                                ChatNotice(approvalNotice(message.approval?.title?.takeIf(::safeApprovalText).orEmpty()))
                            }
                            ChatRow.Approval -> ApprovalCard(message, home, repository)
                            ChatRow.User -> {
                                val text = message.displayText ?: message.text
                                Actions {
                                    ReplySwipe(textEnabled && canReply, { startReply(message) }) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            if (text.isNotBlank() || message.attachments.isEmpty() || quote != null) {
                                                Bubble(available, older, newer, mine = true) {
                                                    quoteBlock()
                                                    if (text.isNotBlank() || message.attachments.isEmpty())
                                                        Text(text.ifBlank { unsupportedMessage }, style = MaterialTheme.typography.bodyLarge)
                                                }
                                            }
                                            ChatAttachments(message.attachments, repository, audio, openFile)
                                        }
                                    }
                                }
                                if (message.id in home.failedSends) {
                                    Text(home.failures[message.id].orEmpty(), color = colors.error)
                                    FilledTonalButton({
                                        if (message.text.clearsChat()) confirmClear = true
                                        else repository.send(message.text, message.replyToMessageId, message.id, message.attachments, message.mentions.orEmpty())
                                    },
                                        enabled = home.canSend && home.canPostDraft(message) && message.id !in home.submitting) { Text("Retry send") }
                                    TextButton({ repository.discardDraft(message.id) }) { Text("Discard unsent message") }
                                } else if (message.id in home.submitting) {
                                    Text("Sending…", Modifier.align(Alignment.End), color = colors.onSurfaceVariant)
                                }
                            }
                            ChatRow.Reply -> {
                                if (!older) message.speakerName?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, Modifier.padding(start = 10.dp), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                                }
                                val card = remember(message) { message.card() }
                                val content: @Composable () -> Unit = {
                                    val text = message.replyText
                                    if (text.isBlank() || message.id in deliveries) quoteBlock()
                                    if (text.isNotBlank()) {
                                        val problem = message.issue
                                        if (problem != null) RecoveryCard(problem, openModels, openSettings,
                                            if (home.canContinue(message) && !mediaBusy) ({ repository.continueReply(message) }) else null)
                                        else if (message.id in deliveries) ReplyText(text, links)
                                        else ReplySwipe(textEnabled && canReply, { startReply(message) }) {
                                            Bubble(available, older, newer) { quoteBlock(); ReplyText(text, links) }
                                        }
                                    }
                                    if (card != null) Presentation(card, repository, links)
                                    home.handoffs[message.id]?.takeIf { it == message.turnId && wireUuid.matches(it) }?.let { turn ->
                                        Button({ handoff = turn }, enabled = home.online) { Text("Take control") }
                                    }
                                    ChatAttachments(message.attachments, repository, audio, openFile)
                                    if (text.isBlank() && card == null && message.id !in home.handoffs && message.answerChoices == null &&
                                        message.suggestions == null && message.attachments.isEmpty()) ChatNotice(unsupportedNotice)
                                    if (message.answerChoices != null) ChoicesCard(message, home, repository)
                                    val suggestions = message.suggestions?.tasks.orEmpty().ifEmpty {
                                        if (message.id in deliveries && message.answerChoices == null)
                                            listOf(Suggestion("What’s urgent?"), Suggestion("Plan my day"))
                                        else emptyList()
                                    }
                                    SuggestionsRow(suggestions, textEnabled && draft.text.isBlank(), ::suggest)
                                }
                                Actions {
                                    if (message.id in deliveries) Brief(message.createdAt) { content() }
                                    else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
                                }
                                if (message.openQuestion && home.canAnswer(message)) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (canRead && speaking?.key != entry.key && remember(message) { message.questionSpeech() != null }) {
                                            TextButton({ read(entry) }) { Text("Read question aloud") }
                                        }
                                        TextButton({ repository.dismiss(message.id) }) { Text("Dismiss question") }
                                    }
                                }
                                message.passBot()?.takeIf { message.turnId !in home.verification && message.id !in home.answered }?.let { bot ->
                                    val recipient = home.bots.find { it.id == bot }
                                    if (recipient != null) {
                                        TextButton({ repository.pass(message.id) }, enabled = home.online && message.id !in home.submitting) {
                                            Text("Send to ${recipient.name}")
                                        }
                                        home.failures[message.id]?.let {
                                            Text(it)
                                            TextButton({ repository.selectChat(bot) }) { Text("Open bot") }
                                        }
                                    }
                                }
                                if (message.issue == null && home.canContinue(message)) {
                                    FilledTonalButton({ repository.continueReply(message) }, enabled = !mediaBusy) {
                                        Text("Try again")
                                    }
                                }
                                ProgressOrError(home, "react:${message.id}")
                            }
                        }
                        if (!newer && message.turnId !in home.verification &&
                            message.id !in deliveries && message.id !in home.failedSends && message.id !in home.submitting) {
                            messageTime(message.createdAt)?.let { time ->
                                val mine = message.role == "user"
                                Text(if (mine && home.outgoing.none { it.id == message.id }) "$time · Sent" else time, Modifier.align(if (mine) Alignment.End else Alignment.Start)
                                    .padding(start = if (mine) 0.dp else 10.dp),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (brief != null && messages.none { it.id == run?.messageId }) item {
                    Brief(run?.createdAt) {
                        val preview = run?.error?.let { replyIssue(it).title } ?: run?.messageText ?: run?.messagePreview
                        when {
                            preview.isNullOrBlank() -> Text(if (brief.enabled) "No brief posted yet." else "This brief is paused.")

                            else -> ReplyText(preview, links)
                        }
                    }
                }
                if (home.tasks.any { it.status == "done" } || home.messages.any { it.approval != null }) {
                    item(key = "alerts-opt-in") { AlertOptions(prompt = true) }
                }
                if (home.earlier) item {
                    OutlinedButton(repository::history, Modifier.fillMaxWidth(), enabled = !home.paging && home.online) {
                        Text(if (home.paging) "Loading…" else "Load earlier messages")
                    }
                }
                if (messages.isEmpty() && home.streams.active.isEmpty() && home.verification.isEmpty() && brief == null) item {
                    Text(when {
                        home.online -> "What can I help with?"
                        home.error != null -> "Chat unavailable"
                        else -> "Connecting to Nod…"
                    },
                        color = colors.onBackground, style = MaterialTheme.typography.headlineLarge)
                    if (home.online) {
                        Text(if ("Scheduled" in home.listErrors) "Couldn’t load schedules." else "No morning brief yet.")
                        SuggestionsRow(listOf(Suggestion("Plan my day"), Suggestion("What needs my attention?")), textEnabled && draft.text.isBlank(), ::suggest)
                    }
                }
            }
            if (!atBottom || unreadIndex >= 0) {
                Row(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = clearance + 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (unreadIndex >= 0) {
                        FilledTonalButton({
                            scope.launch { list.animateScrollToItem(offset + unreadIndex) }
                        }) { Text("Jump to new") }
                    }
                    FloatingActionButton({ scope.launch { list.animateScrollToItem(0); unread = null } }) {
                        BadgedBox(badge = {
                            if (unreadIndex >= 0) Badge { Text((unreadIndex + 1).toString()) }
                        }) { Icon(Icons.Default.KeyboardArrowDown, "Latest messages") }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = bottom)
            .onSizeChanged { dock = with(density) { it.height.toDp() } }) {
            speaking?.let { target ->
                val current = entries.firstOrNull { it.key == target.key }
                val message = current?.message
                val text = when {
                    message == null -> null
                    current?.streaming == true -> streamText(repository, message)
                    message.openQuestion -> message.questionSpeech()
                    message.row == ChatRow.User -> message.displayText ?: message.text
                    message.row == ChatRow.Reply -> message.replyText
                    else -> null
                }
                val allowed = canRead && audio.active == null && when {
                    message == null -> target.streaming && target.message.turnId !in home.background
                    message.turnId != target.message.turnId || message.id in home.hidden -> false
                    !target.streaming && message.id != target.message.id -> false
                    target.streaming && message.turnId in home.background -> false
                    target.message.openQuestion && !message.openQuestion -> false
                    message.openQuestion && !home.canAnswer(message) -> false
                    else -> text != null && repository.safeInput(text)
                }
                if (allowed) key(target) {
                    ChatSpeech(text, complete = current?.streaming == false) { speaking = null }
                } else LaunchedEffect(target) { speaking = null }
            }
            pinned?.let { id ->
                val index = entries.indexOfFirst { it.message.id == id }
                if (index >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({
                        scope.launch { list.animateScrollToItem(offset + index); highlight = id }
                    }, Modifier.weight(1f)) {
                        val message = entries[index].message
                        Text("Pinned · " + (message.displayText ?: message.replyText).ifBlank { "Attachment" },
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    TextButton({ pinned = null }) { Text("Unpin") }
                }
            }
            home.bot?.let { bot ->
                TextButton(chats, Modifier.align(Alignment.CenterHorizontally)) { Text("Chatting with ${bot.name} ▾") }
            }
            val pending = entries.indexOfFirst { it.message.pending && it.message.id !in home.answered && it.message.id !in home.hidden }
            val waiting = messages.count { it.pending && it.id !in home.answered && it.id !in home.hidden } + home.verification.size
            val waitingTasks = home.tasks.count { it.status == "needs_you" }
            if (waiting + waitingTasks > 0) {
                FilledTonalButton({
                    if (home.verification.isNotEmpty()) scope.launch { list.animateScrollToItem(0) }
                    else if (pending >= 0) scope.launch { list.animateScrollToItem(offset + pending) }
                    else tasks()
                }, Modifier.align(Alignment.CenterHorizontally)) { Text("Review · ${waiting + waitingTasks} waiting") }
            }
            ComposerLine(reply, "Reply quote") { id ->
                val target = messages.find { it.id == id }
                val author = if (target?.role == "user") "yourself" else target?.speakerName ?: home.bot?.name ?: "Nod"
                Surface(Modifier.padding(horizontal = 12.dp), shape = MaterialTheme.shapes.large, color = colors.secondaryContainer) {
                    Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text("Replying to $author", style = MaterialTheme.typography.labelLarge)
                            (target?.displayText ?: target?.replyText)?.takeIf { it.isNotBlank() }?.let {
                                Text(remember(it) { quoteText(it) }, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        TextButton({ reply = null }) { Text("Cancel") }
                    }
                }
            }
            home.failures["stop"]?.let { Text(it, color = colors.error) }
            ChatComposer(home, repository, haze, focus, draft, { draft = it }, reply, { mediaBusy = it },
                attachment = file?.let { Attachment(it[0], it[1], it.getOrNull(2)?.ifEmpty { null }) },
                changeAttachment = { file = it?.let { value -> arrayListOf(value.id, value.name, value.mimeType.orEmpty()) } },
                openArtifacts = openArtifacts, confirmClear = { confirmClear = true }) {
                draft = TextFieldValue()
                reply = null
                if (atBottom) scope.launch { list.scrollToItem(0) }
            }
        }
    }
    openedFile?.let { parts ->
        repository.library?.let { library ->
            AttachmentSheet(library, Attachment(parts[0], parts[1], parts[2].ifEmpty { null })) { openedFile = null }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear chat?") },
            text = { Text("This sends /clear to Nod and starts the main chat fresh.") },
            confirmButton = {
                TextButton({ if (repository.clearChat()) confirmClear = false },
                    enabled = home.botId == null && home.canSend && !mediaBusy) { Text("Clear chat") }
            },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun streamText(repository: NodRepository, message: Message): String? {
    fun text(home: Home) = home.streams.active[message.streamId.orEmpty()]?.takeIf { it.turn == message.turnId }?.text
    val updates = remember(repository, message.streamId, message.turnId) {
        repository.home.map { text(it) }.distinctUntilChanged().throttleLatest(StreamRenderMs)
    }
    return updates.collectAsStateWithLifecycle(null).value
}

@Composable
private fun SuggestionsRow(suggestions: List<Suggestion>, enabled: Boolean, suggest: (String) -> Unit) {
    if (suggestions.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEachIndexed { index, suggestion ->
            val value = suggestion.request?.takeIf { it.isNotBlank() } ?: suggestion.title
            if (index == 0) FilledTonalButton({ suggest(value) }, enabled = enabled, shape = MaterialTheme.shapes.small) {
                Text(suggestion.title)
            } else OutlinedButton({ suggest(value) }, enabled = enabled, shape = MaterialTheme.shapes.small) {
                Text(suggestion.title)
            }
        }
    }
}

@Composable
private fun LiveReply(target: String, links: UriHandler) {
    val motion = rememberCoroutineScope().coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor != 0f
    val latest by rememberUpdatedState(target)
    // Enter with the existing text, even if the row left composition while reading history.
    val text by produceState(target, motion) {
        snapshotFlow { latest }.collect {
            while (value != latest) {
                value = if (motion) revealNext(value, latest) else latest
                if (value != latest) withFrameNanos { }
            }
        }
    }
    val parts = remember(text) { streamParts(text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.dropLast(1).forEach { ReplyText(it, links) }
        val tail = parts.last()
        if (tail.isNotEmpty()) ReplyText(tail + " ▎", links)
    }
}

@Composable
internal fun ReplyText(text: String, links: UriHandler) {
    val blocks = remember(text) { replyBlocks(text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            val language = block.language
            if (language == null) MarkdownBody(block.body, links)
            else {
                val clipboard = LocalClipboardManager.current
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(language, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            TextButton({ clipboard.setText(AnnotatedString(block.body)) }) { Text("Copy code") }
                        }
                        Text(block.body, Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 14.dp),
                            style = NodMono, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBody(text: String, links: UriHandler) {
    CompositionLocalProvider(LocalUriHandler provides links) {
        if (text.all { it.isLetterOrDigit() || it in " ,.!?… ▎" }) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
        } else {
            val c = MaterialTheme.colorScheme
            val ink = LocalContentColor.current
            val type = MaterialTheme.typography
            val body = type.bodyLarge.copy(color = ink)
            val code = NodMono.copy(color = c.onSurface)
            Column {
                Markdown(
                    content = text,
                    colors = markdownColor(text = ink, codeBackground = c.surfaceContainerLowest,
                        inlineCodeBackground = c.surfaceContainerHighest, dividerColor = c.outlineVariant,
                        tableBackground = c.surfaceContainer),
                    typography = markdownTypography(
                        h1 = type.headlineSmall.copy(color = ink), h2 = type.titleLarge.copy(color = ink),
                        h3 = type.titleMedium.copy(color = ink), h4 = type.titleMedium.copy(color = ink),
                        h5 = type.titleSmall.copy(color = ink), h6 = type.titleSmall.copy(color = ink),
                        text = body, paragraph = body, quote = body, list = body, bullet = body, ordered = body,
                        table = body.copy(color = c.onSurface), code = code, inlineCode = code,
                        link = body.copy(color = c.primary, textDecoration = TextDecoration.Underline),
                    ),
                )
            }
        }
    }
}

@Composable
private fun ChoicesCard(message: Message, home: Home, repository: NodRepository) {
    val choices = message.answerChoices ?: return
    val id = message.id
    val interaction = message.interaction
    val receipt = home.answered[id] ?: message.choiceAnswer?.text
    if (!receipt.isNullOrBlank()) {
        ApprovalReceiptRow("Question", ApprovalReceipt(receipt, ReceiptKind.Answered))
        return
    }
    val locked = !message.openQuestion
    val enabled = home.canAnswer(message)
    var selected by remember(id) { mutableStateOf(emptyList<String>()) }
    var custom by remember(id) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.options.forEach { option ->
                val checked = option.id in (if (locked) message.selectedIds else selected)
                val role = if (choices.multiple) Role.Checkbox else Role.RadioButton
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .toggleable(checked, enabled = enabled, role = role) {
                        selected = when {
                            checked -> selected - option.id
                            choices.multiple -> selected + option.id
                            else -> listOf(option.id)
                        }
                        if (!choices.multiple) custom = ""
                    }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (choices.multiple) Checkbox(checked, null, enabled = enabled)
                    else RadioButton(checked, null, enabled = enabled)
                    Text(option.caption)
                }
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
                val answer = choices.answer(selected, custom)
                if (answer == null && custom.isNotBlank()) {
                    Text(if (custom.clearsChat()) "A chat command can’t be used as an answer." else "Shorten your answer.",
                        color = MaterialTheme.colorScheme.error)
                }
                Button({ repository.choose(id, selected, custom) }, enabled = enabled && answer != null) {
                    Text("Submit")
                }
                ProgressOrError(home, id)
            }
        }
    }
}

@Composable
internal fun ProgressOrError(home: Home, id: String) {
    if (id in home.submitting) WorkLoading()
    home.failures[id]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Bubble(
    available: androidx.compose.ui.unit.Dp, older: Boolean = false, newer: Boolean = false,
    mine: Boolean = false, streaming: Boolean = false, body: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.Dp>()
    val top by animateDpAsState(if (older) 4.dp else 20.dp, motion, label = "Older corner")
    val bottom by animateDpAsState(if (newer) 4.dp else 8.dp, motion, label = "Newer corner")
    val shape = if (mine) RoundedCornerShape(20.dp, top, bottom, 20.dp)
        else RoundedCornerShape(top, 20.dp, 20.dp, bottom)
    val cap = if (mine) minOf(420.dp, available * .88f) else minOf(580.dp, available)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(Modifier.widthIn(max = cap.coerceAtLeast(0.dp)), shape = shape,
            color = if (mine) colors.primary else colors.surfaceContainerLow.copy(alpha = .52f),
            contentColor = if (mine) colors.onPrimary else colors.onSurface,
            border = if (!mine && colors.background == androidx.compose.ui.graphics.Color.Black)
                androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant) else null) {
            Column(Modifier.padding(horizontal = if (mine) 16.dp else 10.dp, vertical = if (mine) 11.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { body() }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun ThinkingIndicator() {
    LoadingIndicator(Modifier.size(20.dp))
}
