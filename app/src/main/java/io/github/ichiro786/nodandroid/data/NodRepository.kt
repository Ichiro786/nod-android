package io.github.ichiro786.nodandroid.data

import android.app.Application
import java.util.UUID
import android.net.ConnectivityManager
import android.net.Network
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
    val liveLines: List<LiveLine> = emptyList(),
    val retryRoots: Map<String, String> = emptyMap(),
    val outgoing: List<Message> = emptyList(),
    val streams: Streams = Streams(),
    // Running or queued turns this chat's owner started. Schedules, channel events, tasks and runs never count.
    val turns: Set<String> = emptySet(),
    // Activity can disappear before a terminal snapshot (including across reconnects).
    val awaitingTurns: Set<String> = emptySet(),
    val syncExpired: Boolean = false,
    val inactiveTurns: Set<String> = emptySet(),
    val handoffs: Map<String, String> = emptyMap(),
    val paymentRequests: List<Verification> = emptyList(),
    val phoneOffer: PhoneOffer? = null,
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
    /** Work the owner started from this chat that the host tracks as a task. Not this chat's turn, but still a reply on its way. */
    val delegated: List<Step> = emptyList(),
    /** The one owner of what this chat's run is doing. Null only in values built outside the repository. */
    val chatRun: ChatRun? = null,
    /** The newest owner turn the host knows, whatever became of it. */
    val latestTurn: Turn? = null,
    /** Messages the host accepted that no snapshot has shown yet. */
    val accepted: Set<String> = emptySet(),
    /** The owner stopped the last run. */
    val stopped: Boolean = false,
    val finished: Boolean = false,
    val earlier: Boolean = false,
    val paging: Boolean = false,
    val refreshing: Boolean = false,
    val refreshCount: Int = 0,
    val cached: Set<String> = emptySet(),
    val listUpdated: Map<String, Long> = emptyMap(),
    val listErrors: Set<String> = emptySet(),
    val submitting: Set<String> = emptySet(),
    val answered: Map<String, String> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    val success: Int = 0,
    val failedSends: Set<String> = emptySet(),
    /** Outgoing messages waiting for the computer to come back. */
    val held: Set<String> = emptySet(),
    /** Reactions being saved, by message: the emoji wanted, or empty to remove it. */
    val reacting: Map<String, String> = emptyMap(),
    val pendingQuestions: Set<String>? = null,
    val phoneSetup: PhoneSetup = PhoneSetup.Done,
    val context: ConversationInfo = ConversationInfo(),
    val chromeRevision: Long = 0,
    val traceRevision: Long = 0,
) {
    val bot get() = bots.find { it.id == botId }
    val online get() = connection == Connection.Connected
    val sending get() = outgoing.any { it.id !in failedSends && it.id !in held }
    fun withoutReplyText() = if (streams.active.isEmpty()) this
        else copy(streams = streams.withoutText(), chatRun = chatRun?.copy(movedAt = 0, mark = 0))

    val streaming get() = streams.active.values.any { it.turn !in background }
    // Only the current chat turn: owner-started, not a task, schedule run, channel event or background turn.
    val phase get() = chatRun?.phase ?: livePhase() ?: if (finished) RunPhase.Done else RunPhase.Idle
    val working get() = phase.live
    /**
     * Something the owner asked for here is still on its way, so the timeline shows it. The host turns longer requests
     * into tasks part way through, and those leave [turns]; without them the chat would look idle while Nod works.
     */
    val replying get() = working || (online && !stopped && phase != RunPhase.TimedOut && delegated.isNotEmpty())
    val stoppable get() = online && phase != RunPhase.Sending && (working || phase == RunPhase.TimedOut)
    val needsYou get() = bot?.status == "needs_you" || verification.isNotEmpty() || waiting().count > 0
    // Reconnecting with this chat already on screen is quiet: Nod only sleeps once the server is known to be gone.
    val awake get() = online || (connection == Connection.Checking && thread.isNotBlank())
    val state get() = pose
    val step get() = runLabel()
    // Keep voice and destructive controls exclusive while plain messages queue.
    val canSend get() = online && !sending && !streaming
    // Payment security codes stay on the computer: refuse code-like text while a payment verification is pending.
    fun refusesCode(text: String) = verification.isNotEmpty() && paymentCodeLike(text)

    fun canAnswer(message: Message) = online && message.botId == botId && verification.isEmpty() && message.pending &&
        message.role == "assistant" && !message.unsupported && !message.computerOnly &&
        (message.approval != null || message.openQuestion) && message.interaction?.open != false &&
        message.id !in hidden && message.id !in submitting && message.id !in answered

    // src/web/pages/chat.tsx offers Continue only on the latest host-authorized failure.
    fun canContinue(message: Message) = message.retryable && message.row == ChatRow.Reply &&
        message.botId == botId && message.id !in hidden && message == messages.lastOrNull() &&
        online && !working && !needsYou && !message.pending && message.turnId !in background

    fun justSucceeded(latest: List<Turn>, saved: List<Message> = emptyList()): Boolean {
        val sent = outgoing.map { it.id }.toSet() + accepted
        return latest.any { turn ->
            turn.status == "succeeded" && (turn.id in turns || turn.id in awaitingTurns ||
                (sent.isNotEmpty() && saved.any { it.id in sent && it.turnId == turn.id }))
        }
    }

    fun withActivity(items: List<Step>): Home {
        val scoped = items.filter { it.botId == botId }
        val (foreground, other) = scoped.partition { it.foreground }
        val hidden = other.map { it.turnId }.toSet()
        return copy(current = foreground.filterNot { it.turnId in inactiveTurns || it.turnId in background || it.turnId in hidden }, background = background + hidden, turns = turns - hidden,
            awaitingTurns = awaitingTurns + scoped.filter { it.delegated || (it.foreground && it.turnId !in inactiveTurns) }.map { it.turnId },
            delegated = other.filter { it.delegated },
            activity = (scoped + activity).distinctBy { Triple(it.turnId, it.step, it.since) }
            .sortedByDescending { it.since }.take(200))
    }
}

