package io.github.ichiro786.nodandroid.data

import android.app.Application
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener

class NodApplication : Application() {
    internal val repository by lazy { NodRepository(PairingStore(this)) }
}

internal enum class Connection { Loading, Unpaired, Checking, Connected, Offline, Unauthorized }

internal data class Home(
    val connection: Connection = Connection.Loading,
    val origin: String? = null,
    val error: String? = null,
    val pairing: Boolean = false,
    val pairErrors: PairErrors = PairErrors(),
    val scanning: Boolean = false,
    val scanError: String? = null,
    val bots: List<Bot> = emptyList(),
    val botId: String? = null,
    val thread: String = "",
    val cleared: String? = null,
    val messages: List<Message> = emptyList(),
    val outgoing: List<Message> = emptyList(),
    val streams: Streams = Streams(),
    // Running or queued turns this chat's owner started. Schedules, channel events, tasks and runs never count.
    val turns: Set<String> = emptySet(),
    // Turns known to be background, task or schedule-run work in this chat.
    val background: Set<String> = emptySet(),
    // The latest owner turn, when it failed without posting a reply. Its error is shown verbatim.
    val failedTurn: Turn? = null,
    val verification: Set<String> = emptySet(),
    val tasks: List<Task> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    val startingSchedules: Set<String> = emptySet(),
    val firstBriefIds: Set<String> = emptySet(),
    val runs: List<Run> = emptyList(),
    val activity: List<Step> = emptyList(),
    val current: List<Step> = emptyList(),
    val recent: Boolean = false,
    val finished: Boolean = false,
    val earlier: Boolean = false,
    val paging: Boolean = false,
    // Only a refresh the user started (pull to refresh, Retry). Background refreshes never show a spinner.
    val userRefreshing: Boolean = false,
    val refreshCount: Int = 0,
    val listErrors: Set<String> = emptySet(),
    // Lists ([TasksList], [ScheduledList]) loaded at least once for this chat: until then, empty isn't "nothing here".
    val loadedLists: Set<String> = emptySet(),
    val submitting: Set<String> = emptySet(),
    val answered: Map<String, String> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    val success: Int = 0,
    val failedSends: Set<String> = emptySet(),
    val pendingQuestions: Set<String>? = null,
    val phoneSetup: PhoneSetup = PhoneSetup.Done,
    // A search result to scroll to. With [jumpWindow], the chat shows the server's messages around it instead
    // of the latest ones until the owner goes back to latest or sends.
    val jumpTarget: String? = null,
    val jumpWindow: List<Message>? = null,
    // Dismissed on this phone and confirmed by Nod; hidden at once instead of waiting for the next snapshot.
    val dismissed: Set<String> = emptySet(),
) {
    val bot get() = bots.find { it.id == botId }
    val online get() = connection == Connection.Connected
    val sending get() = outgoing.any { it.id !in failedSends }
    val streaming get() = streams.active.values.any { it.turn !in background }
    // Only the current chat turn: owner-started, not a task, schedule run, channel event or background turn.
    val working get() = turns.isNotEmpty() || streaming || current.isNotEmpty() || sending
    val stoppable get() = online && (turns.isNotEmpty() || current.isNotEmpty() || streaming)
    val needsYou get() = bot?.status == "needs_you" || verification.isNotEmpty() || messages.any { it.pending } ||
        tasks.any { it.status == "needs_you" }
    val state get() = pose(online, needsYou, recent || current.isNotEmpty() || streaming, working, finished)
    val step get() = current.firstOrNull()?.let { it.step ?: it.title }?.takeIf { it.isNotBlank() }
        ?: if (state == NodState.Thinking) "Thinking" else "Working"
    // The composer locks only while this chat's own message is sending or its reply is streaming.
    val canSend get() = online && !sending && !streaming
    // Payment security codes stay on the computer: refuse code-like text while a payment verification is pending.
    fun refusesCode(text: String) = verification.isNotEmpty() && paymentCodeLike(text)

    fun canAnswer(message: Message) = online && message.botId == botId && verification.isEmpty() && message.pending &&
        message.role == "assistant" && !message.unsupported && !message.computerOnly &&
        message.id !in submitting && message.id !in answered

    fun justSucceeded(latest: List<Turn>, saved: List<Message> = emptyList()): Boolean {
        val sent = outgoing.map { it.id }.toSet()
        return latest.any { turn ->
            turn.status == "succeeded" && (turn.id in turns ||
                (sent.isNotEmpty() && saved.any { it.id in sent && it.turnId == turn.id }))
        }
    }

    fun withActivity(items: List<Step>): Home {
        val scoped = items.filter { it.botId == botId }
        val (foreground, other) = scoped.partition { it.foreground }
        val hidden = other.map { it.turnId }.toSet()
        return copy(current = foreground, background = background + hidden, turns = turns - hidden,
            activity = (scoped + activity).distinctBy { Triple(it.turnId, it.step, it.since) }
            .sortedByDescending { it.since }.take(200))
    }

    /** This state as screens see it: live reply text lives in [NodRepository.replies], so a delta doesn't change it. */
    fun withoutReplyText() = if (streams.active.isEmpty()) this else copy(streams = streams.withoutText())
}

