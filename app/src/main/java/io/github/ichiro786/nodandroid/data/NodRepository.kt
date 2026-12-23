package io.github.ichiro786.nodandroid.data

import android.app.Application
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val hidden: Set<String> = emptySet(),
    val jump: String? = null,
    val messages: List<Message> = emptyList(),
    val outgoing: List<Message> = emptyList(),
    val streams: Streams = Streams(),
    // Running or queued turns this chat's owner started. Schedules, channel events, tasks and runs never count.
    val turns: Set<String> = emptySet(),
    val inactiveTurns: Set<String> = emptySet(),
    val handoffs: Map<String, String> = emptyMap(),
    val paymentRequests: List<Verification> = emptyList(),
    val phoneOffer: PhoneOffer? = null,
    // Turns known to be background, task or schedule-run work in this chat.
    val background: Set<String> = emptySet(),
    // Never render the underlying turn error. Project it through replyIssue.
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
    val refreshing: Boolean = false,
    val refreshCount: Int = 0,
    val cached: Set<String> = emptySet(),
    val listUpdated: Map<String, Long> = emptyMap(),
    val listErrors: Set<String> = emptySet(),
    val submitting: Set<String> = emptySet(),
    val pendingReactions: Map<String, String?> = emptyMap(),
    val answered: Map<String, String> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    val success: Int = 0,
    val failedSends: Set<String> = emptySet(),
    val pendingQuestions: Set<String>? = null,
    val phoneSetup: PhoneSetup = PhoneSetup.Done,
) {
    val bot get() = bots.find { it.id == botId }
    val online get() = connection == Connection.Connected
    val sending get() = outgoing.any { it.id !in failedSends }
    fun withoutReplyText() = if (streams.active.isEmpty()) this else copy(streams = streams.withoutText())

    val streaming get() = streams.active.values.any { it.turn !in background }
    // Only the current chat turn: owner-started, not a task, schedule run, channel event or background turn.
    val working get() = turns.isNotEmpty() || streaming || current.isNotEmpty() || sending
    val stoppable get() = online && (turns.isNotEmpty() || current.isNotEmpty() || streaming)
    val needsYou get() = bot?.status == "needs_you" || verification.isNotEmpty() ||
        messages.any { it.pending && it.id !in answered && it.id !in hidden } ||
        tasks.any { it.status == "needs_you" }
    val state get() = pose(online, needsYou, (recent && working) || current.isNotEmpty() || streaming, working, finished)
    val step get() = current.firstOrNull()?.displayLabel
        ?: if (state == NodState.Thinking) "Thinking" else "Working"
    // Keep voice and destructive controls exclusive while plain messages queue.
    val canSend get() = online && !sending && !streaming
    // Payment security codes stay on the computer: refuse code-like text while a payment verification is pending.
    fun refusesCode(text: String) = verification.isNotEmpty() && paymentCodeLike(text)

    fun canAnswer(message: Message) = online && message.botId == botId && verification.isEmpty() && message.pending &&
        message.role == "assistant" && !message.unsupported && !message.computerOnly &&
        message.id !in hidden && message.id !in submitting && message.id !in answered

    // src/web/pages/chat.tsx offers Continue only on the latest host-authorized failure.
    fun canContinue(message: Message) = message.retryable && message.row == ChatRow.Reply &&
        message.botId == botId && message.id !in hidden && message == messages.lastOrNull() &&
        online && !working && !needsYou && !message.pending && message.turnId !in background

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
        return copy(current = foreground.filterNot { it.turnId in inactiveTurns || it.turnId in background || it.turnId in hidden }, background = background + hidden, turns = turns - hidden,
            activity = (scoped + activity).distinctBy { Triple(it.turnId, it.step, it.since) }
            .sortedByDescending { it.since }.take(200))
    }
}

