package io.github.ichiro786.nodandroid.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import okhttp3.*
import okio.ByteString
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

internal const val TranscribeModel = "gemini-transcribe-live-1"
private const val endpoint = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
private val transport by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .pingInterval(15, TimeUnit.SECONDS).build()
}
internal fun liveRequest(key: String): Request = Request.Builder().url(endpoint).header("x-goog-api-key", key).build()
internal fun liveSetup(model: String): String {
    require(model.matches(Regex("gemini-transcribe-live-[a-zA-Z0-9.-]+")))
    return """{"setup":{"model":"models/$model","generationConfig":{"responseModalities":["TEXT"]},"inputAudioTranscription":{"languageCodes":[]}}}"""
}

// Never use the server's error body, exception or close reason as display/log text.
internal class LiveFailure(val reason: String, val retry: Boolean = false) : Exception()
internal sealed interface LiveEvent {
    object Ready : LiveEvent
    class Text(val text: String, val final: Boolean) : LiveEvent
}
internal fun liveEvent(raw: String): LiveEvent? {
    val message = Json.parseToJsonElement(raw).jsonObject
    if ("error" in message) throw LiveFailure("Google rejected the request. Check your key, model access and quota.")
    if ("goAway" in message) throw LiveFailure("Google closed the session.", true)
    if (message["setupComplete"] is JsonObject) return LiveEvent.Ready
    val content = message["serverContent"]?.jsonObject ?: return null
    for (name in listOf("inputTranscription", "interimInputTranscription")) {
        val text = content[name]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.trim()
        if (!text.isNullOrEmpty()) return LiveEvent.Text(text, name == "inputTranscription")
    }
    return null
}

/** One socket per spoken turn. No mic until setupComplete, no replay across reconnects. */
internal suspend fun transcribe(key: String, model: String, testOnly: Boolean = false,
    ready: () -> Unit = {}, level: (Float) -> Unit = {}, partial: (String) -> Unit = {}): String = coroutineScope {
    val setup = liveSetup(model)
    val events = Channel<LiveEvent>(32)
    val lost = LiveFailure("Gemini disconnected. Check your network.", true)
    val denied = LiveFailure("Check your AI Studio key, model access and quota, or choose phone speech.")
    val socket = transport.newWebSocket(liveRequest(key), object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(setup) }
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())
        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val event = liveEvent(text) ?: return
                if (events.trySend(event).isFailure) events.close(lost)
            } catch (e: Exception) { events.close(e as? LiveFailure ?: denied) }
        }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            events.close(if (code in listOf(1007, 1008, 1003)) denied else lost)
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            events.close(if (response?.code in 400..499) denied else lost)
        }
    })
    var capture: Job? = null
    try {
        if (withTimeoutOrNull(12000) { events.receive() } !== LiveEvent.Ready) throw lost
        if (testOnly) return@coroutineScope ""
        ready()
        capture = launch(Dispatchers.IO) { capturePcm(socket, level) }
        var result = ""
        while (result.isEmpty()) {
            val event = events.receive() as? LiveEvent.Text ?: continue
            if (event.final) result = event.text else partial(event.text)
        }
        result
    } finally {
        capture?.cancel()
        socket.cancel()
        events.cancel()
    }
}

@SuppressLint("MissingPermission") // Only entered after the explicit Continue permission result.
private suspend fun capturePcm(socket: WebSocket, level: (Float) -> Unit) {
    val format = AudioFormat.ENCODING_PCM_16BIT
    val channel = AudioFormat.CHANNEL_IN_MONO
    val input = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, channel, format,
        maxOf(12800, AudioRecord.getMinBufferSize(16000, channel, format)))
    try {
        input.startRecording()
        check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        val pcm = ByteArray(3200)
        while (currentCoroutineContext().isActive) {
            val n = input.read(pcm, 0, pcm.size)
            currentCoroutineContext().ensureActive()
            check(n > 0 && n % 2 == 0)
            var energy = 0.0
            for (i in 0 until n step 2) {
                val value = ((pcm[i].toInt() and 255) or (pcm[i + 1].toInt() shl 8)).toDouble()
                energy += value * value
            }
            val data = Base64.encodeToString(pcm, 0, n, Base64.NO_WRAP)
            if (socket.queueSize() > 128000 || !socket.send("""{"realtimeInput":{"audio":{"data":"$data","mimeType":"audio/pcm;rate=16000"}}}"""))
                throw LiveFailure("Gemini couldn’t keep up with the microphone.", true)
            withContext(Dispatchers.Main.immediate) { level((sqrt(energy * 2 / n) / 5000).toFloat().coerceIn(0f, 1f)) }
        }
    } finally {
        runCatching { input.stop() }
        input.release()
    }
}