internal class NodRepository(private val store: PairingStore) {
    private val scope = MainScope()
    private var session = MainScope()
    private val mutable = MutableStateFlow(Home())
    /** Everything, including live reply text. For reads outside composition; screens collect [screen]. */
    val home = mutable.asStateFlow()
    private val screenState = MutableStateFlow(Home())
    private val replyState = MutableStateFlow<Map<String, String>>(emptyMap())
    /**
     * [home] without live reply text. A delta to an open stream leaves it equal, so StateFlow doesn't emit and
     * the app, header and chat list don't recompose ~60 times a second; only the streaming row reads [replies].
     */
    val screen = screenState.asStateFlow()
    /** Live reply text by stream id, for the streaming chat row. */
    val replies = replyState.asStateFlow()
    private var data: Home
        get() = mutable.value
        set(value) {
            mutable.value = value
            // Set together, on Main, so a row that appears in [screen] already has its text in [replies].
            replyState.value = value.streams.texts()
            screenState.value = value.withoutReplyText()
        }
    private var api: NodApi? = null
    private val pairLinkState = MutableStateFlow<PairLinkOffer?>(null)
    /** A pairing link opened from outside the app, in memory only, until the owner confirms or dismisses it. */
    val pairLink = pairLinkState.asStateFlow()
    var companion: CompanionRepository? = null
        private set
    var work: WorkRepository? = null
        private set
    var models: ModelsRepository? = null
        private set
    var trust: TrustRepository? = null
        private set
    var library: LibraryRepository? = null
        private set
    private var foreground = false
    private var stream: Job? = null
    private var refreshJob: Job? = null
    private var again = false
    // A pull to refresh is waiting for the refresh loop to pick it up.
    private var pulling = false
    private val lists = ListSync()
    private var recentJob: Job? = null
    private var doneJob: Job? = null
    private val liveness = Liveness()
    // Shows a lost link once its grace runs out, unless the stream reopens or a snapshot lands first.
    private var graceJob: Job? = null
    private fun now() = android.os.SystemClock.elapsedRealtime()

    init {
        scope.launch {
            try {
                val saved = store.load()
                switch(saved?.first?.let(::NodApi), saved?.second ?: PhoneSetup.Done)
            } catch (_: Exception) {
                data = Home(Connection.Unpaired, pairErrors = PairErrors(connection = "Couldn’t unlock this pairing. Pair again."))
            }
        }
    }