internal class NodRepository(private val store: PairingStore) {
    private val scope = MainScope()
    private var session = MainScope()
    private val mutable = MutableStateFlow(Home())
    val home = mutable.asStateFlow()
    val shell = home.map { it.withoutReplyText() }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, Home())
    private var data: Home
        get() = mutable.value
        set(value) { mutable.value = value }
    private var api: NodApi? = null
    private val outbox = Mutex()
    private val chats = linkedMapOf<String?, Home>()
    private val disk = Mutex()

    // Serialize before POST. Recovery never automatically replays an uncertain write or a command.
    private suspend fun persistChats() = disk.withLock {
        val current = data
        if (api == null || current.pairing) return@withLock
        val snapshot = chats.values.toList() + current
        val saved = withContext(Dispatchers.Default) {
            ChatStorage(current.bots.map { Bot(id = it.id, name = it.name) },
                snapshot.filter { it.thread.isNotBlank() }.map { it.forStorage() })
        }
        currentCoroutineContext().ensureActive()
        store.saveChats(saved)
    }

    private fun checkpoint() {
        session.launch {
            try { persistChats() }
            catch (error: Exception) { ensureActive() }
        }
    }

    val remote get() = api
    private val pairLinkState = MutableStateFlow<PairLinkOffer?>(null)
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
    val isVisible get() = foreground
    private var stream: Job? = null
    private var refreshJob: Job? = null
    private var again = false
    private var recentJob: Job? = null
    private var doneJob: Job? = null
    private val liveness = Liveness()
    private var graceJob: Job? = null
    private fun now() = android.os.SystemClock.elapsedRealtime()

    init {
        scope.launch {
            try {
                val saved = store.load()
                val history = saved?.let { runCatching { store.chats() }.getOrNull() }
                switch(saved?.first?.let(::NodApi), saved?.second ?: PhoneSetup.Done, history)
            } catch (_: Exception) {
                data = Home(Connection.Unpaired, pairErrors = PairErrors(connection = "Couldn’t unlock this pairing. Pair again."))
            }
        }
    }

    fun pair(address: String, token: String) {
        if (data.pairing) return
        val validation = Pairing.validate(address, token)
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
            if (api === next) pairLinkState.value = null
        }
    }

    /** Holds [link] for confirmation. Never connects: [confirmPairLink] or the pair form's Connect does. */
    fun offerPairLink(link: String) {
        scope.launch {
            // A cold start from the link: wait for the saved pairing so a paired phone is asked before replacing it.
            mutable.first { it.connection != Connection.Loading && !it.pairing }
            clearPairErrors()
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
            refreshJob?.cancelAndJoin()
            disk.withLock { store.save(next?.pair, newPairing) }
            switch(next, if (newPairing) PhoneSetup.Model else data.phoneSetup)
        } catch (_: Exception) {
            data = data.copy(pairing = false, refreshing = false, pairErrors = PairErrors(connection = "Couldn’t update secure storage. Please try again."))
            refreshManually()
        }
    }

    suspend fun finishSetup(defer: Boolean = false) {
        if (data.phoneSetup != PhoneSetup.Model) return
        val owner = checkNotNull(companion)
        check(!data.pairing)
        if (!defer) owner.completeModelSetup()
        check(owner === companion && !data.pairing)
        store.saveSetup(PhoneSetup.Done)
        if (owner === companion) data = data.copy(phoneSetup = PhoneSetup.Done)
    }

    private fun switch(next: NodApi?, setup: PhoneSetup, history: ChatStorage? = null) {
        session.cancel()
        chats.clear()
        liveness.reset()
        graceJob = null
        session = MainScope()
        api = next
        work = next?.let { client ->
            WorkRepository(client, { if (api === client) refresh() }, { id ->
                if (api === client) data = data.copy(startingSchedules = data.startingSchedules + id)
            })
        }
        models = next?.let { ModelsRepository(it, session, setup == PhoneSetup.Model, store) }
        library = next?.let { LibraryRepository(it, session, store) }
        trust = next?.let(::TrustRepository)
        companion = next?.let(::CompanionRepository)
        again = false
        data = if (next == null) Home(Connection.Unpaired) else Home(Connection.Checking, next.pair.origin, phoneSetup = setup)
        if (next != null && history != null) {
            for (chat in history.chats) {
                val restored = chat.restore(next.pair.origin, history.bots, setup)
                if (chat.botId == null) data = restored else chats[chat.botId] = restored
            }
            data = data.copy(bots = history.bots)
        }
        if (foreground) retry()
        if (setup == PhoneSetup.Model) models?.load()
    }

    fun visible(value: Boolean) {
        if (foreground == value) return
        foreground = value
        if (value) {
            reconnect(quiet = data.online && liveness.fresh(now()))
        } else {
            stream?.cancel()
            graceJob?.cancel()
            liveness.paused()
        }
    }

    fun retry() = reconnect(quiet = false)

    private fun reconnect(quiet: Boolean) {
        val client = api ?: return
        stream?.cancel()
        if (!quiet) {
            graceJob?.cancel()
            data = data.copy(connection = Connection.Checking)
        }
        refresh()
        stream = session.launch {
            val frame = mutableListOf<Event>()
            var wait = 1000L
            var dropped = false
            while (isActive) {
                try {
                    events(client).collect { event ->
                        when (event.type) {
                            "connected" -> {
                                linked()
                                if (dropped || !data.online) refresh()
                                dropped = false
                            }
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
                                    val merged = data.streams.appendFrame(data.thread, frame.filterNot { it.turnId in data.inactiveTurns }, data.botId)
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
                    dropped = true
                    lost(e)
                }
                delay((wait + Random.nextLong(500)).coerceAtMost(30000))
                wait = (wait * 2).coerceAtMost(30000)
            }
        }
    }

    private fun events(client: NodApi) = callbackFlow<Event> {
        val source = client.events(object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                trySend(Event("connected"))
            }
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

    private fun linked() {
        liveness.reached()
        graceJob?.cancel()
    }

    private fun lost(error: Exception) {
        val hold = liveness.hold(now(), data.online, foreground && error.isNetworkFailure())
        if (hold == 0L) {
            graceJob?.cancel()
            offline(error)
        } else if (graceJob?.isActive != true) {
            graceJob = session.launch {
                delay(hold)
                offline(error)
            }
        }
    }

    private fun offline(e: Exception) {
        val code = (e as? HttpFailure)?.code
        if (data.connection == Connection.Unauthorized && code != 401) return
        val status = if (code == 401) Connection.Unauthorized else Connection.Offline
        val message = when {
            code == 401 || code == 403 -> e.explanation()
            code != null && code >= 400 -> "Nod couldn’t refresh. Check your server and try again."
            e !is java.io.IOException -> "Couldn’t read the response from Nod."
            else -> "Nod is offline. Showing what’s saved on this phone."
        }
        data = data.copy(connection = status, error = message, streams = Streams(), turns = emptySet(),
            current = emptyList(), recent = false, handoffs = emptyMap())
    }

    fun cachedChat(id: String?): Home? = if (id == data.botId) data else chats[id]

    fun selectChat(id: String?) {
        if (id == data.botId || (id != null && data.bots.none { it.id == id })) return
        refreshJob?.cancel()
        recentJob?.cancel()
        doneJob?.cancel()
        // Keep recent conversations in memory for this pairing only. Never restore stale activity or actions.
        chats[data.botId] = data
        val cached = chats.remove(id)
        while (chats.size > 6) {
            val victim = chats.entries.firstOrNull { it.value.outgoing.isEmpty() } ?: break
            chats.remove(victim.key)
        }
        data = Home(Connection.Checking, data.origin, bots = data.bots, botId = id, phoneSetup = data.phoneSetup,
            submitting = cached?.let { it.submitting.intersect(it.outgoing.map(Message::id).toSet() +
                it.pendingReactions.keys.map { key -> "react:$key" }) }.orEmpty(),
            pendingReactions = cached?.pendingReactions.orEmpty(),
            thread = cached?.thread.orEmpty(), cleared = cached?.cleared, messages = cached?.messages.orEmpty(),
            outgoing = cached?.outgoing.orEmpty(), failedSends = cached?.failedSends.orEmpty(),
            failures = cached?.failures.orEmpty(), tasks = cached?.tasks.orEmpty(), schedules = cached?.schedules.orEmpty(),
            verification = cached?.verification.orEmpty(), hidden = cached?.hidden.orEmpty())
        refresh()
    }

    fun refresh() = refreshLists(queue = true)

    fun refreshManually() = refreshLists(queue = false)

    private fun refreshLists(queue: Boolean) {
        val client = api ?: return
        if (refreshJob?.isActive == true) {
            if (queue) again = true
            return
        }
        refreshJob = session.launch {
            do {
                again = false
                data = data.copy(refreshing = true)
                val botId = data.botId
                coroutineScope {
                    launch state@{
                        try {
                            val snapshot = client.get<Snapshot>("state")
                            if (botId != null && snapshot.bots.none { it.id == botId }) {
                                selectChat(null)
                                return@state
                            }
                            val page = botId?.let { client.get<Page>("bots/$it/messages") }
                            applySnapshot(if (page == null) snapshot else snapshot.copy(
                                messages = page.messages, hasEarlierMessages = page.hasMore, chatClearedAt = null,
                                hiddenMessageIds = emptyList(),
                            ))
                        } catch (e: Exception) {
                            ensureActive()
                            lost(e)
                        }
                    }
                    if (data.listUpdated.isEmpty()) {
                        val saved = runCatching { store.summary() }.getOrNull()
                        ensureActive()
                        if (saved != null) data = data.restore(saved)
                    }
                    launch { loadList("Tasks") {
                        val items = client.get<List<Task>>("tasks").filter { it.visibleIn(botId) }
                        data = data.copy(tasks = items)
                    } }
                    launch { loadList("Scheduled") {
                        val observedStarts = data.startingSchedules
                        val items = client.get<List<Schedule>>("schedules").filter { it.botId == botId }
                        data = data.copy(schedules = items, startingSchedules = data.startingSchedules - observedStarts)
                        val ids = items.map { it.id }.toSet()
                        val runs = try { client.get<Runs>("schedule-runs?limit=100").runs }
                        catch (_: Exception) { currentCoroutineContext().ensureActive(); emptyList() }
                        // The onboarding brief is hidden from /schedules. Match its delivery only
                        // against messages already scoped to this chat, never display its raw preview.
                        data = data.copy(runs = runs.filter { it.scheduleId in ids },
                            firstBriefIds = runs.filter { it.title == "Your first morning brief" }
                                .mapNotNull { it.messageId }.toSet())
                    } }
                }
                if (data.listUpdated.isNotEmpty() && !data.pairing) {
                    runCatching { store.saveSummary(data.summary()) }
                    ensureActive()
                }
                data = data.copy(refreshing = false, refreshCount = data.refreshCount + 1)
            } while (again)
        }
    }

    private suspend fun loadList(name: String, block: suspend () -> Unit) {
        try {
            block()
            data = data.copy(listErrors = data.listErrors - name, cached = data.cached - name,
                listUpdated = data.listUpdated + (name to System.currentTimeMillis()))
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            data = data.copy(listErrors = data.listErrors + name)
        }
    }

    private fun applySnapshot(s: Snapshot) {
        liveness.snapshot(now())
        graceJob?.cancel()
        val old = data
        val botId = old.botId
        chats.entries.removeAll { (id, chat) ->
            (chat.thread != s.threadId && chat.outgoing.isEmpty()) || (id != null && s.bots.none { it.id == id })
        }
        val same = old.thread == s.threadId && old.cleared == s.chatClearedAt
        val turns = s.turns.filter { it.botId == botId }
        val background = (if (same) old.background else emptySet()) +
            backgroundTurns(turns, s.activity.filter { it.botId == botId })
        val pending = s.pendingAnswerChoiceMessageIds?.toSet()
        val latest = s.messages.filter { it.botId == botId && it.id !in s.hiddenMessageIds }.map { it.withPending(pending) }
        val waiting = latest.filter { it.pending }.mapNotNull { it.turnId }.toSet() +
            s.verificationRequests.filter { it.botId == botId }.map { it.turnId }
        val running = runningChatTurns(turns, background) - waiting
        val completed = turns.filter { it.id !in running }.map { it.id }.toSet() + waiting
        val ended = same && old.justSucceeded(turns, latest)
        val ids = latest.map { it.id }.toSet()
        val overlap = old.messages.indexOfFirst { it.id in ids }
        val older = if (same && s.hasEarlierMessages && overlap > 0)
            old.messages.take(overlap).filterNot { it.id in s.hiddenMessageIds } else emptyList()
        val streams = if (same) old.streams else Streams()
        val retired = latest.mapNotNull { it.streamId } + streams.active.filterValues { it.turn !in running }.keys
        val messages = older.map { it.withPending(pending) } + latest
        val failedTurn = failedOwnerTurn(turns, messages, background)
        val unsent = old.outgoing.filterNot { it.id in ids || !same && it.text.clearsChat() }
        val conflicts = if (same) emptyMap() else unsent.associate { it.id to "Conversation changed. Review before retrying." }
        data = old.copy(
            bots = s.bots, connection = Connection.Connected, error = null, thread = s.threadId, cleared = s.chatClearedAt,
            hidden = (if (same) old.hidden else emptySet()) + s.hiddenMessageIds, messages = messages, outgoing = unsent,
            failures = old.failures - ids + conflicts,
            failedSends = old.failedSends - ids + conflicts.keys, turns = running, background = background, failedTurn = failedTurn, streams = streams.retire(retired),
            inactiveTurns = completed,
            handoffs = turns.filter { it.status == "waiting" }.mapNotNull { turn ->
                turn.handoffMessageId?.let { it to turn.id }
            }.toMap(),
            paymentRequests = s.verificationRequests.filter { it.botId == botId && it.kind == "payment" },
            phoneOffer = s.phoneOffer.takeIf { botId == null },
            pendingQuestions = pending, verification = s.verificationRequests.filter { it.botId == botId }.map { it.turnId }.toSet(),
            earlier = if (older.isEmpty()) s.hasEarlierMessages else old.earlier,
            activity = if (same) old.activity else emptyList(),
            answered = old.answered.filterKeys { id -> messages.any { it.id == id && it.pending } },
            recent = same && running.isNotEmpty() && old.recent, finished = ended || old.finished,
        ).withActivity(s.activity)
        if (messages != old.messages || !same || unsent != old.outgoing || s.bots != old.bots) checkpoint()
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
                    val older = page.messages.filter { it.botId == botId && it.id !in data.hidden }.map { it.withPending(data.pendingQuestions) }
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

    suspend fun jumpTo(id: String) {
        val client = checkNotNull(api)
        val initial = data
        require(safeInput(id) && id.matches(Regex("[a-zA-Z0-9_-]+")))
        val page = if (initial.messages.any { it.id == id }) emptyList()
            else client.around(id, initial.botId)
        check(client === api && initial.botId == data.botId && initial.thread == data.thread && initial.cleared == data.cleared)
        val merged = data.mergeAround(page.map { it.withPending(data.pendingQuestions) })
        check(merged.any { it.id == id })
        data = data.copy(messages = merged, jump = id)
    }

    private suspend fun NodApi.around(id: String, botId: String?, limit: Int? = null): List<Message> {
        val query = listOfNotNull(
            botId?.let { "botId=" + java.net.URLEncoder.encode(it, "UTF-8") },
            limit?.let { "limit=$it" },
        ).joinToString("&")
        val path = if (query.isEmpty()) "messages/around/$id" else "messages/around/$id?$query"
        return aroundMessages(request(path))
    }

    fun showTaskMessage(task: Task) {
        val (bot, message) = checkNotNull(task.chatTarget())
        check(data.online && task.visibleIn(data.botId) && wireUuid.matches(message))
        selectChat(bot)
        check(data.botId == bot)
        data = data.copy(jump = message)
    }

    fun consumedJump() { data = data.copy(jump = null) }

    fun dismiss(id: String) {
        val m = actionable(id)?.takeIf { it.openQuestion && it.approval == null } ?: return
        val target = m.interaction?.id?.let { "interactions/$it" } ?: "messages/$id"
        post(id, "$target/dismiss", buildJsonObject {}, "Dismissed")
    }

    fun pass(id: String) {
        if (!data.online || data.messages.none { it.id == id && it.passBot() != null && it.turnId !in data.verification }) return
        post(id, "messages/$id/pass", buildJsonObject {}, "Passed")
    }

    suspend fun renew(file: Attachment): Boolean {
        val client = checkNotNull(api)
        require(safeInput(file.id))
        return try {
            val raw = client.request("uploads/renew", buildJsonObject { putJsonArray("ids") { add(file.id) } })
            wire.decodeFromString<List<Attachment>>(raw).any { it.id == file.id }
        } catch (e: HttpFailure) {
            if (e.code in listOf(404, 405)) true else throw e
        }
    }

    suspend fun search(query: String, botId: String?): List<Message> {
        require(safeInput(query) && query.length in 1..200)
        val path = "messages/search?q=" + java.net.URLEncoder.encode(query, "UTF-8") +
            (botId?.let { "&botId=$it" } ?: "")
        return checkNotNull(api).get<List<Message>>(path).filter { it.botId == botId && it.id !in data.hidden }
    }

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
        val client = api ?: return
        val id = message.id
        val key = "react:$id"
        if (key in data.submitting || !wireUuid.matches(id)) return
        val next = emoji.takeUnless { it == message.reaction }
        data = data.copy(submitting = data.submitting + key, failures = data.failures - key,
            pendingReactions = data.pendingReactions + (id to next))
        session.launch {
            var accepted: String? = null
            var failed = false
            try {
                val result = wire.decodeFromString<JsonObject>(client.request("messages/$id/reaction",
                    buildJsonObject { put("reaction", JsonPrimitive(next)) }))
                check(result["ok"] == JsonPrimitive(true) && "reaction" in result)
                accepted = result.text("reaction")
            } catch (error: Exception) {
                ensureActive()
                failed = true
                if (error.isNetworkFailure() || error is HttpFailure && error.code == 401) lost(error)
            }
            fun finish(chat: Home) = chat.copy(
                submitting = chat.submitting - key,
                pendingReactions = chat.pendingReactions - id,
                failures = if (failed) chat.failures + (key to "Reaction unconfirmed. Check again after syncing.") else chat.failures,
                messages = if (failed) chat.messages else chat.messages.map { if (it.id == id) it.withMyReaction(accepted) else it },
            )
            if (data.botId == message.botId) {
                data = finish(data)
                refresh()
            } else chats[message.botId]?.let { chats[message.botId] = finish(it) }
        }
    }

    suspend fun picture(id: String) = checkNotNull(api).picture(id)
    suspend fun upload(resolver: android.content.ContentResolver, uri: android.net.Uri) =
        checkNotNull(api).upload(resolver, uri)

    suspend fun voice(file: java.io.File, text: String, reply: String?, botId: String?, pins: List<BotMention>) {
        check(data.canSend && botId == data.botId && safeInput(text) && data.verification.isEmpty())
        require(!text.clearsChat() && text.length <= MessageTextLimit && validMentions(text, pins, data.bots) == pins)
        val body = data.payload(text, UUID.randomUUID().toString(), reply) {
            if (pins.isNotEmpty()) put("mentions", wire.encodeToJsonElement(pins))
        }
        checkNotNull(api).voice(file, body)
        refresh()
    }

    fun safeInput(text: String) = api?.pair?.safeInput(text) == true

    fun send(text: String, reply: String? = null, retryId: String? = null, files: List<Attachment> = emptyList(),
        mentions: List<BotMention> = emptyList(), confirmedClear: Boolean = false): Boolean {
        if (text.length > MessageTextLimit || text.clearsChat() != confirmedClear) return false
        if (confirmedClear && (data.botId != null || !data.canSend || files.isNotEmpty() || reply != null)) return false
        if (!data.canQueue || (text.isBlank() && files.isEmpty()) || !safeInput(text) || data.refusesCode(text)) return false
        if (!data.online && (paymentCodeLike(text) || files.isNotEmpty() || retryId != null || text.trimStart().startsWith("/"))) return false
        val id = retryId ?: UUID.randomUUID().toString()
        val pins = if (data.botId == null) validMentions(text, mentions, data.bots) else emptyList()
        if (pins.size != mentions.size) return false
        if (id in data.submitting) return false
        val pending = Message(id, "user", text, replyToMessageId = reply, botId = data.botId, attachments = files,
            mentions = pins, createdAt = java.time.Instant.now().toString())
        data = data.copy(outgoing = (data.outgoing + pending).distinctBy { it.id }, failedSends = data.failedSends - id)
        if (!data.online) {
            data = data.sendResult(id, "Queued offline. Review and send when reconnected.")
            session.launch {
                try { persistChats() }
                catch (error: Exception) {
                    ensureActive()
                    if (data.botId == pending.botId) data = data.sendResult(id, "Couldn’t save on this phone. Copy your message.")
                }
            }
            return true
        }
        post(id, "messages", data.payload(text, id, reply, files) {
            if (pins.isNotEmpty()) put("mentions", wire.encodeToJsonElement(pins))
        })
        return true
    }

    fun discardDraft(id: String) {
        if (id !in data.failedSends || id in data.submitting) return
        data = data.copy(outgoing = data.outgoing.filterNot { it.id == id },
            failedSends = data.failedSends - id, failures = data.failures - id)
        checkpoint()
    }

    fun clearChat(): Boolean = send("/clear", retryId = data.outgoing.find { it.text.clearsChat() }?.id, confirmedClear = true)

    fun continueReply(message: Message) {
        if (data.canContinue(message)) send("Continue", message.id)
    }

    fun tryAgain(message: Message): Boolean =
        retryMessage(data.failedTurn, data.messages)?.id == message.id &&
            send(message.text, message.replyToMessageId, files = message.attachments, mentions = message.mentions.orEmpty())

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

    private fun post(id: String, path: String, body: JsonObject, label: String? = null) {
        val client = api ?: return
        val botId = data.botId
        val origin = data
        val outgoing = origin.outgoing.find { it.id == id }
        if (id in data.submitting || body.toString().contains(client.pair.token)) return
        data = data.copy(submitting = data.submitting + id, failures = data.failures - id)
        session.launch {
            fun finishSend(reason: String?) {
                fun updated(home: Home) = home.sendResult(id, reason).copy(submitting = home.submitting - id)
                if (data.botId == botId) data = updated(data)
                else chats[botId]?.let { chats[botId] = updated(it) }
                checkpoint()
            }
            try {
                if (outgoing != null) {
                    outbox.withLock {
                        if (!outgoing.text.clearsChat()) {
                            try { persistChats() }
                            catch (error: Exception) {
                                ensureActive()
                                finishSend("Couldn’t save on this phone. Free up space and retry.")
                                return@launch
                            }
                        }
                        val chat = if (data.botId == botId) data else chats[botId]
                        if (chat == null || chat.outgoing.none { it.id == id }) return@launch
                        if (chat.thread != origin.thread || chat.cleared != origin.cleared || !chat.canPostDraft(outgoing) || data.pairing) {
                            finishSend("Conversation changed. Review before retrying.")
                            return@launch
                        }
                        outgoing.replyToMessageId?.takeIf { target -> chat.messages.none { it.id == target } }?.let { target ->
                            require(target.matches(Regex("[a-zA-Z0-9_-]+")) && safeInput(target))
                            val page = client.around(target, botId, limit = 1)
                            if (target in chat.hidden || page.none { it.id == target && it.botId == botId && !it.computerOnly }) {
                                finishSend("Original message unavailable.")
                                return@launch
                            }
                        }
                        for (file in outgoing.attachments) if (!renew(file)) {
                            finishSend("Attachment expired. Attach it again.")
                            return@launch
                        }
                        client.getResponse(path, body)
                        ensureActive()
                        finishSend(null)
                    }
                } else client.getResponse(path, body)
                if (data.botId != botId) return@launch
                if (label != null) data = data.copy(answered = data.answered + (id to label), success = data.success + 1)
                refresh()
            } catch (e: Exception) {
                ensureActive()
                if (outgoing != null) {
                    finishSend(e.explanation())
                    if (data.botId == botId) {
                        if (e is HttpFailure && e.code == 401) lost(e) else refresh()
                    }
                    return@launch
                }
                if (data.botId != botId) return@launch
                if (e is HttpFailure && e.code in listOf(404, 409) && path.endsWith("/dismiss")) {
                    data = data.copy(answered = data.answered + (id to "Closed"), submitting = data.submitting - id)
                    refresh()
                    return@launch
                }
                val reason = when {
                    path.endsWith("/pass") && e is HttpFailure && e.code == 409 -> "Open the other bot to resolve its pending question."
                    path.endsWith("/pass") && e is HttpFailure && e.code == 404 -> "This bot is no longer available."
                    else -> e.explanation()
                }
                data = data.copy(failures = data.failures + (id to reason))
                if (e is HttpFailure && e.code == 409) {
                    refresh()
                }
                if (e.isNetworkFailure() || e is HttpFailure && e.code == 401) lost(e)
            }
            data = data.copy(submitting = data.submitting - id)
        }
    }

    private suspend fun NodApi.getResponse(path: String, body: JsonObject) {
        wire.decodeFromString<JsonObject>(request(path, body))
    }
}
