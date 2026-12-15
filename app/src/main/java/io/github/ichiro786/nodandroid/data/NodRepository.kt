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
    val thread: String = "",
    val cleared: String? = null,
    val messages: List<Message> = emptyList(),
    val outgoing: List<Message> = emptyList(),
    val streams: Streams = Streams(),
    val turns: Set<String> = emptySet(),
    val verification: Set<String> = emptySet(),
    val tasks: List<Task> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    val runs: List<Run> = emptyList(),
    val activity: List<Step> = emptyList(),
    val current: List<Step> = emptyList(),
    val recent: Boolean = false,
    val finished: Boolean = false,
    val earlier: Boolean = false,
    val paging: Boolean = false,
    val refreshing: Boolean = false,
    val listErrors: Set<String> = emptySet(),
    val submitting: Set<String> = emptySet(),
    val answered: Map<String, String> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    val success: Int = 0,
    val failedSends: Set<String> = emptySet(),
    val pendingQuestions: Set<String>? = null,
) {
    val online get() = connection == Connection.Connected
    val working get() = turns.isNotEmpty() || streams.active.isNotEmpty() || current.isNotEmpty() ||
        tasks.any { it.status == "working" } || outgoing.any { it.id !in failedSends }
    val needsYou get() = verification.isNotEmpty() || messages.any { it.pending } ||
        tasks.any { it.status == "needs_you" }
    val state get() = pose(
        online, needsYou, recent || current.isNotEmpty() || streams.active.isNotEmpty() ||
            tasks.any { it.status == "working" }, working, finished,
    )
    val step get() = (current.firstOrNull()?.let { it.step ?: it.title }
        ?: tasks.firstOrNull { it.status == "working" }?.let { it.now.ifBlank { it.title } })
        ?.takeUnless(sensitive::containsMatchIn)
        ?: if (state == NodState.Thinking) "Thinking" else "Working"
    val canSend get() = online && verification.isEmpty() && messages.none { it.pending && (it.restricted || it.unsupported) }

    fun canAnswer(message: Message) = online && verification.isEmpty() && message.pending &&
        message.role == "assistant" && !message.unsupported && !message.restricted &&
        message.id !in submitting && message.id !in answered

    fun justSucceeded(latest: List<Turn>, saved: List<Message> = emptyList()): Boolean {
        val sent = outgoing.map { it.id }.toSet()
        return latest.any { turn ->
            turn.status == "succeeded" && (turn.id in turns ||
                (sent.isNotEmpty() && saved.any { it.id in sent && it.turnId == turn.id }))
        }
    }

    fun withActivity(items: List<Step>): Home {
        val main = items.filter { it.botId == null }
        return copy(current = main, activity = (main + activity).distinctBy { Triple(it.turnId, it.step, it.since) }
            .sortedByDescending { it.since }.take(200))
    }
}

internal class NodRepository(private val store: PairingStore) {
    private val scope = MainScope()
    private var session = MainScope()
    private val mutable = MutableStateFlow(Home())
    val home = mutable.asStateFlow()
    private var data: Home
        get() = mutable.value
        set(value) { mutable.value = value }
    private var api: NodApi? = null
    var models: ModelsRepository? = null
        private set
    private var foreground = false
    private var stream: Job? = null
    private var refreshJob: Job? = null
    private var again = false
    private var recentJob: Job? = null
    private var doneJob: Job? = null

    init {
        scope.launch {
            try {
                switch(store.load()?.let(::NodApi))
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
        }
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
            store.save(next?.pair)
            switch(next, newPairing)
        } catch (_: Exception) {
            data = data.copy(pairing = false, pairErrors = PairErrors(connection = "Couldn’t update secure storage. Please try again."))
        }
    }

    private fun switch(next: NodApi?, newPairing: Boolean = false) {
        session.cancel()
        session = MainScope()
        api = next
        models = next?.let { ModelsRepository(it, session, newPairing) }
        again = false
        data = if (next == null) Home(Connection.Unpaired) else Home(Connection.Checking, next.pair.origin)
        if (foreground) retry()
        if (newPairing) models?.load()
    }

    fun visible(value: Boolean) {
        foreground = value
        if (value) retry() else stream?.cancel()
    }

