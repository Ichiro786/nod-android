package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Main-thread, one instance per call. The controller owns turn boundaries and mute policy.
 * SpeechRecognizer doesn't expose its audio session for echo cancellation: use tap-to-interrupt.
 * Gemini uses only the route and service lease, never Android recognition or TTS. */
internal class CallAudio(
    context: Context,
    private val language: String,
    private val onReady: () -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onSilence: () -> Unit,
    private val onError: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onEnd: () -> Unit,
    onMute: () -> Unit,
    onBackgroundUnavailable: () -> Unit,
    private val onSpoken: () -> Unit,
    private val onPrepared: () -> Unit,
    onRoute: (Boolean) -> Unit,
) : AutoCloseable {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val route = CallRoute(app, main, onFocus, onEnd, onRoute)
    private val lease = CallService.Lease(onMute, onEnd, onBackgroundUnavailable)
    private var closed = false
    private var engine: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var preferLocal = true
    private var sequence = 0L
    private val pending = mutableSetOf<String>()
    private val resetLevel = Runnable { if (!closed) onLevel(0f) }
    private val initTimeout = Runnable { fail("Speech output did not start. Check Android text-to-speech settings.") }
    private val listenTimeout = Runnable { fail("Speech recognition stopped responding. Try again.") }

    fun start(background: Boolean, direct: Boolean = false) {
        if (closed || engine != null) return
        if (!runCatching { route.acquire() }.getOrDefault(false)) {
            return fail("Audio is in use. Finish your other call and try again.")
        }
        if (background) lease.start(app)
        if (closed) return
        if (direct) return onPrepared()
        main.postDelayed(initTimeout, 12_000)
        try {
            engine = TextToSpeech(app) { status -> main.post { prepared(status) } }
        } catch (_: RuntimeException) {
            fail("Install or enable an Android text-to-speech engine.")
        }
    }

    private fun prepared(status: Int) {
        if (closed) return
        main.removeCallbacks(initTimeout)
        val tts = engine
        if (status != TextToSpeech.SUCCESS || tts == null) return fail("Check Android text-to-speech settings.")
        val ready = runCatching {
            tts.setLanguage(Locale.forLanguageTag(language)) >= TextToSpeech.LANG_AVAILABLE &&
                tts.setAudioAttributes(route.attributes) == TextToSpeech.SUCCESS &&
                tts.setOnUtteranceProgressListener(progress) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (ready) onPrepared() else fail("Install a text-to-speech voice for this language in Android settings.")
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            main.post {
                if (utteranceId !in pending) return@post
                main.removeCallbacks(resetLevel)
                onLevel((.25f + (end - start) * .06f).coerceIn(.25f, .9f))
                main.postDelayed(resetLevel, 140)
            }
        }
        override fun onDone(utteranceId: String?) {
            main.post {
                if (utteranceId == null || !pending.remove(utteranceId)) return@post
                if (pending.isEmpty()) clearPulse()
                onSpoken()
            }
        }
        @Deprecated("Android compatibility callback")
        override fun onError(utteranceId: String?) = outputFailed(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = outputFailed(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = outputFailed(utteranceId)
        private fun outputFailed(id: String?) {
            main.post { if (id in pending) fail("Couldn't play speech. Check Android voice settings.") }
        }
    }

    fun speak(text: String) {
        if (closed) return
        stopListening()
        val id = (++sequence).toString()
        pending.add(id)
        val result = runCatching { engine?.speak(text, TextToSpeech.QUEUE_ADD, null, id) }.getOrNull()
        if (result != TextToSpeech.SUCCESS) fail("Couldn't queue speech. Check Android voice settings.")
    }

    private fun clearPulse() {
        main.removeCallbacks(resetLevel)
        if (!closed) onLevel(0f)
    }

    fun interrupt() {
        pending.clear()
        runCatching { engine?.stop() }
        clearPulse()
    }

    fun listen() {
        if (closed || recognizer != null) return
        if (pending.isNotEmpty()) interrupt()
        val local = preferLocal && Build.VERSION.SDK_INT >= 31 &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
        try {
            if (!local && !SpeechRecognizer.isRecognitionAvailable(app)) {
                return fail("Install or enable a speech recognition service in Android settings.")
            }
            val input = if (local && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
                else SpeechRecognizer.createSpeechRecognizer(app)
            recognizer = input
            input.setRecognitionListener(Turn(input, local))
            main.postDelayed(listenTimeout, 15_000)
            input.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
        } catch (_: SecurityException) {
            fail("Allow microphone access in Android settings.")
        } catch (_: RuntimeException) {
            stopListening()
            if (local) fallback() else fail("Couldn't start speech recognition. Try again.")
        }
    }

    private fun fallback() {
        preferLocal = false
        listen()
    }

    private inner class Turn(val input: SpeechRecognizer, val local: Boolean) : RecognitionListener {
        private var started = false
        private val current get() = !closed && recognizer === input
        private fun frame() {
            if (!current || started) return
            started = true
            main.removeCallbacks(listenTimeout)
            main.postDelayed(listenTimeout, 90_000)
            onReady()
        }
        private fun best(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        override fun onReadyForSpeech(params: Bundle?) = Unit // service readiness alone isn't a mic frame
        override fun onBeginningOfSpeech() = frame()
        override fun onBufferReceived(buffer: ByteArray?) { if (buffer != null && buffer.isNotEmpty()) frame() }
        override fun onRmsChanged(rmsdB: Float) {
            frame()
            if (current && rmsdB.isFinite()) onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val text = best(partialResults)
            if (text.isEmpty()) return
            frame()
            if (current) onPartial(text)
        }
        override fun onEndOfSpeech() {
            if (!current) return
            main.removeCallbacks(listenTimeout)
            main.postDelayed(listenTimeout, 15_000)
            onLevel(0f)
        }
        override fun onResults(results: Bundle?) {
            val text = best(results)
            if (text.isNotEmpty()) frame()
            if (!current) return
            stopListening()
            if (text.isEmpty()) onSilence() else onFinal(text)
        }
        override fun onError(error: Int) {
            if (!current) return
            stopListening()
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onSilence()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Allow microphone access in Android settings.")
                SpeechRecognizer.ERROR_AUDIO -> fail("Microphone unavailable. Check microphone access and try again.")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> fail("Speech recognition is busy. Try again.")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> fail("Speech service offline. Check your connection.")
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    if (local) fallback() else fail("Install speech recognition for this language or choose another.")
                else -> if (local && !started) fallback() else fail("Speech recognition failed. Try again.")
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun stopListening() {
        val input = recognizer ?: return
        recognizer = null
        main.removeCallbacks(listenTimeout)
        runCatching { input.cancel() }
        runCatching { input.destroy() }
        if (!closed) onLevel(0f)
    }

    fun setMuted(muted: Boolean) = lease.update(muted)
    fun toggleSpeaker() = route.toggleSpeaker()

    private fun fail(reason: String) {
        if (closed) return
        close()
        onError(reason)
    }

    override fun close() {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        stopListening()
        interrupt()
        runCatching { engine?.shutdown() }
        engine = null
        route.release()
        runCatching { lease.stop(app) }
    }
}