    fun pair(address: String, token: String? = null) {
        if (data.pairing) return
        val validation = Pairing.validate(address, token ?: api?.pair?.token.orEmpty())
        val candidate = validation.pair
        if (candidate == null) {
            data = data.copy(pairErrors = validation.errors)
            return
        }
        data = data.copy(pairing = true, pairErrors = PairErrors())
        scope.launch {
            val next = NodApi(candidate)
            try {
                val sessionInfo = next.get<JsonObject>("session")
                check(sessionInfo["user"] is JsonObject && sessionInfo["settings"] is JsonObject)
            } catch (e: Exception) {
                data = data.copy(pairing = false, pairErrors = pairingProbeError((e as? HttpFailure)?.code))
                return@launch
            }
            save(next, newPairing = api == null)
            // Paired: any link still waiting for a tap is settled, whichever way the owner paired.
            if (api === next) pairLinkState.value = null
        }
    }

    /** Holds [link] for confirmation. Never connects: [confirmPairLink] or the pair form's Connect does. */
    fun offerPairLink(link: String) {
        scope.launch {
            // A cold start from the link: wait for the saved pairing so a paired phone is asked before replacing it.
            mutable.first { it.connection != Connection.Loading }
            pairLinkState.value = pairLinkOffer(link, api?.pair)
        }
    }

    fun dismissPairLink() {
        pairLinkState.value = null
        if (!data.pairing) clearPairErrors()
    }

    /** The owner tapped Replace: check the new server like any pairing. The offer clears once it's saved. */
    fun confirmPairLink() {
        val offer = pairLinkState.value as? PairLinkOffer.Replace ?: return
        pair(offer.pair.origin, offer.pair.token)
    }

    fun clearPairErrors(address: Boolean = true, token: Boolean = true) {
        val current = data.pairErrors
        data = data.copy(pairErrors = PairErrors(
            address = current.address.takeUnless { address },
            token = current.token.takeUnless { token },
        ))
    }

    fun updatePairScan(scanning: Boolean, error: String? = null) {
        data = data.copy(scanning = scanning, scanError = error)
    }

    fun disconnect() {
        if (data.pairing) return
        data = data.copy(pairing = true, pairErrors = PairErrors())
        scope.launch { save(null) }
    }

    private suspend fun save(next: NodApi?, newPairing: Boolean = false) {
        try {
            store.save(next?.pair, newPairing)
            switch(next, if (newPairing) PhoneSetup.Model else data.phoneSetup)
        } catch (_: Exception) {
            data = data.copy(pairing = false, pairErrors = PairErrors(connection = "Couldn’t update secure storage. Please try again."))
        }
    }

    /**
     * Ends onboarding, from Finish setup or a skip. Done is persisted so a cold start goes straight
     * to chat instead of showing the model step again. A failed write only means the step may show once more.
     */
    fun finishSetup() {
        models?.doneWithSetup()
        data = data.copy(phoneSetup = PhoneSetup.Done)
        scope.launch {
            try {
                store.saveSetup(PhoneSetup.Done)
            } catch (_: Exception) {
            }
        }
    }

    private fun switch(next: NodApi?, setup: PhoneSetup) {
        session.cancel()
        session = MainScope()
        api = next
        work = next?.let { client ->
            WorkRepository(client, { if (api === client) refresh(allLists = true) }, { id ->
                if (api === client) data = data.copy(startingSchedules = data.startingSchedules + id)
            })
        }
        models = next?.let { ModelsRepository(it, session, setup == PhoneSetup.Model) }
        library = next?.let(::LibraryRepository)
        trust = next?.let(::TrustRepository)
        companion = next?.let(::CompanionRepository)
        again = false
        pulling = false
        lists.reset()
        liveness.reset()
        graceJob = null
        data =if (next == null) Home(Connection.Unpaired) else Home(Connection.Checking, next.pair.origin, phoneSetup = setup)
        if (foreground) retry()
        if (setup == PhoneSetup.Model) models?.load()
    }

    fun visible(value: Boolean) {
        foreground = value
        if (value) {
            // A quick trip away (under a minute since the last good snapshot) keeps Connected while it refreshes.
            retry(quiet = data.connection == Connection.Connected && liveness.fresh(now()))
        } else {
            stream?.cancel()
            graceJob?.cancel()
            liveness.paused()
        }
    }