    fun retry() {
        val client = api ?: return
        stream?.cancel()
        data = data.copy(connection = Connection.Checking, error = null)
        refresh()
        stream = session.launch {
            val frame = mutableListOf<Event>()
            var wait = 1000L
            while (isActive) {
                try {
                    events(client).collect { event ->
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
                                    val merged = data.streams.appendFrame(data.thread, frame)
                                    frame.clear()
                                    if (merged != data.streams) {
                                        data = data.copy(streams = merged)
                                        if (merged.active.isNotEmpty()) busy()
                                    }
                                }
                            }
                        }
                        wait = 1000L
                    }
                } catch (e: Exception) {
                    ensureActive()
                    offline(e)
                }
                delay((wait + Random.nextLong(500)).coerceAtMost(30000))
                wait = (wait * 2).coerceAtMost(30000)
            }
        }
    }

    private fun events(client: NodApi) = callbackFlow<Event> {
        val source = client.events(object : EventSourceListener() {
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

    private fun offline(e: Exception) {
        val status = if (e is HttpFailure && e.code == 401) Connection.Unauthorized else Connection.Offline
        data = data.copy(connection = status, error = e.explanation())
    }

    fun refresh() {
        val client = api ?: return
        if (refreshJob?.isActive == true) {
            again = true
            return
        }
        refreshJob = session.launch {
            do {
                again = false
                data = data.copy(refreshing = true)
                try {
                    applySnapshot(client.get("state"))
                    coroutineScope {
                        launch { loadList("Tasks") {
                            val items = client.get<List<Task>>("tasks").filter { it.botId == null }
                            data = data.copy(tasks = items)
                        } }
                        launch { loadList("Scheduled") {
                            val items = client.get<List<Schedule>>("schedules").filter { it.botId == null }
                            data = data.copy(schedules = items)
                            val ids = items.map { it.id }.toSet()
                            val runs = client.get<Runs>("schedule-runs?limit=100").runs.filter { it.scheduleId in ids }
                            data = data.copy(runs = runs)
                        } }
                    }
                } catch (e: Exception) {
                    ensureActive()
                    offline(e)
                }
                data = data.copy(refreshing = false)
            } while (again)
        }
    }

    private suspend fun loadList(name: String, block: suspend () -> Unit) {
        try {
            block()
            data = data.copy(listErrors = data.listErrors - name)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            data = data.copy(listErrors = data.listErrors + name)
        }
    }

    private fun applySnapshot(s: Snapshot) {
        val old = data
        val same = old.thread == s.threadId && old.cleared == s.chatClearedAt
        val turns = s.turns.filter { it.botId == null }
        val running = turns.filter { it.status in listOf("running", "queued") }.map { it.id }.toSet()
        val completed = turns.filter { it.id !in running }.map { it.id }.toSet()
        val latest = s.messages.filter { it.botId == null }
        val ended = same && old.justSucceeded(turns, latest)
        val ids = latest.map { it.id }.toSet()
        val overlap = old.messages.indexOfFirst { it.id in ids }
        val older = if (same && s.hasEarlierMessages && overlap > 0)
            old.messages.take(overlap).filterNot { it.id in s.hiddenMessageIds } else emptyList()
        val streams = if (same) old.streams else Streams()
        val retired = latest.mapNotNull { it.streamId } + streams.active.filterValues { it.turn in completed }.keys
        val pending = s.pendingAnswerChoiceMessageIds?.toSet()
        val messages = (older + latest).map { it.withPending(pending) }
        data = old.copy(
            connection = Connection.Connected, error = null, thread = s.threadId, cleared = s.chatClearedAt,
            messages = messages, outgoing = if (same) old.outgoing.filterNot { it.id in ids } else emptyList(),
            failedSends = old.failedSends - ids, turns = running, streams = streams.retire(retired),
            pendingQuestions = pending, verification = s.verificationRequests.filter { it.botId == null }.map { it.turnId }.toSet(),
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
        if (data.paging) return
        data = data.copy(paging = true)
        session.launch {
            try {
                val path = "messages?before=${java.net.URLEncoder.encode(first.createdAt, "UTF-8")}&beforeId=${first.id}&threadId=${data.thread}"
                val page = client.get<Page>(path)
                if (first.id == data.messages.firstOrNull()?.id) {
                    val older = page.messages.filter { it.botId == null }.map { it.withPending(data.pendingQuestions) }
                    data = data.copy(messages = (older + data.messages).distinctBy { it.id }, earlier = page.hasMore)
                }
            } catch (e: Exception) {
                ensureActive()
                offline(e)
            }
            data = data.copy(paging = false)
        }
    }

    private fun payload(text: String, id: String, reply: String?, extra: JsonObjectBuilder.() -> Unit = {}) =
        buildJsonObject {
            put("text", text)
            put("attachmentIds", JsonArray(emptyList()))
            put("clientMessageId", id)
            put("threadId", data.thread)
            put("chatClearedAt", JsonPrimitive(data.cleared))
            if (reply != null) put("replyToMessageId", reply)
            extra()
        }

    fun safeInput(text: String) = !text.contains("nodpair:", true) && api?.pair?.token?.let { !text.contains(it) } == true

    fun send(text: String, reply: String? = null, retryId: String? = null): Boolean {
        if (!data.canSend || text.isBlank() || !safeInput(text)) return false
        val id = retryId ?: UUID.randomUUID().toString()
        val pending = Message(id, "user", text, replyToMessageId = reply)
        data = data.copy(outgoing = (data.outgoing + pending).distinctBy { it.id }, failedSends = data.failedSends - id)
        post(id, "messages", payload(text, id, reply))
        return true
    }

    fun approve(id: String, approved: Boolean) {
        val message = actionable(id) ?: return
        val approval = message.approval?.takeIf { it.state == "pending" && it.allowed } ?: return
        val label = approval.label(approved, message.work?.kind == "task" && data.tasks.any { it.id == message.work.id })
        val body = payload(label, approval.clientId(id, approved), id) {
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
            val body = payload(answer.text, UUID.randomUUID().toString(), id) {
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

    fun stop() = post("stop", "thread/stop", buildJsonObject {})

    private fun post(id: String, path: String, body: JsonObject, label: String? = null) {
        val client = api ?: return
        if (id in data.submitting || body.toString().contains(client.pair.token)) return
        data = data.copy(submitting = data.submitting + id, failures = data.failures - id)
        session.launch {
            try {
                client.getResponse(path, body)
                if (label != null) data = data.copy(answered = data.answered + (id to label), success = data.success + 1)
                refresh()
            } catch (e: Exception) {
                ensureActive()
                data = data.copy(failures = data.failures + (id to e.explanation()),
                    failedSends = if (data.outgoing.any { it.id == id }) data.failedSends + id else data.failedSends)
                if (e is HttpFailure && e.code == 409) {
                    data = data.copy(connection = Connection.Checking)
                    refresh()
                }
                if (e !is HttpFailure || e.code == 401) offline(e)
            }
            data = data.copy(submitting = data.submitting - id)
        }
    }

    private suspend fun NodApi.getResponse(path: String, body: JsonObject) {
        wire.decodeFromString<JsonObject>(request(path, body))
    }
}
