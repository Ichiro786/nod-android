package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.graphics.graphicsLayer
import io.github.ichiro786.nodandroid.ui.dockShade
import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.ui.DockPadding
import io.github.ichiro786.nodandroid.ui.bottomPadding
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Close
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
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.frosted

@Composable
internal fun ChatScreen(home: Home, repository: NodRepository, padding: PaddingValues, prefill: String?,
    consumed: () -> Unit, tasks: () -> Unit, chats: () -> Unit,
    openArtifacts: () -> Unit, requestedFile: Attachment?, consumedFile: () -> Unit, openChannel: (String) -> Unit, openDiscovery: (String) -> Unit,
    openModels: () -> Unit, openUsage: () -> Unit, openTask: (String) -> Unit = {}, showMessageInfo: Boolean = false,
    openPrepared: (String) -> Unit = {},
    openPage: (String) -> Unit = {},
    handoff: String? = null,
    drafts: MutableMap<Pair<String?, String>, TextFieldValue>? = null,
) {
    val list = rememberLazyListState()
    val haze = rememberHazeState()
    val audio = rememberNodAudio()
    var openedFile by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val openFile: (Attachment) -> Unit = remember {
        { openedFile = arrayListOf(it.id, it.name, it.mimeType.orEmpty()) }
    }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // A quick switch should neither lose a draft nor put it in another bot's composer.
    val draftKey = home.botId to home.thread
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(drafts?.get(draftKey) ?: TextFieldValue()) }
    androidx.compose.runtime.DisposableEffect(drafts, draftKey) {
        onDispose {
            if (draft.text.isEmpty()) drafts?.remove(draftKey) else drafts?.set(draftKey, draft)
        }
    }
    LaunchedEffect(requestedFile) {
        if (requestedFile != null) {
            repository.uploads.add(requestedFile)
            consumedFile()
        }
    }
    val systemLinks = LocalUriHandler.current
    val openProposal by rememberUpdatedState(openDiscovery)
    val origin = home.origin
    var switching by remember(home.botId, home.cleared) { mutableStateOf<ModelSwitch?>(null) }
    val health by repository.health.collectAsStateWithLifecycle()
    val modelState = repository.models?.state?.collectAsStateWithLifecycle()?.value
    val snapshot = modelState?.snapshot
    val chosen = remember(home.bot, snapshot) { repository.chatModel() }
    val showTasks by rememberUpdatedState(tasks)
    val showArtifacts by rememberUpdatedState(openArtifacts)
    val showModels by rememberUpdatedState(openModels)
    val showUsage by rememberUpdatedState(openUsage)
    val showPage by rememberUpdatedState(openPage)
    val showPrepared by rememberUpdatedState(openPrepared)
    val linkApi = repository.remote
    var openedSite by remember(linkApi) { mutableStateOf<String?>(null) }
    if (linkApi != null) openedSite?.let { LinkConsent(linkApi, it) { openedSite = null } }
    val links = remember(systemLinks, origin, linkApi) {
        object : UriHandler {
            override fun openUri(uri: String) {
                // Bare www. and protocol-relative addresses become https; unsafe schemes never open.
                val trimmed = openableChatUrl(uri) ?: return
                if (!repository.safeInput(trimmed)) return
                origin?.let { artifactLinkId(trimmed, it) }?.let { openFile(Attachment(it, "Artifact")); return }
                origin?.let { preparedId(trimmed, it) }?.let { showPrepared(it); return }
                val id = origin?.let { discoveryId(trimmed, it) }
                if (id != null) {
                    openProposal(id)
                    return
                }
                val path = trimmed.substringBefore('?').substringBefore('#')
                if (!trimmed.contains("://")) {
                    when (val page = appPagePath(path)) {
                        "/tasks" -> showTasks()
                        "/artifacts" -> showArtifacts()
                        "/settings/models" -> showModels()
                        "/usage" -> showUsage()
                        null -> Unit
                        else -> showPage(page)
                    }
                    if (path.startsWith("/")) {
                        // A path on Nod's own host that is not an app page (a sign-in or connect
                        // page, say) opens in the browser instead of dying silently.
                        val base = origin?.takeIf { it.startsWith("https://") }
                        if (base != null) runCatching { systemLinks.openUri(base.trimEnd('/') + trimmed) }
                        return
                    }
                }
                val parsed = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return
                val scheme = parsed.scheme?.lowercase() ?: return
                if (scheme in setOf("http", "https") && parsed.rawUserInfo == null && !parsed.host.isNullOrBlank()) {
                    runCatching { systemLinks.openUri(trimmed) }.onSuccess { openedSite = linkApi?.pair?.linkOrigin(trimmed) }
                } else if (scheme in setOf("mailto", "tel")) {
                    runCatching { systemLinks.openUri(trimmed) }
                }
            }
        }
    }
    var reply by rememberSaveable(home.thread, home.botId, home.cleared) { mutableStateOf<String?>(null) }
    var quote by remember(home.thread, home.botId, home.cleared, reply) { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalHapticFeedback.current
    var lastSuccess by remember { mutableIntStateOf(home.success) }
    LaunchedEffect(home.success) {
        if (home.success > lastSuccess) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        lastSuccess = home.success
    }
    val mediaBusy = io.github.ichiro786.nodandroid.ui.components.LocalVoicePose.current.mediaBusy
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
    val messages = remember(home.messages, home.outgoing, home.failedSends, home.retryRoots) { timeline(home.messages, home.outgoing, home.failedSends, home.retryRoots) }
    val structure = home.streams
    val entries = remember(messages, structure, home.retryRoots) { chatEntries(messages, structure, home.retryRoots) }
    // Working is this chat's own turn. It has a row of its own until the reply starts to arrive.
    // What the host's ledger says each finished reply took. It arrives after the chat does, and only ever adds a line.
    val ledger = repository.work?.let { work -> workRead(work, home.refreshCount, keep = "trust") { work.trust() }.value }
    val receipts = remember(ledger) { ledger?.entries.orEmpty().mapNotNull { entry -> entry.messageId?.let { it to entry } }.toMap() }
    val steps = remember(repository.work) { mutableStateMapOf<String, Int>() }
    val runRow = when {
        home.phase == RunPhase.TimedOut -> "stalled"
        home.phase == RunPhase.Cancelled && home.stopped -> "stopped"
        home.replying && entries.firstOrNull()?.streaming != true -> "working"
        else -> null
    }
    val browserVisible = home.handoffTurn != null || home.browsing != null
    val browserMotion = updateTransition(browserVisible, label = "Browser activity")
    val browserRow = browserMotion.currentState || browserVisible
    var lastBrowser by remember(home.origin, home.thread, home.botId) { mutableStateOf<Home?>(null) }
    SideEffect { if (browserVisible) lastBrowser = home else if (!browserRow) lastBrowser = null }
    val offset = (if (browserRow) 1 else 0) + (if (runRow != null) 1 else 0) + (if (home.phoneOffer != null) 1 else 0) + (if (home.failedTurn != null) 1 else 0) + (if (home.verification.isNotEmpty()) 1 else 0)
    val atBottom by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 } }
    // At the bottom, stay there as rows arrive. Reading history, the list keeps its place: rows are keyed.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to atBottom }.collect { (moving, bottom) -> if (moving || bottom) follow = bottom }
    }
    val newestRow = browserRow.toString() + runRow.orEmpty() + entries.firstOrNull()?.key
    val lastRow = remember { arrayOf(newestRow) }
    SideEffect {
        if (lastRow[0] != newestRow) {
            lastRow[0] = newestRow
            if (follow && home.jump == null) list.requestScrollToItem(0)
        }
    }
    var unread by rememberSaveable(home.cleared) { mutableStateOf<String?>(null) }
    var latest by rememberSaveable(home.cleared) { mutableStateOf(messages.firstOrNull()?.id) }
    var pinned by rememberSaveable(home.cleared) { mutableStateOf<String?>(null) }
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
            m.id !in home.failedSends && m.id !in home.held && m.id !in home.submitting && m.plainBubble()
        return newer != null && older != null && eligible(newer) && eligible(older) && newer.joinsBubble(older)
    }
    val textEnabled = (home.canQueue || home.canHold) && !mediaBusy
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
        quote = null
        reply = message.id
        focus.requestFocus()
        keyboard?.show()
    }
    fun checkRetry(sent: Boolean) {
        if (!sent) Toast.makeText(context, "Couldn’t resend. Review the message and connection.", Toast.LENGTH_LONG).show()
    }
    fun resend(message: Message) {
        if (message.text.clearsChat()) confirmClear = true
        else checkRetry(repository.send(message.text, message.replyToMessageId, message.id, message.attachments, message.mentions.orEmpty(), quote = message.quotedText))
    }
    fun suggest(value: String) {
        if (!repository.safeInput(value)) return
        draft = TextFieldValue(value, TextRange(value.length))
        reply = null
        focus.requestFocus()
        keyboard?.show()
    }
    // The dock floats over the timeline. The scaffold measures it in the same pass as the list, so the keyboard and a
    // growing draft move the last message with them, never a frame behind.
    Scaffold(Modifier.widthIn(max = 640.dp).fillMaxSize(), containerColor = Color.Transparent,
        contentColor = colors.onBackground, contentWindowInsets = WindowInsets(0), bottomBar = {
        // Fade scrolling text before it reaches the floating controls, including the gaps beside the pill.
        // Draw outside the measured dock instead of adding height or another live blur.
        Column(Modifier.fillMaxWidth().dockShade(colors.surface).bottomPadding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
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
            val pending = entries.indexOfFirst { it.message.pending && it.message.id !in home.answered && it.message.id !in home.hidden }
            val waiting = messages.count { it.pending && it.id !in home.answered && it.id !in home.hidden } + home.verification.size
            val waitingTasks = home.tasks.count { it.status == "needs_you" }
            // Only what waits on the owner. Work in progress shows where it happens: in the chat, and behind the avatar.
            val needs = waiting + waitingTasks
            val motion = MaterialTheme.motionScheme
            // Once the computer is gone this count is only what was true before.
            AnimatedVisibility(home.awake && needs > 0, Modifier.align(Alignment.CenterHorizontally),
                enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
                // Hold the last count while it leaves.
                val shown = remember { mutableIntStateOf(needs) }.apply { if (needs > 0) intValue = needs }.intValue
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).frosted(haze, androidx.compose.foundation.shape.CircleShape, sheet = true, blur = false)
                    .heightIn(min = 48.dp).padding(start = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChatMark()
                    Text("$shown ${if (shown == 1) "needs" else "need"} you", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
                    Button({
                        if (home.verification.isNotEmpty()) scope.launch { list.animateScrollToItem(0) }
                        else if (pending >= 0) scope.launch { list.animateScrollToItem(offset + pending) }
                        else tasks()
                    }, colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer), contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Review") }
                }
            }
            ConversationNotices(home, repository)
            ComposerLine(reply, "Reply quote") { id ->
                val target = messages.find { it.id == id }
                val author = if (target?.role == "user") "yourself" else target?.speakerName ?: home.bot?.name ?: "Nod"
                Surface(Modifier.padding(horizontal = 12.dp), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                    Row(Modifier.heightIn(min = 40.dp).padding(start = 10.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(3.dp).height(20.dp).background(colors.primary, RoundedCornerShape(2.dp)))
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text("Replying to $author", style = MaterialTheme.typography.labelMedium, color = colors.primary, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            (quote ?: target?.displayText ?: target?.replyText)?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        if (target != null && target.quotable.isNotBlank()) QuoteButton(target) { quote = it }
                        IconButton({ reply = null }, Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, "Cancel reply", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            val warning = remember(snapshot, chosen, health) { snapshot?.warning(chosen, health) }
            ComposerLine(warning?.takeIf { home.online }, "Model warning") {
                ModelWarningRow(it, modelState?.busy == true, use = { choice -> repository.switchModel(choice, null) {} },
                    choose = { switching = ModelSwitch(null, null, null) })
            }
            ChatComposer(home, repository, haze, focus, draft, { draft = it }, reply,
                quote = quote, openArtifacts = openArtifacts, confirmClear = { confirmClear = true }) {
                draft = TextFieldValue()
                reply = null
                scope.launch { list.scrollToItem(0) }
            }
        }
    }) { inner ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gutter = if (maxWidth < 350.dp) 12.dp else 16.dp
            val available = maxWidth - gutter * 2
            LazyColumn(
                Modifier.fillMaxSize().hazeSource(haze), state = list, reverseLayout = true,
                contentPadding = remember(padding, inner, gutter) { DockPadding(padding, inner, gutter, 12.dp) },
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (browserRow) item(key = "browser-activity") {
                    val motion = MaterialTheme.motionScheme
                    browserMotion.AnimatedVisibility(visible = { it }, modifier = Modifier.animateItem(),
                        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
                        BrowserRow(if (browserVisible) home else lastBrowser ?: home, Modifier.padding(start = ReplyGutter, top = 12.dp))
                    }
                }
                // One key for every state of the run, so it changes in place instead of blinking out and in.
                if (runRow != null) item(key = "working") {
                    val placed = Modifier.animateItem().padding(top = 20.dp)
                    when (runRow) {
                        "working" -> WorkingRow(home, placed)
                        "stalled" -> StalledCard(home, repository, if (snapshot == null) null else ({
                            switching = ModelSwitch(snapshot.alternative(chosen, null, health), home.restartable(), null)
                        }), placed)
                        else -> Text(home.failures["stop"] ?: "Stopped. Nothing more is running in this chat.",
                            placed.padding(start = ReplyGutter), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (home.verification.isNotEmpty()) item(key = "payment-status") {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val api = repository.remote
                        if (home.paymentRequests.isEmpty() || api == null) ChatNotice(paymentNotice)
                        else home.paymentRequests.forEach { request ->
                            key(request.id) { PaymentCard(request, api, home.refreshCount, ledger, home.online,
                                skip = { repository.send("Skip this payment. Don’t buy it, and carry on with the rest.") }, stop = { repository.stop() }) }
                        }
                    }
                }
                home.failedTurn?.let { turn ->
                    item(key = "failed:${turn.id}") {
                        val retry = retryMessage(turn, home.messages)
                        val failure = remember(turn.error) { parseFailure(turn.error.orEmpty()) }
                        Column(Modifier.animateItem().padding(top = 20.dp)) {
                            FailureCard(failure, failure.modelName(snapshot), latest = true, canSwitch = snapshot != null,
                                retry = retry?.takeIf { home.canSend && !home.refusesCode(it.text) }?.let { message -> { checkRetry(repository.tryAgain(message)) } },
                                switchModel = { switching = ModelSwitch(snapshot?.alternative(chosen, failure.suggestion, health), retry, null) },
                                openModels = openModels, openUsage = openUsage)
                        }
                    }
                }
                home.phoneOffer?.let { offer ->
                    item(key = "phone-offer") { PhoneOfferCard(offer, repository, openChannel) }
                }
                itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
                    val message = entry.message
                    val older = unread != message.id && joins(message, entries.getOrNull(index + 1)?.message)
                    val previous = entries.getOrNull(index - 1)?.message
                    val newer = unread != previous?.id && joins(previous, message)
                    val tint by animateColorAsState(if (highlight == message.id) colors.secondaryContainer
                        else Color.Transparent, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Original message")
                    Column(Modifier.fillMaxWidth().animateItem()
                        .padding(top = if (older) 8.dp else 20.dp)
                        .background(tint, MaterialTheme.shapes.large), verticalArrangement = Arrangement.spacedBy(6.dp)) row@{
                        if (entry.streaming) {
                            val rendered = flowingText(streamText(repository, message).orEmpty())
                            if (rendered.isBlank()) ReplyPill("Writing")
                            else Bubble(available) { ReplyText(rendered, links, streaming = true) }
                            if (canRead && speaking?.key != entry.key && message.turnId !in home.background) {
                                TextButton({ read(entry) }, Modifier.padding(start = ReplyGutter - 12.dp)) { Text("Read live reply") }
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
                                Text(date, Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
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
                        val react: ((String) -> Unit)? = if (home.canReact(message) && "react:${message.id}" !in home.submitting) {
                            { emoji ->
                                if (emoji != home.ownReaction(message)) recent = ArrayList((listOf(emoji) + recent).take(64))
                                repository.react(message, emoji)
                            }
                        } else null
                        val groups = remember(message, home.reacting) { home.reactionGroups(message) }
                        @Composable fun Actions(content: @Composable () -> Unit) {
                            if (message.turnId in home.verification) {
                                content()
                                return
                            }
                            val failed = if (message.id !in home.failedSends && message.id !in home.held || message.id in home.submitting) null else FailedSend(
                                retry = if (home.canSend && message.id !in home.held) ({ resend(message) }) else null,
                                edit = { repository.discard(message.id); suggest(message.text) },
                                discard = { repository.discard(message.id) })
                            MessageActions(message, groups, home.ownReaction(message),
                                reply = if (canReply && textEnabled) ({ startReply(message) }) else null,
                                pinned = pinned == message.id,
                                pin = { pinned = if (pinned == message.id) null else message.id },
                                unread = { unread = message.id },
                                read = { read(entry) },
                                recent = recent, react = react, failed = failed, repository = repository, content = content)
                            ReactionPills(message, groups, react)
                            home.failures["react:${message.id}"]?.let {
                                Row(Modifier.padding(start = ReplyGutter), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Reaction not saved", Modifier.weight(1f, fill = false), color = colors.error, style = MaterialTheme.typography.bodySmall)
                                    if (react != null) TextButton({ repository.retryReaction(message) }) { Text("Retry") }
                                    TextButton({ repository.undoReaction(message.id) }) { Text("Undo") }
                                }
                            }
                        }
                        if (message.row == ChatRow.Approval) quoteBlock()
                        when (message.row) {
                            ChatRow.Unsupported -> ChatNotice(unsupportedNotice)
                            ChatRow.ComputerOnly -> {
                                if (message.text.isNotBlank()) ReplyText(message.text, links)
                                val approval = message.approval
                                val safeTitle = approval?.title?.takeIf(::safeApprovalText).orEmpty()
                                val settled = approval?.takeIf { it.state !in setOf("pending", "working") }
                                    ?.let { approvalReceipt(it.state, null, null) }
                                if (settled != null) ApprovalReceiptRow(safeTitle, settled)
                                else ChatNotice(approvalNotice(safeTitle))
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
                                                    val transcript = message.transcript
                                                    if (transcript != null) {
                                                        if (message.displayText == null) message.audioCaption?.takeIf { it.isNotBlank() }?.let {
                                                            Text(it, style = MaterialTheme.typography.bodyLarge)
                                                        }
                                                        Text("Voice message", style = MaterialTheme.typography.labelMedium)
                                                        if (transcript.isNotBlank()) Text(transcript, style = MaterialTheme.typography.bodyLarge)
                                                        else message.displayText?.takeIf { it.isNotBlank() }?.let { Text(it) }
                                                    } else if (text.isNotBlank() || message.attachments.isEmpty()) {
                                                        Text(text.ifBlank { unsupportedMessage }, style = MaterialTheme.typography.bodyLarge)
                                                        ChatLinkChips(text, links)
                                                    }
                                                }
                                            }
                                            ChatAttachments(message.attachments, repository, audio, openFile)
                                        }
                                    }
                                }
                                if (message.id in home.failedSends) {
                                    Text(home.failures[message.id].orEmpty(), Modifier.align(Alignment.End), color = colors.error, style = MaterialTheme.typography.bodySmall)
                                    FilledTonalButton({ resend(message) }, Modifier.align(Alignment.End), enabled = home.canSend && message.id !in home.submitting) { Text("Retry send") }
                                } else if (message.id in home.held) {
                                    Text(if (message.afterTurn) "Queued after reply" else "Waiting for your computer", Modifier.align(Alignment.End).padding(top = 2.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                } else if (message.id in home.submitting) {
                                    Text("Sending…", Modifier.align(Alignment.End), color = colors.onSurfaceVariant)
                                } else if (!home.replying && message.id == home.messages.lastOrNull { it.role == "user" }?.id && home.phase != RunPhase.Done) {
                                    home.failures[message.id]?.let {
                                        Text(it, Modifier.align(Alignment.End), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            ChatRow.Reply -> {
                                val failure = remember(message) { message.failure() }
                                if (failure != null) {
                                    val newest = entries.firstOrNull { !it.streaming }?.message?.id == message.id
                                    val request = if (home.canContinue(message)) null else home.requestOf(message)?.takeIf { !home.refusesCode(it.text) }
                                    Actions {
                                        FailureCard(failure, failure.modelName(snapshot), latest = newest, canSwitch = snapshot != null,
                                            retry = when {
                                                mediaBusy || !home.canSend -> null
                                                home.canContinue(message) -> ({ repository.continueReply(message); Unit })
                                                request != null -> ({ checkRetry(repository.sendAgain(request)) })
                                                else -> null
                                            },
                                            switchModel = {
                                                switching = ModelSwitch(snapshot?.alternative(chosen, failure.suggestion, health), home.requestOf(message), null)
                                            }, openModels = openModels, openUsage = openUsage)
                                    }
                                } else {
                                if (!older) message.speakerName?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, Modifier.padding(start = ReplyGutter), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                                }
                                val card = remember(message) { message.card() }
                                val content: @Composable () -> Unit = {
                                    val text = message.replyText
                                    if (text.isBlank() || message.id in deliveries) quoteBlock()
                                    if (text.isNotBlank()) {
                                        if (message.id in deliveries) ReplyText(text, links)
                                        else ReplySwipe(textEnabled && canReply, { startReply(message) }) {
                                            Bubble(available, older, newer) { quoteBlock(); ReplyText(text, links) }
                                        }
                                    }
                                    if (card != null) Presentation(card, repository, links)
                                    message.bugReportDraft()?.let { id ->
                                        var reviewing by remember(id) { mutableStateOf(false) }
                                        FilledTonalButton({ reviewing = true }, enabled = home.online) { Text("Review bug report") }
                                        if (reviewing) repository.remote?.let { DraftReview(it, id) { reviewing = false } }
                                    }
                                    ChatAttachments(message.attachments, repository, audio, openFile)
                                    if (text.isBlank() && card == null && message.id !in home.handoffs && message.answerChoices == null &&
                                        message.suggestions == null && message.attachments.isEmpty()) ChatNotice(unsupportedNotice)
                                    if (message.answerChoices != null) ChoicesCard(message, home, repository)
                                    val latestBrief = message.id in deliveries && message.dateLabel() == "Today" && entries.firstOrNull { it.message.id in deliveries }?.message?.id == message.id
                                    if (latestBrief) BriefTasks(home, openTask)
                                    val suggestions = message.suggestions?.tasks.orEmpty().ifEmpty {
                                        if (message.id in deliveries && message.answerChoices == null)
                                            briefReplies(if (latestBrief) home.tasks else emptyList())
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
                                message.passBot()?.takeIf { message.turnId !in home.verification && message.id !in home.answered && message.id !in home.hidden }?.let { bot ->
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
                                if (home.canContinue(message)) {
                                    FilledTonalButton({ repository.continueReply(message) }, enabled = !mediaBusy) {
                                        Text("Try again")
                                    }
                                }
                                }
                            }
                        }
                        val lastSent = message.role == "user" && entries.take(index).none { !it.streaming }
                        if (!newer && message.turnId !in home.verification && (lastSent || showsTime(message, previous)) &&
                            message.role != "assistant" &&
                            message.id !in deliveries && message.approval == null && message.id !in home.failedSends && message.id !in home.held && message.id !in home.submitting) {
                            messageTime(message.createdAt)?.let { time ->
                                val mine = message.role == "user"
                                val sent = lastSent && home.outgoing.none { it.id == message.id }
                                Row(Modifier.align(if (mine) Alignment.End else Alignment.Start).padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (!mine && home.botId == null && message.speakerName.isNullOrBlank()) {
                                        NodAvatar(NodState.Idle, Modifier.size(20.dp).clearAndSetSemantics { }, animated = false)
                                    }
                                    Text(if (sent) "$time · Sent" else time, style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                        }
                        val work = repository.work
                        val receipt = receipts[message.id]
                        if (showMessageInfo && message.role == "assistant" && !message.pending && message.turnId !in home.verification) {
                            val time = messageTime(message.createdAt)
                            if (receipt != null && work != null)
                                Box(Modifier.padding(start = ReplyGutter - 6.dp)) {
                                    ReplyReceipt(receipt, snapshot, work, steps, openUsage, time = time, detailed = true)
                                }
                            else if (time != null) Text(time, Modifier.padding(start = ReplyGutter), color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium)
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
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(!atBottom || unreadIndex >= 0, Modifier.align(Alignment.BottomEnd).padding(inner).padding(end = 12.dp, bottom = 8.dp),
                enter = scaleIn(motion.fastSpatialSpec(), .8f) + fadeIn(motion.fastEffectsSpec()),
                exit = scaleOut(motion.fastSpatialSpec(), .8f) + fadeOut(motion.fastEffectsSpec())) {
                val count = unreadIndex + 1
                val fill by animateColorAsState(if (count > 0) colors.primary else colors.surfaceContainerHigh, motion.fastEffectsSpec(), label = "Jump")
                Surface({
                    scope.launch {
                        if (count > 0) list.animateScrollToItem(offset + unreadIndex)
                        else { list.animateScrollToItem(0); unread = null }
                    }
                }, Modifier.semantics {
                    contentDescription = if (count > 0) "Jump to $count new" else "Latest messages"
                }, shape = MaterialTheme.shapes.extraLarge, shadowElevation = 2.dp, color = fill,
                    contentColor = if (count > 0) colors.onPrimary else colors.onSurface) {
                    Row(Modifier.animateContentSize(motion.fastSpatialSpec()).heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                        if (count > 0) Text("$count new", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.Default.KeyboardArrowDown, null)
                    }
                }
            }
        }
    }
    openedFile?.let { parts ->
        repository.library?.let { library ->
            AttachmentSheet(library, Attachment(parts[0], parts[1], parts[2].ifEmpty { null })) { openedFile = null }
        }
    }
    switching?.let { SwitchModelSheet(repository, home, it, openModels) { switching = null } }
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

/** The model's display name when this Nod still lists it, otherwise its id. */
private fun RunFailure.modelName(snapshot: ModelsSnapshot?) =
    snapshot?.connections?.filter { it.provider == provider }?.firstNotNullOfOrNull { c -> c.models.find { it.id == model }?.name } ?: model

@Composable
private fun streamText(repository: NodRepository, message: Message): String? {
    fun text(home: Home) = home.streams.active[message.streamId.orEmpty()]?.takeIf { it.turn == message.turnId }?.text
    val updates = remember(repository, message.streamId, message.turnId) {
        repository.home.map { text(it) }.distinctUntilChanged().throttleLatest(StreamRenderMs)
    }
    val initial = remember(updates) { text(repository.home.value) }
    return updates.collectAsStateWithLifecycle(initial).value
}

@Composable
private fun SuggestionsRow(suggestions: List<Suggestion>, enabled: Boolean, suggest: (String) -> Unit) {
    if (suggestions.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEachIndexed { index, suggestion ->
            val value = suggestion.request?.takeIf { it.isNotBlank() } ?: suggestion.title
            val detail = suggestion.detail
            val content: @Composable RowScope.() -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(suggestion.title)
                    if (detail.isNotEmpty()) Caption(detail)
                }
            }
            if (index == 0) FilledTonalButton({ suggest(value) }, enabled = enabled, shape = MaterialTheme.shapes.small, content = content)
            else OutlinedButton({ suggest(value) }, enabled = enabled, shape = MaterialTheme.shapes.small, content = content)
        }
    }
}

@Composable
private fun ChoicesCard(message: Message, home: Home, repository: NodRepository) {
    val choices = message.answerChoices ?: return
    if (choices.options.isEmpty()) return
    val id = message.id
    val interaction = message.interaction
    val receipt = home.answered[id] ?: message.choiceAnswer?.text
    if (!receipt.isNullOrBlank()) {
        ApprovalReceiptRow("Question", ApprovalReceipt(receipt, ReceiptKind.Answered))
        return
    }
    var expiredNow by remember(id, interaction?.validUntil) { mutableStateOf(interaction?.expired() == true) }
    LaunchedEffect(id, interaction?.validUntil, message.openQuestion) {
        val until = interaction?.expiryInstant() ?: return@LaunchedEffect
        while (true) {
            val waitMs = until.toEpochMilli() - System.currentTimeMillis()
            if (waitMs <= 0L) {
                expiredNow = true
                return@LaunchedEffect
            }
            delay(waitMs.coerceAtMost(86_400_000L))
        }
    }
    val locked = !message.openQuestion || expiredNow
    val enabled = home.canAnswer(message) && !expiredNow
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
                val closedLabel = if (expiredNow) "Expired" else interaction?.statusLabel() ?: "Closed"
                Text(home.answered[id] ?: message.choiceAnswer?.text ?: closedLabel,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                interaction?.expiryInstant()?.let { until ->
                    Text("Open until ${local(until.toString())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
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

/** Metadata lines align with the text, not with a permanent column of avatars. */
internal val ReplyGutter = 16.dp

/** A shared surface keeps the same width, inset and corner springs from first token to saved reply. */
@Composable
private fun Bubble(
    available: androidx.compose.ui.unit.Dp, older: Boolean = false, newer: Boolean = false,
    mine: Boolean = false, body: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.Dp>()
    val top by animateDpAsState(if (older) 8.dp else 24.dp, motion, label = "Older corner")
    val bottom by animateDpAsState(if (newer) 8.dp else 24.dp, motion, label = "Newer corner")
    val shape = if (mine) RoundedCornerShape(24.dp, top, bottom, 24.dp) else RoundedCornerShape(top, 24.dp, 24.dp, bottom)
    val limit = if (mine) minOf(480.dp, available * .88f) else minOf(552.dp, available)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(Modifier.widthIn(max = limit), shape = shape,
            color = if (mine) colors.secondaryContainer else colors.surfaceContainerHigh,
            contentColor = if (mine) colors.onSecondaryContainer else colors.onSurface) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                body()
            }
        }
    }
}