    /** Reconnects the event stream and refreshes. [quiet]: keep the current connection state instead of Checking. */
    fun retry(quiet: Boolean = false) {
        val client = api ?: return
        stream?.cancel()
        if (!quiet) {
            graceJob?.cancel()
            data = data.copy(connection = Connection.Checking, error = null)
        }
        // Back from the background or offline: lists may have changed unseen.
        refresh(allLists = true)
        stream = session.launch {
            val frame = mutableListOf<Event>()
            var wait = 1000L
            var dropped = false
            while (isActive) {
                try {
                    events(client).collect { event ->
                        if (event == null) {
                            // Open again: cancel the grace, and catch up on whatever the gap missed.
                            linked()
                            if (dropped) refresh()
                            dropped = false
                            wait = 1000L
                            return@collect
                        }
                        when (event.type) {
                            "refresh" -> refresh()
                            "activity" -> {
                                data = data.withActivity(event.items)
                                if (data.current.isNotEmpty()) busy()
                            }
                            "trace" -> if (event.turnId in data.turns) refresh()
                            "delta" -> {
                                frame.add(event)
                                if (frame.size == 1) launch {
                                    delay(16)
                                    val merged = data.streams.appendFrame(data.thread, frame, data.botId)
                                    frame.clear()
                                    if (merged != data.streams) {
                                        data = data.copy(streams = merged)
                                        if (data.streaming) busy()
                                    }
                                }
                            }
                        }
                        wait = 1000L
                    }
                } catch (e: Exception) {
                    ensureActive()
                    // A closed stream alone isn't offline: stay Connected while it reconnects, within the grace.
                    dropped = true
                    lost(e)
                }
                delay((wait + Random.nextLong(500)).coerceAtMost(30000))
                wait = (wait * 2).coerceAtMost(30000)
            }
        }
    }