internal class NodRepository(private val store: PairingStore, private val connect: (Pairing) -> NodApi = { NodApi(it) }) {
    private val scope = MainScope()
    private var session = MainScope()
    private val mutable = MutableStateFlow(Home())
    val home = mutable.asStateFlow()
    private var data: Home
        get() = mutable.value
        set(value) {
            val next = value.copy(chatRun = value.nextRun(now(), System.currentTimeMillis()))
            val wasLive = mutable.value.syncReply
            mutable.value = next
            if (foreground && !wasLive && next.syncReply) ReplyService.start(store.context)
            if (!foreground && wasLive && !next.syncReply) {
                // Snapshot reconciliation can release a queued follow-up in this same main-loop pass.
                scope.launch { if (!linkNeeded) pauseLink() }
            }
            if (linkNeeded && next.syncReply) watch()
        }
    private var watchJob: Job? = null
    private var heardAt = 0L
    private var api: NodApi? = null
    private val outbox = Mutex()
    private val chats = linkedMapOf<String?, Home>()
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
    private var backgroundLimit: Job? = null
    private var foreground = false
    private var voiceLease = false
    private val linkNeeded get() = foreground || data.syncReply || voiceLease

    // The microphone FGS owns this lease, not the notification-only reply service.
    fun keepCallLink(enabled: Boolean) {
        if (voiceLease == enabled) return
        voiceLease = enabled
        if (!linkNeeded) pauseLink()
    }
    val isVisible get() = foreground
    private var stream: Job? = null
    private var refreshJob: Job? = null
    private var again = false
    private var snapshotJob: Job? = null
    private var snapshotQueued = false
    private var recovery: Job? = null
    private var networkWatch: Job? = null
    private var streamOpen = false
    private val drawerLock = Mutex()
    private var doneJob: Job? = null
    private val liveness = Liveness()
    private var savedChat: ChatCache? = null
    private var savedUnsent: List<Unsent> = emptyList()
    private var carried: List<Unsent> = emptyList()
    private val unsentLock = kotlinx.coroutines.sync.Mutex()
    private val lists = ListSync()
    private var scheduleTurns = emptySet<String>()
    private val drawerState = MutableStateFlow(DrawerMemory())
    val drawer = drawerState.asStateFlow()
    private val healthState = MutableStateFlow(ModelHealth())
    val health = healthState.asStateFlow()
    private var graceJob: Job? = null
    /** Files waiting in the composer. A new pairing or another chat starts with an empty one. */
    var uploads = tray()
        private set
    private fun tray() = UploadTray(session) { item, smaller, progress -> checkNotNull(api).upload(store.resolver, item, smaller, progress) }
    private fun now() = android.os.SystemClock.elapsedRealtime()

    /**
     * Covers both a live turn and its handoff to a task. The host has no "finished" event, just a hint to read again, and a hint can be
     * lost on the way. So a quiet run is checked against the host, less often as it goes on, and its clock keeps
     * moving so it can time out.
     */
    private fun watch() {
        if (watchJob?.isActive == true) return
        heardAt = now()
        watchJob = session.launch {
            var gap = 6_000L
            while (true) {
                delay(1_000)
                if (!linkNeeded || !data.syncReply) break
                if (now() - heardAt >= gap && data.connection == Connection.Connected) {
                    heardAt = now()
                    gap = (gap * 3 / 2).coerceAtMost(30_000)
                    follow()
                }
                data = data
            }
        }
    }

