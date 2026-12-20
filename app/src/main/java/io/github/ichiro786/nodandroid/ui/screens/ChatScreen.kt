package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.ui.components.frosted
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import io.github.ichiro786.nodandroid.ui.GrowSpot
import io.github.ichiro786.nodandroid.ui.NodLinkRouter
import io.github.ichiro786.nodandroid.ui.bottomPadding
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
import com.mikepenz.markdown.model.State as MarkdownState
import com.mikepenz.markdown.model.parseMarkdownFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.text.style.TextDecoration
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import io.github.ichiro786.nodandroid.data.*

internal const val paymentNotice = "This payment needs your computer: enter the card security code there"
internal fun approvalNotice(title: String) = "This approval needs your computer: ${title.ifBlank { "an action Nod can’t confirm here" }}"
internal const val desktop = "Finish this on your computer"
private const val unsupportedMessage = "Open this on your computer"

@Composable
internal fun ChatScreen(home: Home, repository: NodRepository, padding: PaddingValues, prefill: String?,
    consumed: () -> Unit, tasks: () -> Unit, chats: () -> Unit,
    openArtifacts: () -> Unit, requestedFile: Attachment?, consumedFile: () -> Unit, openDiscovery: (String) -> Unit,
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
    val systemLinks = LocalUriHandler.current
    val links = remember(systemLinks, home.origin, openDiscovery) { object : UriHandler {
        override fun openUri(uri: String) {
            val origin = home.origin
            val id = origin?.let { discoveryId(uri, it) }
            // Server links such as /settings/models are relative; resolve them against the paired server.
            val target = NodLinkRouter.webUrl(uri, origin)
            if (id != null) openDiscovery(id) else if (target != null) try {
                systemLinks.openUri(target)
            } catch (_: Exception) {
                // No app can open this link; ignore rather than crash the chat.
            }
        }
    } }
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
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val messages = remember(home.messages, home.outgoing) { (home.messages + home.outgoing).asReversed() }
    val entries = remember(messages, home.streams) { chatEntries(messages, home.streams) }
    val notices = (if (home.failedTurn == null) 0 else 1) + (if (home.verification.isEmpty()) 0 else 1)
    val latest = entries.firstOrNull()?.key
    val pinned by remember {
        derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 && !list.isScrollInProgress }
    }
    if (latest != null && pinned && home.jump == null) {
        LaunchedEffect(latest, notices) { list.requestScrollToItem(0) }
    }
    LaunchedEffect(home.jump) {
        val target = home.jump ?: return@LaunchedEffect
        val index = entries.indexOfFirst { !it.streaming && it.message.id == target }
        if (index >= 0) list.scrollToItem(notices + index)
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
    var mediaBusy by remember { mutableStateOf(false) }
    val textEnabled = home.canSend && !mediaBusy
    fun suggest(value: String) {
        if (!repository.safeInput(value)) return
        draft = TextFieldValue(value, TextRange(value.length))
        reply = null
        focus.requestFocus()
        keyboard?.show()
    }
    ChatLayout(padding, transcript = { controlsHeight ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gutter = if (maxWidth < 350.dp) 12.dp else 16.dp
            val available = maxWidth - gutter * 2
            LazyColumn(
                Modifier.fillMaxSize().hazeSource(haze), state = list, reverseLayout = true,
                contentPadding = remember(padding, gutter, controlsHeight) {
                    object : PaddingValues by PaddingValues(horizontal = gutter) {
                        override fun calculateTopPadding() = padding.calculateTopPadding()
                        override fun calculateBottomPadding() = padding.calculateBottomPadding() + controlsHeight.value + 12.dp
                    }
                },
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (home.verification.isNotEmpty()) item { Column(Modifier.padding(top = 12.dp)) { Notice(paymentNotice) } }
                home.failedTurn?.let { turn ->
                    item(key = "failed:${turn.id}") {
                        Notice(turn.error?.takeIf { it.isNotBlank() } ?: "Nod couldn’t finish this request.", error = true)
                    }
                }
                itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                    val message = entry.message
                    val previous = entries.getOrNull(index + 1)?.message
                    val older = joins(message, previous)
                    val newer = joins(entries.getOrNull(index - 1)?.message, message)
                    val spot = remember { GrowSpot() }
                    var actions by remember(message.id) { mutableStateOf<TransformOrigin?>(null) }
                    val canAct = !entry.streaming && message.turnId !in home.verification && !message.pending &&
                        message.answerChoices == null && (message.row == ChatRow.User || message.row == ChatRow.Reply)
                    val open = { actions = spot.origin() ?: TransformOrigin.Center }
                    val menu = if (canAct) Modifier.onPlaced(spot::place).combinedClickable(
                        onClickLabel = "Message actions", onClick = open,
                        onLongClickLabel = "Message actions", onLongClick = open,
                    ) else Modifier
                    if (canAct) actions?.let { origin ->
                        MessageActions(message, home, textEnabled, origin, onDismiss = { actions = null },
                            onReply = { reply = message.id; focus.requestFocus(); keyboard?.show() },
                            onReact = { repository.react(message, it) })
                    }
                    Column(Modifier.fillMaxWidth().animateItem(fadeOutSpec = null).padding(top = if (older) 4.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val date = message.dateLabel()
                        if (date != null && date != previous?.dateLabel()) {
                            Surface(Modifier.align(Alignment.CenterHorizontally), shape = MaterialTheme.shapes.extraLarge,
                                color = colors.surfaceContainer) {
                                Text(date, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        message.replyTo?.takeUnless { message.computerOnly || message.unsupported || message.turnId in home.verification }?.let { ref ->
                            var missing by remember(ref.id) { mutableStateOf(false) }
                            FilledTonalButton({ scope.launch {
                                try { repository.jumpTo(ref.id) }
                                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                catch (_: Exception) { missing = true }
                            } }) { Text(if (missing) "Original unavailable" else "View original") }
                        }
                        when (message.row) {
                            ChatRow.Unsupported -> Notice(unsupportedMessage)
                            ChatRow.ComputerOnly -> {
                                if (message.text.isNotBlank()) ReplyText(message.text, links)
                                Notice(approvalNotice(message.approval?.title.orEmpty()))
                            }
                            ChatRow.Approval -> ApprovalCard(message, home, repository)
                            ChatRow.User -> {
                                Bubble(available, older, newer, mine = true, modifier = menu) {
                                    Text(message.menuText() ?: unsupportedMessage, style = MaterialTheme.typography.bodyLarge)
                                }
                                if (message.id in home.failedSends) {
                                    Text(home.failures[message.id].orEmpty(), color = colors.error)
                                    FilledTonalButton({ repository.send(message.text, message.replyToMessageId, message.id, message.attachments) },
                                        enabled = home.canSend && message.id !in home.submitting) { Text("Retry send") }
                                } else if (message.id in home.submitting) {
                                    Text("Sending…", Modifier.align(Alignment.End), color = colors.onSurfaceVariant)
                                }
                            }
                            ChatRow.Reply -> {
                                val card = remember(message) { message.card() }
                                val content: @Composable () -> Unit = {
                                    val text = message.replyText
                                    if (entry.streaming && text.isBlank()) {
                                        Bubble(available, streaming = true) { ThinkingIndicator() }
                                    } else if (text.isNotBlank()) {
                                        if (message.id in deliveries) ReplyText(text, links)
                                        else Bubble(available, older, newer, streaming = entry.streaming, modifier = menu) { ReplyText(text, links) }
                                    }
                                    if (card != null) Presentation(card, repository)
                                    message.attachments.forEach { Text(it.name, style = MaterialTheme.typography.labelLarge) }
                                    if (!entry.streaming && text.isBlank() && card == null && message.answerChoices == null &&
                                        message.suggestions == null && message.attachments.isEmpty()) Notice(unsupportedMessage)
                                    if (message.answerChoices != null) ChoicesCard(message, home, repository)
                                    val suggestions = message.suggestions?.tasks.orEmpty().ifEmpty {
                                        if (message.id in deliveries && message.answerChoices == null)
                                            listOf(Suggestion("What’s urgent?"), Suggestion("Plan my day"))
                                        else emptyList()
                                    }
                                    SuggestionsRow(suggestions, textEnabled && draft.text.isBlank(), ::suggest)
                                }
                                Box(if (message.id in deliveries || message.replyText.isBlank()) menu else Modifier) {
                                    if (message.id in deliveries) Brief(message.createdAt) { content() }
                                    else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
                                }
                                if (message.openQuestion && home.canAnswer(message)) {
                                    TextButton({ repository.dismiss(message.id) }) { Text("Dismiss question") }
                                }
                                message.passBot()?.takeIf { message.turnId !in home.verification && message.id !in home.answered }?.let { bot ->
                                    val recipient = home.bots.find { it.id == bot }
                                    if (recipient != null) {
                                        TextButton({ repository.pass(message.id) }, enabled = home.online && message.id !in home.submitting) {
                                            Text("Pass to ${recipient.name}")
                                        }
                                        home.failures[message.id]?.let {
                                            Text(it)
                                            TextButton({ repository.selectChat(bot) }) { Text("Open bot") }
                                        }
                                    }
                                }
                                if (canAct) {
                                    message.reaction?.let { Text(it, Modifier.padding(start = 36.dp)) }
                                    ProgressOrError(home, "react:${message.id}")
                                }
                            }
                        }
                        if (!newer && message.plainBubble() && message.turnId !in home.verification &&
                            message.id !in deliveries && message.id !in home.failedSends && message.id !in home.submitting) {
                            message.shortTime()?.let { time ->
                                val mine = message.role == "user"
                                Text(time, Modifier.align(if (mine) Alignment.End else Alignment.Start)
                                    .padding(start = if (mine) 0.dp else 36.dp),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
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
        }
    }) {
        home.bot?.let { bot ->
            TextButton(chats, Modifier.align(Alignment.CenterHorizontally)) { Text("Chatting with ${bot.name} ▾") }
        }
        val pending = entries.indexOfFirst { it.message.pending && it.message.id !in home.answered }
        val waiting = messages.count { it.pending && it.id !in home.answered } + home.verification.size
        val waitingTasks = home.tasks.count { it.status == "needs_you" }
        if (home.working || waiting + waitingTasks > 0) {
            // Counts only this chat's own turn and items waiting in this conversation.
            val running = if (home.working) maxOf(home.turns.size, 1) else 0
            Box(Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(Modifier.frosted(haze, MaterialTheme.shapes.extraLarge).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatMark()
                    val needs = waiting + waitingTasks
                    Text(listOfNotNull("$running running".takeIf { running > 0 }, "$needs ${if (needs == 1) "needs" else "need"} you".takeIf { needs > 0 })
                        .joinToString(" · "), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
                    if (home.stoppable) OutlinedButton(repository::stop, enabled = home.online && "stop" !in home.submitting,
                        contentPadding = PaddingValues(4.dp)) { Text("Stop", color = colors.error) }
                    if (needs > 0) Button({
                        if (home.verification.isNotEmpty()) scope.launch { list.animateScrollToItem(0) }
                        else if (pending >= 0) scope.launch { list.animateScrollToItem(notices + pending) }
                        else tasks()
                    }, colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer), contentPadding = PaddingValues(horizontal = 14.dp)) {
                        Text("Review")
                    }
                }
            }
        }
        if (reply != null) {
            Surface(Modifier.padding(horizontal = 12.dp), shape = MaterialTheme.shapes.small, color = colors.secondaryContainer) {
                Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Replying to ${home.bot?.name ?: "Nod"}", Modifier.weight(1f), color = colors.onSecondaryContainer)
                    TextButton({ reply = null }) { Text("Cancel") }
                }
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
}

@Composable
private fun ChatLayout(padding: PaddingValues, transcript: @Composable (State<androidx.compose.ui.unit.Dp>) -> Unit,
    controls: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val height = remember { mutableStateOf(68.dp) }
    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        transcript(height)
        Column(Modifier.align(Alignment.BottomCenter).bottomPadding(padding)
            .onSizeChanged { height.value = with(density) { it.height.toDp() } }, content = controls)
    }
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
private fun ReplyText(text: String, links: UriHandler) {
    CompositionLocalProvider(LocalUriHandler provides links) {
        if (text.all { it.isLetterOrDigit() || it in " ,.!?…" }) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
        } else {
            val c = MaterialTheme.colorScheme
            val ink = LocalContentColor.current
            val type = MaterialTheme.typography
            val body = type.bodyLarge.copy(color = ink)
            val code = NodMono.copy(color = c.onSurface)
            // The renderer's default loading slot is empty. Keep the last parsed prefix while more text arrives.
            val latest by rememberUpdatedState(text)
            val parsed by produceState<MarkdownState.Success?>(null) {
                snapshotFlow { latest }.throttleLatest(StreamRenderMs).collect { source ->
                    value = parseMarkdownFlow(source).first { it !is MarkdownState.Loading } as? MarkdownState.Success
                }
            }
            val ready = parsed?.takeIf { text.startsWith(it.content) }
            if (ready == null) {
                Text(text, style = body)
                return@CompositionLocalProvider
            }
            Markdown(
                state = ready,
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

@Composable
private fun Notice(text: String, error: Boolean = false) {
    val colors = if (error) CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        else CardDefaults.cardColors()
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors) {
        Text(text, Modifier.padding(20.dp), style = if (error) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium)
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
    if (id in home.submitting) WorkLoading()
    home.failures[id]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Bubble(
    available: androidx.compose.ui.unit.Dp, older: Boolean = false, newer: Boolean = false,
    mine: Boolean = false, streaming: Boolean = false, modifier: Modifier = Modifier, body: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val top by animateDpAsState(if (older) 6.dp else 22.dp, spring(.8f, 380f), label = "Older corner")
    val bottom by animateDpAsState(if (newer) 6.dp else 12.dp, spring(.8f, 380f), label = "Newer corner")
    val shape = if (mine) RoundedCornerShape(22.dp, top, bottom, 22.dp)
        else RoundedCornerShape(top, 22.dp, 22.dp, bottom)
    val cap = if (mine) minOf(320.dp, available * .8f) else minOf(520.dp, available - 36.dp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine) Box(Modifier.width(36.dp)) {
            if (!newer) NodAvatar(if (streaming) NodState.Thinking else NodState.Idle, Modifier.size(28.dp))
        }
        Surface(Modifier.widthIn(max = cap.coerceAtLeast(0.dp)), shape = shape,
            color = if (mine) colors.primary else colors.surfaceContainerHigh,
            contentColor = if (mine) colors.onPrimary else colors.onSurface,
            border = if (!mine && colors.background == androidx.compose.ui.graphics.Color.Black)
                androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant) else null) {
            Box(modifier.padding(horizontal = 14.dp, vertical = 9.dp)) { body() }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun ThinkingIndicator() {
    LoadingIndicator(Modifier.size(20.dp))
}