    /** Server events; null marks the stream opening. */
    private fun events(client: NodApi) = callbackFlow<Event?> {
        val source = client.events(object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) { trySendBlocking(null) }
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                val safe = data.replace(client.pair.token, "[redacted]")
                runCatching { wire.decodeFromString<Event>(safe) }.getOrNull()?.let { trySendBlocking(it) }
            }
            override fun onClosed(eventSource: EventSource) { close(HttpFailure(0)) }
            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                close(HttpFailure(response?.code ?: 0))
            }
        })
        awaitClose { source.cancel() }
    }

    private fun busy() {
        recentJob?.cancel()
        data = data.copy(recent = true)
        recentJob = session.launch {
            delay(3500)
            data = data.copy(recent = false)
        }
    }

    /**
     * A request or the event stream failed. A network failure while Connected waits out [LinkGraceMs] first, so
     * a blip never flashes the banner or the asleep avatar; a server error or 401 shows at once.
     */
    private fun lost(e: Exception) {
        val wait = liveness.hold(now(), data.connection == Connection.Connected, e.isNetworkFailure())
        if (wait <= 0) {
            graceJob?.cancel()
            offline(e)
        } else if (graceJob?.isActive != true) {
            graceJob = session.launch {
                delay(wait)
                offline(e)
            }
        }
    }

    /** The link answered: drop any pending grace. */
    private fun linked() {
        liveness.reached()
        graceJob?.cancel()
    }

    private fun offline(e: Exception) {
        val status = if (e is HttpFailure && e.code == 401) Connection.Unauthorized else Connection.Offline
        data = data.copy(connection = status, error = e.explanation())
    }

    fun selectChat(id: String?) {
        if (id == data.botId || (id != null && data.bots.none { it.id == id })) return
        refreshJob?.cancel()
        recentJob?.cancel()
        doneJob?.cancel()
        pulling = false
        lists.reset()
        data = Home(Connection.Checking, data.origin, bots = data.bots, botId = id)
        refresh()
    }

    /** Pull to refresh or Retry: refreshes every list and shows the spinner until done. */
    fun pullRefresh() {
        if (api == null) return
        pulling = true
        data = data.copy(userRefreshing = true)
        refresh(allLists = true)
    }

    /**
     * A screen showing [list] ([TasksList] or [ScheduledList]) keeps it fresh on every refresh while shown, and
     * fetches it now. Call the returned function when the screen leaves.
     */
    fun watchList(list: String): () -> Unit {
        lists.watch(list)
        refresh()
        var watching = true
        return {
            if (watching) lists.unwatch(list)
            watching = false
        }
    }

    /** [allLists]: fetch /tasks and /schedule-runs whether or not they look changed. */
    fun refresh(allLists: Boolean = false) {
        val client = api ?: return
        if (allLists) lists.forceAll()
        if (refreshJob?.isActive == true) {
            again = true
            return
        }
        refreshJob = session.launch {
            do {
                again = false
                pulling = false
                try {
                    val botId = data.botId
                    val snapshot = client.get<Snapshot>("state")
                    if (botId != null && snapshot.bots.none { it.id == botId }) {
                        selectChat(null)
                        return@launch
                    }
                    val page = botId?.let { client.get<Page>("bots/$it/messages") }
                    applySnapshot(if (page == null) snapshot else snapshot.copy(
                        messages = page.messages, hasEarlierMessages = page.hasMore, chatClearedAt = null,
                        hiddenMessageIds = emptyList(),
                    ))
                    val now = System.nanoTime() / 1_000_000
                    val taskTurns = workSignature(snapshot.turns, botId, "task")
                    val scheduleTurns = workSignature(snapshot.turns, botId, "schedule")
                    coroutineScope {
                        // Hidden lists aren't refetched on every refresh: see [ListSync].
                        if (lists.planTasks(taskTurns, now)) launch {
                            val loaded = loadList(TasksList) {
                                val items = client.get<List<Task>>("tasks").filter { it.botId == botId }
                                data = data.copy(tasks = items)
                            }
                            if (loaded) lists.tasksFetched(taskTurns, now) else lists.tasksFailed()
                        }
                        launch {
                            var runsPlanned = false
                            val loaded = loadList(ScheduledList) {
                                val observedStarts = data.startingSchedules
                                val items = client.get<List<Schedule>>("schedules").filter { it.botId == botId }
                                data = data.copy(schedules = items, startingSchedules = data.startingSchedules - observedStarts)
                                runsPlanned = lists.planRuns(items, scheduleTurns)
                                if (runsPlanned) {
                                    val ids = items.map { it.id }.toSet()
                                    val runs = client.get<Runs>("schedule-runs?limit=100").runs
                                    // The onboarding brief is hidden from /schedules. Match its delivery only
                                    // against messages already scoped to this chat, never display its raw preview.
                                    data = data.copy(runs = runs.filter { it.scheduleId in ids },
                                        firstBriefIds = runs.filter { it.title == "Your first morning brief" }
                                            .mapNotNull { it.messageId }.toSet())
                                    lists.runsFetched(items, scheduleTurns)
                                }
                            }
                            if (!loaded && runsPlanned) lists.runsFailed()
                        }
                    }
                } catch (e: Exception) {
                    ensureActive()
                    lost(e)
                }
                // The spinner stays only while another pull is still queued for the next pass.
                data = data.copy(userRefreshing = data.userRefreshing && pulling, refreshCount = data.refreshCount + 1)
            } while (again)
        }
    }

    private suspend fun loadList(name: String, block: suspend () -> Unit): Boolean = try {
        block()
        data = data.copy(listErrors = data.listErrors - name, loadedLists = data.loadedLists + name)
        true
    } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        data = data.copy(listErrors = data.listErrors + name)
        false
    }

    private fun applySnapshot(s: Snapshot) {
        liveness.snapshot(now())
        graceJob?.cancel()
        val old = data
        val botId = old.botId
        val same = old.thread == s.threadId && old.cleared == s.chatClearedAt
        val turns = s.turns.filter { it.botId == botId }
        val background = (if (same) old.background else emptySet()) +
            backgroundTurns(turns, s.activity.filter { it.botId == botId })
        val running = runningChatTurns(turns, background)
        val completed = turns.filter { it.id !in running }.map { it.id }.toSet()
        val latest = s.messages.filter { it.botId == botId }
        val ended = same && old.justSucceeded(turns, latest)
        val ids = latest.map { it.id }.toSet()
        val overlap = old.messages.indexOfFirst { it.id in ids }
        val older = if (same && s.hasEarlierMessages && overlap > 0)
            old.messages.take(overlap).filterNot { it.id in s.hiddenMessageIds } else emptyList()
        val streams = if (same) old.streams else Streams()
        val retired = latest.mapNotNull { it.streamId } + streams.active.filterValues { it.turn in completed }.keys
        val pending = s.pendingAnswerChoiceMessageIds?.toSet()
        val messages = (older + latest).map { it.withPending(pending) }
        val failedTurn = failedOwnerTurn(turns, messages, background)
        data = old.copy(
            bots = s.bots, connection = Connection.Connected, error = null, thread = s.threadId, cleared = s.chatClearedAt,
            messages = messages, outgoing = if (same) old.outgoing.filterNot { it.id in ids } else emptyList(),
            failedSends = old.failedSends - ids, turns = running, background = background, failedTurn = failedTurn, streams = streams.retire(retired),
            pendingQuestions = pending, verification = s.verificationRequests.filter { it.botId == botId }.map { it.turnId }.toSet(),
            earlier = if (older.isEmpty()) s.hasEarlierMessages else old.earlier,
            activity = if (same) old.activity else emptyList(),
            answered = old.answered.filterKeys { id -> messages.any { it.id == id && it.pending } },
            recent = !ended && old.recent, finished = ended || old.finished,
        ).withActivity(s.activity)
        if (ended) {
            doneJob?.cancel()
            doneJob = session.launch {
                delay(3000)
                data = data.copy(finished = false)
            }
        }
    }

    private fun Message.withPending(ids: Set<String>?) =
        if (answerChoices != null && ids != null) copy(answerChoicesPending = id in ids) else this

    fun history() {
        val client = api ?: return
        val first = data.messages.firstOrNull() ?: return
        val botId = data.botId
        if (data.paging) return
        data = data.copy(paging = true)
        session.launch {
            try {
                val route = if (botId == null) "messages?threadId=${data.thread}&" else "bots/$botId/messages?"
                val path = "${route}before=${java.net.URLEncoder.encode(first.createdAt, "UTF-8")}&beforeId=${first.id}"
                val page = client.get<Page>(path)
                if (data.botId != botId) return@launch
                if (first.id == data.messages.firstOrNull()?.id) {
                    val older = page.messages.filter { it.botId == botId }.map { it.withPending(data.pendingQuestions) }
                    data = data.copy(messages = (older + data.messages).distinctBy { it.id }, earlier = page.hasMore)
                }
            } catch (e: Exception) {
                ensureActive()
                if (data.botId != botId) return@launch
                lost(e)
            }
            data = data.copy(paging = false)
        }
    }

    suspend fun search(query: String, botId: String?): List<Message> {
        require(safeInput(query) && query.length in 1..200)
        val path = "messages/search?q=" + java.net.URLEncoder.encode(query, "UTF-8") +
            (botId?.let { "&botId=$it" } ?: "")
        return checkNotNull(api).get<List<Message>>(path).filter { it.botId == botId }
    }

    /**
     * Opens this chat at a search result: scrolls to it when it's loaded, otherwise shows the server's
     * messages around it (`GET /api/messages/around/:id`) until [leaveJump].
     */
    fun jumpTo(id: String) {
        val client = api ?: return
        val botId = data.botId
        if (data.messages.any { it.id == id }) {
            data = data.copy(jumpTarget = id, jumpWindow = null, failures = data.failures - "jump")
            return
        }
        if ("jump" in data.submitting) return
        data = data.copy(submitting = data.submitting + "jump", failures = data.failures - "jump")
        session.launch {
            try {
                val query = botId?.let { "?botId=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
                val window = aroundMessages(client.request("messages/around/${messageSegment(id)}$query"))
                    .filter { it.botId == botId }.map { it.withPending(data.pendingQuestions) }
                if (data.botId != botId) return@launch
                check(window.any { it.id == id })
                data = data.copy(jumpTarget = id, jumpWindow = window)
            } catch (e: Exception) {
                ensureActive()
                if (data.botId != botId) return@launch
                val reason = e.serverMessage() ?: if (e is HttpFailure && e.code != 404) e.explanation()
                    else "Couldn’t open that message. It may have been cleared or dismissed."
                data = data.copy(failures = data.failures + ("jump" to reason))
            }
            data = data.copy(submitting = data.submitting - "jump")
        }
    }

    /** Back to the latest messages, or done scrolling to a loaded one. */
    fun leaveJump() {
        data = data.copy(jumpTarget = null, jumpWindow = null, failures = data.failures - "jump")
    }

    /** Hides a settled assistant reply for good: `POST /api/messages/:id/dismiss`. */
    fun dismiss(message: Message) {
        if (!data.online || !message.dismissible || message.botId != data.botId) return
        val id = message.id
        val segment = runCatching { messageSegment(id) }.getOrNull() ?: return
        post("dismiss:$id", "messages/$segment/dismiss", buildJsonObject {}) {
            data = data.copy(dismissed = data.dismissed + id)
        }
    }

    /** Main chat only: sends Nod's `/clear` command, exactly as if the owner typed it. */
    fun clearChat(): Boolean = data.botId == null && send("/clear")

    /** Sends a failed turn's message again, as a new message with the same text, attachments and reply. */
    fun tryAgain(message: Message): Boolean =
        retryMessage(data.failedTurn, data.messages)?.id == message.id &&
            send(message.text, message.replyToMessageId, files = message.attachments)

    /** Bytes of a chat attachment, for audio playback. Capped like artifact previews. */
    suspend fun attachmentBytes(id: String) = checkNotNull(api).artifactBytes(id, range = false)

    suspend fun saveBot(bot: Bot, choice: ModelSelection?, remove: Boolean = false) {
        val client = checkNotNull(api)
        val creating = bot.id.isEmpty()
        val path = if (creating) "bots" else "bots/${bot.id}"
        val body = bot.changes(choice)
        require(safeInput(body.toString()))
        when {
            remove -> client.request(path, method = "DELETE")
            creating -> client.request(path, body)
            else -> client.request(path, body, "PATCH")
        }
        if (remove && bot.id == data.botId) selectChat(null) else refresh()
    }

    fun react(message: Message, emoji: String) {
        if (!data.canSend || data.needsYou || message.botId != data.botId || message.role != "assistant" ||
            message.computerOnly || message.pending || message.turnId in data.verification) return
        post("react:${message.id}", "messages/${message.id}/reaction", buildJsonObject {
            put("reaction", JsonPrimitive(emoji.takeUnless { it == message.reaction }))
        })
    }

    suspend fun picture(id: String) = checkNotNull(api).picture(id)
    suspend fun upload(resolver: android.content.ContentResolver, uri: android.net.Uri) =
        checkNotNull(api).upload(resolver, uri)

    suspend fun voice(file: java.io.File, text: String, reply: String?, botId: String?) {
        check(data.canSend && botId == data.botId && safeInput(text) && data.verification.isEmpty())
        val body = data.payload(text, UUID.randomUUID().toString(), reply)
        checkNotNull(api).voice(file, body)
        refresh()
    }

    fun safeInput(text: String) = api?.pair?.safeInput(text) == true

    fun send(text: String, reply: String? = null, retryId: String? = null, files: List<Attachment> = emptyList()): Boolean {
        if (!data.canSend || (text.isBlank() && files.isEmpty()) || !safeInput(text) || data.refusesCode(text)) return false
        val id = retryId ?: UUID.randomUUID().toString()
        val pending = Message(id, "user", text, replyToMessageId = reply, botId = data.botId, attachments = files)
        // Sending returns to the latest messages, where the reply will appear.
        data = data.copy(outgoing = (data.outgoing + pending).distinctBy { it.id }, failedSends = data.failedSends - id,
            jumpTarget = null, jumpWindow = null)
        post(id, "messages", data.payload(text, id, reply, files))
        return true
    }

    fun approve(id: String, approved: Boolean) {
        val message = actionable(id) ?: return
        val approval = message.approval?.takeIf { it.state == "pending" && it.allowed } ?: return
        val label = approval.label(approved, message.work?.kind == "task" && data.tasks.any { it.id == message.work.id })
        val body = data.payload(label, approval.clientId(id, approved), id) {
            putJsonObject("approvalAnswer") {
                put("approvalId", approval.id)
                put("approved", approved)
            }
        }
        post(id, "messages", body, label)
    }

    fun choose(id: String, ids: List<String>, written: String) {
        val message = actionable(id)?.takeIf { it.openQuestion && it.approval == null } ?: return
        if (!safeInput(written)) return
        val answer = message.answerChoices?.answer(ids, written) ?: return
        val target = message.selectionTarget(answer)
        val options = JsonArray(answer.ids.map { JsonPrimitive(it) })
        if (target != null) {
            post(id, "interactions/$target/select", buildJsonObject { put("optionIds", options) }, answer.text)
        } else {
            val body = data.payload(answer.text, UUID.randomUUID().toString(), id) {
                putJsonObject("questionAnswer") {
                    if (answer.ids.isNotEmpty()) put("choiceIds", options)
                    if (answer.custom) put("custom", true)
                }
            }
            post(id, "messages", body, answer.text)
        }
    }

    private fun actionable(id: String) = data.messages.find {
        it.id == id && data.canAnswer(it)
    }

    fun stop() = post("stop", "thread/stop", buildJsonObject {
        data.botId?.let { put("botId", it) }
    })

    fun stopTask(id: String) {
        val message = actionable(id) ?: return
        val task = message.work?.takeIf { it.kind == "task" } ?: return
        if (data.tasks.any { it.id == task.id && it.botId == data.botId }) {
            post(id, "tasks/${task.id}/stop", buildJsonObject {}, "Stopped")
        }
    }

    private fun post(id: String, path: String, body: JsonObject, label: String? = null, done: () -> Unit = {}) {
        val client = api ?: return
        val botId = data.botId
        if (id in data.submitting || body.toString().contains(client.pair.token)) return
        data = data.copy(submitting = data.submitting + id, failures = data.failures - id)
        session.launch {
            try {
                client.getResponse(path, body)
                if (data.botId != botId) return@launch
                if (label != null) data = data.copy(answered = data.answered + (id to label), success = data.success + 1)
                done()
                // An approval, answer or stop can move a task or schedule on: fetch the lists too.
                refresh(allLists = true)
            } catch (e: Exception) {
                ensureActive()
                if (data.botId != botId) return@launch
                // The server's reason (with its field) beats a generic guess when Nod sent one.
                data = data.copy(failures = data.failures + (id to (e.serverMessage() ?: e.explanation())),
                    failedSends = if (data.outgoing.any { it.id == id }) data.failedSends + id else data.failedSends)
                // A 409 means the chat moved on, not that the link broke: refresh quietly, connection untouched.
                if (e is HttpFailure && e.code == 409) refresh()
                if (e !is HttpFailure || e.code == 401) lost(e)
            }
            data = data.copy(submitting = data.submitting - id)
        }
    }

    private suspend fun NodApi.getResponse(path: String, body: JsonObject) {
        wire.decodeFromString<JsonObject>(request(path, body))
    }
}