    init {
        scope.launch {
            try {
                val saved = store.load()
                val chat = saved?.let { runCatching { store.chat() }.getOrNull() }
                val places = saved?.let { runCatching { store.drawer() }.getOrNull() }
                val unsent = saved?.let { runCatching { store.unsent() }.getOrNull() }.orEmpty()
                val roots = saved?.let { runCatching { store.retryRoots() }.getOrNull() }.orEmpty()
                val live = saved?.let { runCatching { store.liveLines() }.getOrNull() }.orEmpty()
                switch(saved?.first?.let(connect), saved?.second ?: PhoneSetup.Done, chat, unsent, roots)
                data = data.copy(liveLines = live)
                if (places != null) drawerState.value = places
                saved?.let { runCatching { store.health() }.getOrNull() }?.let { healthState.value = it }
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
            val next = connect(candidate)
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

    fun chatVisited(id: String?) = arrange(drawerState.value.visit(id))
    fun togglePin(id: String?) = arrange(drawerState.value.pin(id))

    fun reorderBots(ids: List<String>) = arrange(drawerState.value.copy(botOrder = ids.toList()))

    private fun arrange(next: DrawerMemory) {
        if (next == drawerState.value) return
        drawerState.value = next
        session.launch {
            drawerLock.withLock {
                if (drawerState.value == next) runCatching { store.saveDrawer(next) }
                ensureActive()
            }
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
            snapshotJob?.cancelAndJoin()
            refreshJob?.cancelAndJoin()
            val unsent = if (next == null) emptyList() else (chats.values + data).flatMap { it.unsent() }
            drawerLock.withLock { store.save(next?.pair, newPairing) }
            if (next != null && !newPairing && data.retryRoots.isNotEmpty()) store.saveRetryRoots(data.retryRoots)
            switch(next, if (newPairing) PhoneSetup.Model else data.phoneSetup, unsent = unsent, roots = if (newPairing || next == null) emptyMap() else data.retryRoots)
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

    private fun switch(next: NodApi?, setup: PhoneSetup, chat: ChatCache? = null, unsent: List<Unsent> = emptyList(), roots: Map<String, String> = emptyMap()) {
        savedChat = null
        savedUnsent = emptyList()
        // Same Nod at a new address: the main chat is only known once it answers, so its messages wait for that.
        carried = if (chat == null) unsent.filter { it.message.botId == null } else emptyList()
        lists.reset()
        scheduleTurns = emptySet()
        drawerState.value = DrawerMemory()
        healthState.value = ModelHealth()
        session.cancel()
        chats.clear()
        liveness.reset()
        graceJob = null
        session = MainScope()
        uploads = tray()
        api = next
        work = next?.let { client ->
            WorkRepository(client, { if (api === client) refresh() }, { id ->
                if (api === client) data = data.copy(startingSchedules = data.startingSchedules + id)
            })
        }
        models = next?.let { ModelsRepository(it, session, setup == PhoneSetup.Model, store, ::connectionRefreshed) }
        library = next?.let { LibraryRepository(it, session, store) }
        trust = next?.let(::TrustRepository)
        companion = next?.let { CompanionRepository(it, store) }
        again = false
        data = if (next == null) Home(Connection.Unpaired) else Home(Connection.Checking, next.pair.origin, phoneSetup = setup, retryRoots = roots)
            .let { fresh -> if (chat == null) fresh else fresh.restore(chat) }
            .let { fresh -> if (fresh.thread.isBlank()) fresh else fresh.restore(unsent) }
        // A bot's chat isn't open yet: its messages wait there and go out when it is.
        for ((bot, mine) in unsent.groupBy { it.message.botId }) if (bot != null && next != null)
            chats[bot] = Home(Connection.Checking, next.pair.origin, botId = bot, thread = mine.first().thread, cleared = mine.first().cleared).restore(mine)
        if (foreground) retry()
        // Chat names its model and warns about a broken one, so the choice is read once up front.
        if (next != null) models?.load()
    }

    fun visible(value: Boolean) {
        if (foreground == value) return
        backgroundLimit?.cancel()
        foreground = value
        if (value) {
            if (data.syncExpired) data = data.copy(syncExpired = false)
            if (data.syncReply) ReplyService.start(store.context)
            if (networkWatch?.isActive != true) watchNetwork()
            // A delegated reply is no longer in turns. Switching to Checking here would
            // hide the reply until the resume snapshot arrives, even on a healthy host.
            reconnect(quiet = data.online && (data.replying || data.tasks.any { it.status == "working" } || liveness.fresh(now())))
        } else if (!linkNeeded) pauseLink()
        else backgroundLimit = scope.launch {
            delay(30 * 60_000L)
            if (!foreground && data.syncReply) data = data.copy(syncExpired = true)
        }
    }

    private fun pauseLink() {
        backgroundLimit?.cancel()
        networkWatch?.cancel()
        recovery?.cancel()
        stream?.cancel()
        streamOpen = false
        graceJob?.cancel()
        liveness.paused()
    }

    // Register while visible or receiving a reply. A default-route change bypasses the outstanding backoff
    // and any read still waiting for the previous Wi-Fi/mobile connection to time out.
    private fun watchNetwork() {
        networkWatch = scope.launch {
            val manager = store.connectivity ?: return@launch
            callbackFlow<Network?> {
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { trySend(network) }
                    override fun onLost(network: Network) { trySend(null) }
                }
                trySend(manager.activeNetwork)
                manager.registerDefaultNetworkCallback(callback)
                awaitClose { manager.unregisterNetworkCallback(callback) }
            }.distinctUntilChanged().drop(1).catch {
                // Restricted devices can still recover via SSE timeouts and snapshot retries.
            }.collect { network ->
                if (!linkNeeded || api == null || data.connection == Connection.Unauthorized) return@collect
                if (network == null) lost(HttpFailure(0)) else reconnect(quiet = true)
            }
        }
    }

    fun retry() = reconnect(quiet = data.online)

    private fun reconnect(quiet: Boolean) {
        val client = api ?: return
        stream?.cancel()
        streamOpen = false
        recovery?.cancel()
        snapshotJob?.cancel()
        refreshJob?.cancel()
        if (!quiet) {
            graceJob?.cancel()
            data = data.copy(connection = Connection.Checking)
        }
        refresh()
        if (!linkNeeded) return
        stream = session.launch {
            val frame = mutableListOf<Event>()
            val backoff = LinkBackoff()
            while (isActive) {
                var openedAt: Long? = null
                try {
                    events(client).collect { event ->
                        if (event.type != "trace") heardAt = now()
                        when (event.type) {
                            "connected" -> {
                                openedAt = now()
                                streamOpen = true
                                // v0.11.4 immediately emits refresh with its current revision.
                                // Opening headers alone cannot validate a failed snapshot.
                            }
                            "refresh" -> {
                                data = data.copy(context = data.context.copy(revision = event.eventRevision))
                                follow()
                            }
                            "chrome" -> data = data.copy(chromeRevision = data.chromeRevision + 1)
                            "activity" -> data = data.withActivity(event.items)
                            "trace" -> {
                                data = data.copy(traceRevision = data.traceRevision + 1)
                                if (event.turnId in data.turns) follow()
                            }
                            "delta" -> {
                                frame.add(event)
                                if (frame.size == 1) launch {
                                    delay(16)
                                    val merged = data.streams.appendFrame(data.thread, frame.filterNot { it.turnId in data.inactiveTurns }, data.botId)
                                    frame.clear()
                                    if (merged != data.streams) data = data.copy(streams = merged)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    ensureActive()
                    streamOpen = false
                    if (e is HttpFailure && e.code == 401) {
                        lost(e)
                        return@launch
                    }
                    // A proxy may reject only SSE. Confirm reachability with /state before
                    // clearing a live reply, then keep polling until events resume.
                    recover()
                }
                delay(backoff.next(openedAt?.let { now() - it } ?: 0L))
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

    private fun recover() {
        if (!linkNeeded || recovery?.isActive == true || data.connection == Connection.Unauthorized) return
        recovery = session.launch {
            val backoff = LinkBackoff()
            delay(backoff.next())
            while (isActive && linkNeeded && data.connection != Connection.Unauthorized) {
                if (snapshotJob?.isActive != true) follow()
                snapshotJob?.join()
                val healthy = data.online && graceJob?.isActive != true
                if (streamOpen && healthy) break
                delay(if (healthy) 6_000L else backoff.next())
            }
        }
    }

    private fun lost(error: Exception) {
        if (error is HttpFailure && error.code == 401) {
            recovery?.cancel()
            stream?.cancel()
            snapshotJob?.cancel()
        } else recover()
        val hold = liveness.hold(now(), data.online, linkNeeded && error.isNetworkFailure())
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
        val message = offlineReason(e)
        data = data.copy(connection = status, error = message, streams = Streams(), turns = emptySet(),
            current = emptyList(), delegated = emptyList(), handoffs = emptyMap())
    }

    fun selectChat(id: String?) {
        if (id == data.botId || (id != null && data.bots.none { it.id == id })) return
        snapshotJob?.cancel()
        refreshJob?.cancel()
        doneJob?.cancel()
        uploads.clear()
        // Keep recent conversations in memory for this pairing only. Never restore stale activity or actions.
        chats[data.botId] = data
        val cached = chats.remove(id)
        while (chats.size > 6) {
            val victim = chats.entries.firstOrNull { it.value.outgoing.isEmpty() } ?: break
            chats.remove(victim.key)
        }
        data = Home(Connection.Checking, data.origin, bots = data.bots, botId = id, liveLines = data.liveLines, retryRoots = data.retryRoots, phoneSetup = data.phoneSetup,
            submitting = cached?.let { it.submitting.intersect(it.outgoing.map(Message::id).toSet()) }.orEmpty(),
            thread = cached?.thread.orEmpty(), cleared = cached?.cleared, messages = cached?.messages.orEmpty(),
            outgoing = cached?.outgoing.orEmpty(), failedSends = cached?.failedSends.orEmpty(), held = cached?.held.orEmpty(),
            failures = cached?.failures.orEmpty(), tasks = cached?.tasks.orEmpty(), schedules = cached?.schedules.orEmpty(),
            verification = cached?.verification.orEmpty(), hidden = cached?.hidden.orEmpty())
        refresh()
    }

    fun refresh() {
        lists.forceAll()
        refreshLists(queue = true)
    }

    /** The server said something changed. Lists that can tell they didn't are left alone. */
    private fun follow() = refreshLists(queue = true)

    fun refreshManually() {
        lists.forceAll()
        refreshLists(queue = false)
    }

    // Tasks and schedule history may be slow. Never put a terminal chat refresh behind
    // those calls. Coalesce bursts but retain one trailing read for hints received in flight.
    private fun refreshSnapshot(client: NodApi, queue: Boolean) {
        if (snapshotJob?.isActive == true) {
            if (queue) snapshotQueued = true
            return
        }
        snapshotJob = session.launch {
            do {
                snapshotQueued = false
                val botId = data.botId
                val known = data.accepted
                try {
                    // Fetch the selected chat alongside state. A deleted bot still falls
                    // back to the main chat even if its messages endpoint returns 404.
                    val (snapshot, page) = coroutineScope {
                        val messages = botId?.let {
                            async { runCatching { client.get<Page>("bots/$it/messages") } }
                        }
                        val state = client.get<Snapshot>("state")
                        state to messages?.await()
                    }
                    if (botId != null && snapshot.bots.none { it.id == botId }) {
                        selectChat(null)
                        return@launch
                    }
                    val chatPage = page?.getOrThrow()
                    applySnapshot(if (chatPage == null) snapshot else snapshot.copy(
                        messages = chatPage.messages, hasEarlierMessages = chatPage.hasMore, chatClearedAt = null,
                        hiddenMessageIds = emptyList(),
                    ), known)
                    settleOlder(client, botId, (chatPage?.messages ?: snapshot.messages).map { it.id }.toSet())
                } catch (e: Exception) {
                    ensureActive()
                    lost(e)
                    ensureActive()
                }
                learnHealth()
                data.chatCache()?.takeIf { it != savedChat && !data.pairing }?.let { chat ->
                    if (runCatching { store.saveChat(chat) }.isSuccess) savedChat = chat
                    ensureActive()
                }
            } while (snapshotQueued)
        }
    }

    private fun refreshLists(queue: Boolean) {
        val client = api ?: return
        refreshSnapshot(client, queue)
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
                    val state = snapshotJob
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
                        // The snapshot says whether a schedule ran, so it decides whether the long history is needed.
                        state?.join()
                        val turns = scheduleTurns
                        if (!lists.planRuns(items, turns)) return@loadList
                        val runs = try { client.get<Runs>("schedule-runs?limit=100").runs.also { lists.runsFetched(items, turns) } }
                        catch (_: Exception) { currentCoroutineContext().ensureActive(); lists.runsFailed(); emptyList() }
                        // The onboarding brief is hidden from /schedules. Match its delivery only
                        // against messages already scoped to this chat, never display its raw preview.
                        data = data.copy(runs = runs.filter { it.scheduleId in ids },
                            firstBriefIds = runs.filter { it.title == "Your first morning brief" }
                                .mapNotNull { it.messageId }.toSet())
                    } }
                }
                snapshotJob?.join()
                if (data.listUpdated.isNotEmpty() && !data.pairing) {
                    runCatching { store.saveSummary(data.summary()) }
                    ensureActive()
                }
                data = data.copy(refreshing = false, refreshCount = data.refreshCount + 1)
            } while (again)
        }
    }

    /** What this chat uses: the bot's own model, or Nod's chat model. */
    fun chatModel(): ModelSelection? = data.bot?.model.selection() ?: models?.state?.value?.snapshot?.selection

    private var observedModel: Pair<String?, ModelSelection>? = null
    private var modelSince = 0L

    private fun connectionRefreshed(connection: ModelConnection) = saveHealth(healthState.value.refreshed(connection))

    private fun learnHealth() {
        val snapshot = models?.state?.value?.snapshot
        val choice = chatModel()
        val model = choice?.let { data.botId to it.copy(effort = "") }
        if (model != null && model != observedModel) {
            // Opening another chat is not a change of model. Only a change within this one dates the choice.
            modelSince = if (observedModel != null && observedModel?.first == data.botId) System.currentTimeMillis() else 0
            observedModel = model
        }
        saveHealth(healthState.value.learn(data.messages, choice, snapshot?.connections.orEmpty(), modelSince))
    }

    private fun saveHealth(next: ModelHealth) {
        if (next == healthState.value) return
        healthState.value = next
        session.launch { runCatching { store.saveHealth(next) }; ensureActive() }
    }

    /** Changes this chat's model: the bot's own when a bot is open, otherwise Nod's. Never called without a tap. */
    fun switchModel(choice: ModelSelection, resend: Message?, done: (String?) -> Unit) {
        val bot = data.bot
        val botId = data.botId
        fun finish() {
            val failed = resend != null && (data.botId != botId || !sendAgain(resend))
            done(if (failed) "Model changed, but the message couldn’t be resent. Review it and try again." else null)
        }
        if (bot == null) models?.select(choice, ::finish)
        else session.launch {
            try { saveBot(bot, choice); finish() }
            catch (e: Exception) { ensureActive(); done(e.serverMessage() ?: e.explanation()) }
        }
    }

    /** Saved IDs are deduplicated by the host. Only an unconfirmed POST may reuse its ID. */
    fun sendAgain(message: Message): Boolean =
        data.retryTarget(message) != null && send(message.displayText ?: message.text, message.replyToMessageId, replaces = message.id, files = message.attachments, mentions = message.mentions.orEmpty(), quote = message.quotedText)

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

    /** [known] are the accepted messages this read began after, so the answer accounts for them. */
    private fun applySnapshot(s: Snapshot, known: Set<String>) {
        liveness.snapshot(now())
        graceJob?.cancel()
        val old = data
        val botId = old.botId
        chats.entries.removeAll { (id, chat) -> chat.thread != s.threadId || (id != null && s.bots.none { it.id == id }) }
        val same = old.thread == s.threadId && old.cleared == s.chatClearedAt
        val turns = s.turns.filter { it.botId == botId }
        scheduleTurns = workSignature(s.turns, botId, "schedule")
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
        // A request that became a task keeps writing its reply here, so its text stays until its turn is over.
        val writing = running + turns.filter { it.owner && it.status == "running" }.map { it.id } - waiting
        val retired = latest.mapNotNull { it.streamId } + streams.active.filterValues { it.turn !in writing }.keys
        val messages = older.map { it.withPending(pending) } + latest
        val failedTurn = failedOwnerTurn(turns, messages, background)
        val latestTurn = turns.filter { it.owner && it.id !in background }.maxByOrNull { it.createdAt }
        data = old.copy(
            context = s.conversation(botId),
            tasks = if ("Tasks" in old.listUpdated) old.tasks else s.tasks?.filter { it.visibleIn(botId) } ?: old.tasks,
            latestTurn = latestTurn, accepted = if (same) old.accepted - known - ids else emptySet(),
            stopped = same && old.stopped && running.isEmpty(),
            bots = s.bots, connection = Connection.Connected, error = null, thread = s.threadId, cleared = s.chatClearedAt,
            hidden = (if (same) old.hidden else emptySet()) + s.hiddenMessageIds, messages = messages, outgoing = old.outgoing.filter { it.id !in ids && (same || it.id in old.held) }, held = old.held - ids,
            failedSends = old.failedSends - ids, turns = running, background = background, failedTurn = failedTurn, streams = streams.retire(retired),
            awaitingTurns = running + turns.filter { it.id in old.awaitingTurns && same && it.status in setOf("running", "queued") && it.id !in waiting }.map { it.id },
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
            finished = ended || old.finished,
            reacting = if (same) old.reacting else emptyMap(),
        ).withActivity(s.activity).settleReactions()
        val (settled, due) = data.release(old)
        data = settled
        for (message in due) deliver(message)
        val retained = data.liveLines.filter { it.thread == data.thread && (it.message.botId != botId || it.cleared == data.cleared) }
        if (retained.size != data.liveLines.size) updateLive(retained)
        if (botId == null && carried.isNotEmpty()) {
            val mine = carried.filter { it.thread == s.threadId && it.cleared == s.chatClearedAt }
            carried = emptyList()
            val restored = data.restore(mine)
            val (ready, pendingSends) = restored.release(restored)
            data = ready
            pendingSends.forEach(::deliver)
        }
        keepUnsent()
        if (!foreground && old.syncReply && !data.syncReply) ReplyService.completed(store.context, s, old, data)
        if (ended) {
            doneJob?.cancel()
            doneJob = session.launch {
                delay(3000)
                data = data.copy(finished = false)
            }
        }
    }

    /** The snapshot holds only recent messages. Read older waiting approvals again, or one that closed stays open here. */
    private suspend fun settleOlder(client: NodApi, botId: String?, latest: Set<String>) {
        val left = data.messages.filter { it.approval?.state == "pending" && it.id !in latest && actionId.matches(it.id) }
            .map { it.id }.takeLast(3).toMutableList()
        while (left.isNotEmpty()) {
            val id = left.removeAt(left.lastIndex)
            val page = try { client.around(id, botId) } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                continue
            }
            if (client !== api || data.botId != botId) return
            val fresh = page.filter { it.botId == botId }.associateBy { it.id }
            left.removeAll(fresh.keys)
            data = data.copy(messages = data.messages.map { old ->
                if (old.id in latest) old else fresh[old.id]?.withPending(data.pendingQuestions) ?: old
            })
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

    fun dismiss(m: Message) {
        if (!data.currentCard(m) || !m.openQuestion) return
        val id = m.id
        val target = m.interaction?.let {
            if (wireUuid.matches(it.id)) "interactions/${it.id}" else return
        } ?: if (wireUuid.matches(id)) "messages/$id" else return
        post(id, "$target/dismiss", buildJsonObject {}, "Dismissed")
    }

    fun pass(id: String) {
        if (!data.online || data.verification.isNotEmpty() || !wireUuid.matches(id)) return
        if (data.messages.none { m ->
            m.id == id && m.botId == data.botId && m.id !in data.hidden && m.id !in data.answered &&
                m.turnId !in data.verification && m.passBot()?.let { target -> data.bots.any { it.id == target } } == true
        }) return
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

    /** Toggles the owner's [emoji] on [message]. It shows at once; a failure keeps it on screen to retry or undo. */
    fun react(message: Message, emoji: String) =
        saveReaction(message, emoji.takeUnless { it == data.ownReaction(message) }.orEmpty())

    /** Sends a reaction that failed to save again. */
    fun retryReaction(message: Message) { data.reacting[message.id]?.let { saveReaction(message, it) } }

    private fun saveReaction(message: Message, wanted: String) {
        val client = api ?: return
        val id = "react:${message.id}"
        if (!data.canReact(message) || id in data.submitting) return
        val botId = data.botId
        data = data.copy(reacting = data.reacting + (message.id to wanted), submitting = data.submitting + id, failures = data.failures - id)
        session.launch {
            val failure = try {
                client.getResponse("messages/${message.id}/reaction", buildJsonObject { put("reaction", JsonPrimitive(wanted.ifEmpty { null })) })
                null
            } catch (e: Exception) {
                ensureActive()
                if (e is HttpFailure && e.code == 401) lost(e)
                e.explanation()
            }
            fun settled(home: Home) = if (failure != null) home.copy(submitting = home.submitting - id, failures = home.failures + (id to failure))
                else home.copy(submitting = home.submitting - id, reacting = home.reacting - message.id,
                    messages = home.messages.map { if (it.id == message.id) it.reacted(wanted.ifEmpty { null }) else it })
            if (data.botId != botId) { chats[botId]?.let { chats[botId] = settled(it) }; return@launch }
            data = settled(data)
            if (failure == null) refresh()
        }
    }

    /** Puts the reaction back the way the server has it. */
    fun undoReaction(id: String) { data = data.copy(reacting = data.reacting - id, failures = data.failures - "react:$id") }

    /** Takes a message that never reached the server out of the chat. */
    fun discard(id: String) {
        if (id !in data.failedSends && id !in data.held || id in data.submitting) return
        data = data.copy(outgoing = data.outgoing.filterNot { it.id == id }, failedSends = data.failedSends - id, held = data.held - id, failures = data.failures - id)
        keepUnsent()
    }

    suspend fun picture(id: String) = checkNotNull(api).picture(id)

    suspend fun voice(file: java.io.File, text: String, reply: String?, botId: String?, pins: List<BotMention>, quote: String? = null) {
        check(data.canSend && botId == data.botId && safeInput(text) && data.verification.isEmpty())
        require(!text.clearsChat() && text.length <= MessageTextLimit && validMentions(text, pins, data.bots) == pins)
        val body = data.payload(text, UUID.randomUUID().toString(), reply) {
            data.reference(reply, quote)?.let { put("replyQuote", it.text) }
            data.seen()?.let { put("seenMessageId", it) }
            if (pins.isNotEmpty()) put("mentions", wire.encodeToJsonElement(pins))
        }
        checkNotNull(api).voice(file, body)
        refresh()
    }

    private val liveLock = Mutex()
    private fun updateLive(lines: List<LiveLine>) {
        data = data.copy(liveLines = lines)
        session.launch {
            liveLock.withLock {
                runCatching { store.saveLive(data.liveLines) }.onFailure {
                    ensureActive()
                    data = data.copy(error = "Could not save this phone’s call history.")
                }
            }
        }
    }

    fun mirrorLive(lines: List<Pair<String, String>>) {
        if (data.thread.isBlank() || data.verification.isNotEmpty() || data.pairing) return
        val safe = lines.filter { (role, text) -> role in setOf("user", "assistant") && safeInput(text) }
        if (safe.isNotEmpty()) updateLive(data.withLiveLines(safe))
    }

    fun safeInput(text: String) = api?.pair?.safeInput(text) == true

    fun send(text: String, reply: String? = null, retryId: String? = null, files: List<Attachment> = emptyList(),
        mentions: List<BotMention> = emptyList(), confirmedClear: Boolean = false, quote: String? = null, afterTurn: Boolean = false, replaces: String? = null): Boolean {
        if (text.length > MessageTextLimit || text.clearsChat() != confirmedClear) return false
        if (confirmedClear && (data.botId != null || !data.canSend || files.isNotEmpty() || reply != null)) return false
        val deferred = afterTurn && data.replying && !confirmedClear
        val hold = (data.canHold || deferred) && !confirmedClear
        val reference = if (quote == null) null else runCatching { data.reference(reply, quote) }.getOrNull() ?: return false
        if (!data.canQueue && !hold || (text.isBlank() && files.isEmpty()) || !safeInput(text) || data.refusesCode(text)) return false
        val id = data.deliveryId(retryId) ?: return false
        val pins = if (data.botId == null) validMentions(text, mentions, data.bots) else emptyList()
        if (pins.size != mentions.size) return false
        if (id in data.submitting) return false
        val pending = Message(id, "user", text, replyToMessageId = reply, botId = data.botId, attachments = files,
            mentions = pins, replyTo = reference, afterTurn = deferred,
            seenMessageId = if (confirmedClear) null else data.seen(), createdAt = java.time.Instant.now().toString())
        data = data.copy(retryRoots = data.rootsAfterSend(id, replaces), outgoing = (data.outgoing + pending).distinctBy { it.id }, failedSends = data.failedSends - id,
            held = if (hold) data.held + id else data.held, failures = data.failures - id, stopped = false)
        if (!hold) deliver(pending)
        keepUnsent()
        return true
    }

    private fun deliver(message: Message) = post(message.id, "messages", data.payload(message.text, message.id, message.replyToMessageId, message.attachments) {
        message.replyTo?.takeIf { it.isQuote && it.id == message.replyToMessageId }?.let { put("replyQuote", it.text) }
        message.seenMessageId?.let { put("seenMessageId", it) }
        message.mentions?.takeIf { it.isNotEmpty() }?.let { put("mentions", wire.encodeToJsonElement(it)) }
    })

    /** Saves what the host hasn't confirmed, so closing the app loses nothing the owner sent. */
    private fun keepUnsent() {
        val now = carried + (chats.values + data).flatMap { it.unsent() }
        if (now == savedUnsent || data.pairing) return
        savedUnsent = now
        // One at a time, each writing the latest, so an older list can never land last.
        session.launch { unsentLock.withLock { runCatching { store.saveUnsent(savedUnsent) } }; ensureActive() }
    }

    suspend fun changeContext(expected: Home, command: ConversationCommand) {
        val client = checkNotNull(api)
        check(data.online && data.thread == expected.thread && data.botId == expected.botId && data.origin == expected.origin)
        if (command == ConversationCommand.Restart) check(data.context.recovery == expected.context.recovery)
        if (command == ConversationCommand.Reset || command == ConversationCommand.Forget) {
            check(data.outgoing.isEmpty() && chats.values.none { it.outgoing.isNotEmpty() } && carried.isEmpty())
        }
        val response = wire.decodeFromString<JsonObject>(client.request(command.path, data.commandBody(command)))
        command.verify(response, expected.thread)
        if (client === api) refresh()
    }

    fun clearChat(): Boolean = send("/clear", retryId = data.outgoing.find { it.text.clearsChat() }?.id, confirmedClear = true)

    fun continueReply(message: Message) {
        if (data.canContinue(message)) send("Continue", message.id)
    }

    fun tryAgain(message: Message): Boolean =
        retryMessage(data.failedTurn, data.messages)?.id == message.id &&
            sendAgain(message)

    fun approve(message: Message, approved: Boolean) {
        val request = data.approvalRequest(message, approved) ?: return
        post(message.id, request.path, request.body, request.receipt)
    }

    fun reword(message: Message, text: String): Boolean {
        if (!data.currentCard(message) || text.length > 4_000 || !safeApprovalText(text)) return false
        val approval = message.approval ?: return false
        val trimmed = text.trim()
        if (trimmed == approval.body?.trim()) return false
        val prompt = if (approval.generic) "Don’t run this action. Revise it as follows and ask me again before proceeding:"
            else "Don’t send that draft. Use exactly this text instead, and ask me again before sending:"
        return send("$prompt\n\n$trimmed", reply = message.id)
    }

    fun choose(message: Message, ids: List<String>, written: String) {
        if (!safeInput(written)) return
        val request = data.choiceRequest(message, ids, written) ?: return
        if (safeInput(request.receipt)) post(message.id, request.path, request.body, request.receipt)
    }

    /** Stops the run on the host. The phone settles either way, and says so when the host couldn't be told. */
    fun stop() {
        val client = api ?: return
        val botId = data.botId
        if ("stop" in data.submitting) return
        data = data.copy(submitting = data.submitting + "stop", failures = data.failures - "stop")
        session.launch {
            val failure = stopOnHost(client, botId)
            if (data.botId == botId) data = data.settleStop(failure)
            if (failure == null) refresh()
        }
    }

    private suspend fun stopOnHost(client: NodApi, botId: String?): String? = try {
        client.getResponse("thread/stop", buildJsonObject { botId?.let { put("botId", it) } })
        null
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        if (e.isNetworkFailure()) "Couldn’t reach your computer to stop this. Nod may still finish it."
        else "Your computer didn’t confirm the stop. Nod may still finish this."
    }

    /** Sends the message a stuck run belongs to again, after stopping that run on the host. */
    fun restart() {
        val client = api ?: return
        val botId = data.botId
        val message = data.restartable() ?: return
        if ("stop" in data.submitting) return
        data = data.copy(submitting = data.submitting + "stop", failures = data.failures - "stop")
        session.launch {
            val failure = stopOnHost(client, botId)
            if (data.botId != botId) return@launch
            data = data.settleStop(failure)
            if (failure == null && !sendAgain(message)) data = data.copy(failures = data.failures + ("stop" to "Stopped, but couldn’t resend. Review the message and try again."))
        }
    }

    fun stopTask(message: Message) {
        if (!data.currentCard(message)) return
        val id = message.id
        val task = message.work?.takeIf { it.kind == "task" && wireUuid.matches(it.id) } ?: return
        if (data.tasks.any { it.id == task.id && it.botId == data.botId }) {
            post(id, "tasks/${task.id}/stop", buildJsonObject {}, "Stopped")
        }
    }

    private fun post(id: String, path: String, body: JsonObject, label: String? = null) {
        val client = api ?: return
        val botId = data.botId
        val origin = data
        val outgoing = origin.outgoing.find { it.id == id }
        if (id in data.submitting || !client.pair.safeInput(body.toString())) return
        data = data.copy(submitting = data.submitting + id, failures = data.failures - id)
        session.launch {
            fun finishSend(reason: String?) {
                fun updated(home: Home) = home.sendResult(id, reason).copy(submitting = home.submitting - id,
                    accepted = if (reason == null && outgoing?.text?.clearsChat() == false) home.accepted + id else home.accepted)
                if (data.botId == botId) data = updated(data)
                else chats[botId]?.let { chats[botId] = updated(it) }
                keepUnsent()
            }
            try {
                if (outgoing != null) {
                    outbox.withLock {
                        val chat = if (data.botId == botId) data else chats[botId]
                        if (chat == null || chat.outgoing.none { it.id == id }) return@launch
                        if (chat.thread != origin.thread || chat.cleared != origin.cleared || chat.refusesCode(outgoing.text)) {
                            finishSend("Conversation changed. Review before retrying.")
                            return@launch
                        }
                        outgoing.replyToMessageId?.takeIf { target -> outgoing.quotedText != null || chat.messages.none { it.id == target } }?.let { target ->
                            require(target.matches(Regex("[a-zA-Z0-9_-]+")) && safeInput(target))
                            val page = client.around(target, botId, limit = 1)
                            val quote = outgoing.quotedText
                            if (target in chat.hidden || page.none { it.id == target && it.botId == botId && !it.computerOnly &&
                                    (quote == null || (quote in it.quotable && it.turnId !in chat.verification)) }) {
                                finishSend("Original message unavailable.")
                                return@launch
                            }
                        }
                        for (file in outgoing.attachments) if (!renew(file)) {
                            finishSend("Attachment expired. Attach it again.")
                            return@launch
                        }
                        // Persist before POST so a process death after acceptance cannot duplicate the bubble.
                        if (id in data.retryRoots) store.saveRetryRoots(data.retryRoots)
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
                    finishSend(e.serverMessage() ?: e.explanation())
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
                if (e is HttpFailure && e.code in listOf(404, 409) && path.endsWith("/select")) {
                    val reason = e.serverMessage() ?: "This card is no longer open."
                    data = data.copy(failures = data.failures + (id to reason), submitting = data.submitting - id)
                    refresh()
                    return@launch
                }
                val reason = when {
                    path.endsWith("/pass") && e is HttpFailure && e.code == 409 -> "Open the other bot to resolve its pending question."
                    path.endsWith("/pass") && e is HttpFailure && e.code == 404 -> "This bot is no longer available."
                    else -> e.serverMessage() ?: e.explanation()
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

/** Why the phone can't reach Nod, for the banner. 502–504 and Cloudflare's 52x and 530 all mean a proxy with no Nod behind it. */
internal fun offlineReason(e: Exception): String {
    val code = (e as? HttpFailure)?.code
    return when {
        code == 401 || code == 403 -> e.explanation()
        code in 502..504 || code in 520..530 -> "The address works, but Nod isn’t behind it. Your computer may be asleep, or its tunnel address changed."
        code == 404 -> "There’s no Nod at this address any more. It probably changed."
        code != null && code >= 500 -> "Nod had a problem on your computer. Showing what’s saved on this phone."
        code != null && code >= 400 -> "Nod turned this phone’s request down. Update Nod on your computer if this keeps happening."
        e is java.net.UnknownHostException -> "This address no longer exists, or the phone is offline. Showing what’s saved here."
        e !is java.io.IOException -> "Nod answered with something this app can’t read. Update Nod or this app."
        else -> "Your computer is asleep or offline. Showing what’s saved on this phone."
    }
}
