package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.flow.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import okhttp3.*
import okio.ByteString
import java.util.concurrent.TimeUnit

private const val endpoint = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
private val transport by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .pingInterval(15, TimeUnit.SECONDS).build()
}
internal fun liveRequest(key: String): Request = Request.Builder().url(endpoint).header("x-goog-api-key", key).build()

// Do not surface provider close reasons, HTTP bodies, credentials or exceptions.
internal class LiveFailure(val reason: String, val retry: Boolean = false) : Exception()
private val denied get() = LiveFailure("Gemini rejected the call. Check your key, Live model, voice and quota.")
private val lost get() = LiveFailure("Gemini disconnected. Check your network.", true)

/** One main-thread owner across reconnects. Audio capture and socket callbacks never mutate UI directly. */
internal class GeminiLive(
    private val onMic: (Float) -> Unit,
    private val onSpeech: (Float?) -> Unit,
    private val onRetry: () -> Unit,
    private val onTranscript: (String) -> Unit,
    private val save: (List<Pair<String, String>>) -> Unit,
    private val busy: (Boolean) -> Unit,
    private val ask: suspend (String) -> String?,
    private val notice: (String) -> Unit,
) {
    private val turns = LiveTurns()
    private var handle: String? = null
    private var legacy = false
    private var ignoreOutput = false
    private var player: LivePlayback? = null
    private val muted = MutableStateFlow(false)
    private var received = false
    private var ready = false
    fun mute(value: Boolean) { muted.value = value }
    fun interrupt() {
        ignoreOutput = true
        player?.flush()
    }
    fun finish() { save(turns.drain()) }

    suspend fun run(key: String, model: String, voice: String, context: String) {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            ready = false
            received = false
            try {
                connect(liveRequest(key), liveSetup(model, voice, handle, context))
            } catch (e: LiveFailure) {
                currentCoroutineContext().ensureActive()
                when {
                    !ready && handle != null -> handle = null
                    ready && !received && !legacy && !e.retry -> legacy = true
                    !e.retry -> throw e
                }
                if (received) failures = 0
                if (failures >= 3) throw e
                onRetry()
                delay(1000L shl failures++)
            }
        }
    }

    private suspend fun connect(request: Request, setup: String): Unit = coroutineScope {
        val events = Channel<JsonObject>(256)
        val socket = transport.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!webSocket.send(setup)) events.close(lost)
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val event = Json.parseToJsonElement(text).jsonObject
                    if ("error" in event) events.close(denied)
                    else if (events.trySend(event).isFailure) events.close(lost)
                } catch (_: Exception) { events.close(denied) }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                events.close(if (code in listOf(1003, 1007, 1008)) denied else lost)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                events.close(if (response?.code in 400..499) denied else lost)
            }
        })
        val jobs = mutableMapOf<String, Job>()
        try {
            val first = withTimeoutOrNull(12000) { events.receive() } ?: throw lost
            if (first["setupComplete"] !is JsonObject) throw denied
            ready = true
            ignoreOutput = false
            val output = LivePlayback(onSpeech)
            player = output
            launch { output.play() }
            launch {
                muted.collectLatest { silent ->
                    if (silent) socket.send("""{"realtimeInput":{"audioStreamEnd":true}}""")
                    else withContext(Dispatchers.IO) { captureLive(socket, legacy, onMic) }
                }
            }
            while (isActive) {
                val event = events.receive()
                (event["sessionResumptionUpdate"] as? JsonObject)?.let {
                    handle = it.field("newHandle")?.takeIf { _ -> it.field("resumable") == "true" }
                }
                (event["toolCallCancellation"]?.jsonObject?.get("ids") as? JsonArray)?.forEach {
                    val id = it.jsonPrimitive.content
                    turns.cancel(id)
                    jobs.remove(id)?.cancel()
                    busy(jobs.isNotEmpty())
                }
                (event["toolCall"]?.jsonObject?.get("functionCalls") as? JsonArray)?.forEach {
                    val task = turns.task(it.jsonObject) ?: return@forEach
                    busy(true)
                    val work = launch(start = CoroutineStart.LAZY) {
                        val result = try { task.query?.let { query -> ask(query) } }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                        ensureActive()
                        if (result == null) notice("No confirmed Nod result. Check the chat before retrying.")
                        if (!socket.send(task.response(result))) throw lost
                        jobs.remove(task.id)
                        busy(jobs.isNotEmpty())
                    }
                    jobs[task.id] = work
                    work.start()
                }
                (event["serverContent"] as? JsonObject)?.let { content ->
                    received = true
                    val interrupted = content.field("interrupted") == "true"
                    if (interrupted) output.flush()
                    turns.append(content)?.let(onTranscript)
                    if (!interrupted && !ignoreOutput) {
                        (content["modelTurn"]?.jsonObject?.get("parts") as? JsonArray)?.forEach { part ->
                            val blob = part.jsonObject["inlineData"] as? JsonObject ?: return@forEach
                            if (blob.field("mimeType")?.startsWith("audio/pcm") == true) blob.field("data")?.let(output::queue)
                        }
                    }
                    if (interrupted || content.field("turnComplete") == "true") {
                        finish()
                        ignoreOutput = false
                    }
                }
                if ("goAway" in event) throw lost
            }
        } finally {
            coroutineContext.cancelChildren()
            socket.cancel()
            events.cancel()
            player?.release()
            player = null
            if (jobs.isNotEmpty()) notice("Nod may still be working. Check chat for the result.")
            busy(false)
        }
    }
}
