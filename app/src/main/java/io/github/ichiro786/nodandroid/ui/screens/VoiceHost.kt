package io.github.ichiro786.nodandroid.ui.screens

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.SystemClock.elapsedRealtime
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.LocalVoicePose
import io.github.ichiro786.nodandroid.ui.components.VoicePose
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.UUID

internal val LocalVoice = staticCompositionLocalOf<VoiceController> { error("Missing VoiceHost") }

@Composable
internal fun VoiceHost(repository: NodRepository, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val pose = LocalVoicePose.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val controller = remember(repository, lifecycle) { VoiceController(context, repository, scope, pose) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.permissionResult()
    }
    SideEffect { controller.request = { permissions.launch(it) } }
    DisposableEffect(controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) controller.background()
            if (event == Lifecycle.Event.ON_START) controller.foreground = true
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); controller.end() }
    }
    CompositionLocalProvider(LocalVoice provides controller) {
        content()
        CallSetup()
        if (controller.configure) VoiceSettingsDialog(controller.preferences) { controller.configured() }
    }
}

@Stable
internal class VoiceController(private val app: Context, private val repository: NodRepository,
    private val scope: CoroutineScope, private val pose: VoicePose) {
    val preferences = VoiceSettings(app)
    val locale: Locale = Locale.getDefault()
    // A provider may fall back to network recognition for an unsupported locale.
    val onDevice = false
    var model by mutableStateOf(preferences.model)
    var locked by mutableStateOf(false)
    var showSetup by mutableStateOf(false)
    var configure by mutableStateOf(false)
    var prompting by mutableStateOf(false)
    var permissionError by mutableStateOf(false)
    var request: (Array<String>) -> Unit = {}
    var foreground = true
    var error by mutableStateOf<String?>(null)
    var phase by mutableStateOf(CallPhase.Idle)
    var muted by mutableStateOf(false)
    var speaker by mutableStateOf(false)
    var connected by mutableStateOf(false)
    var seconds by mutableIntStateOf(0)
    var level by mutableFloatStateOf(0f)
    var transcript by mutableStateOf("")
    val history = mutableStateListOf<String>()
    val ended get() = phase == CallPhase.Ended || phase == CallPhase.Failed
    val active get() = phase != CallPhase.Idle && !ended
    val canStart get() = !active && !pose.mediaBusy && !pose.speaking
    private val home get() = repository.home.value
    private var audio: CallAudio? = null
    private var live: GeminiLive? = null
    private var session = CallModel()
    private var input: Job? = null
    private var watcher: Job? = null
    private var clock: Job? = null
    private var since = 0L
    private var idle = 0L
    private var focused = true
    private var prepared = false
    private var turn: String? = null
    private var spoken = ""
    private var review = false
    private var target: VoiceTarget? = null

    fun setBackground(enabled: Boolean) { locked = enabled }
    fun settings() { showSetup = false; configure = true }
    fun configured() { configure = false; model = preferences.model; setup() }
    fun setup() {
        if (!canStart) return
        model = preferences.model
        dismissEnded()
        error = null
        showSetup = true
    }
    fun dismissSetup() { showSetup = false; prompting = false }
    fun dismissEnded() { if (ended) phase = CallPhase.Idle }
    private fun granted(name: String) = app.checkSelfPermission(name) == PERMISSION_GRANTED
    fun start() {
        setup()
        if (preferences.consent && granted(RECORD_AUDIO) && !locked) proceed()
    }
    fun proceed() {
        if (!showSetup || prompting || !canStart) return
        val permissions = buildList {
            if (!granted(RECORD_AUDIO)) add(RECORD_AUDIO)
            if (locked && Build.VERSION.SDK_INT >= 33 && !granted(POST_NOTIFICATIONS)) add(POST_NOTIFICATIONS)
        }
        if (permissions.isEmpty()) permissionResult() else {
            prompting = true
            request(permissions.toTypedArray())
        }
    }
    fun permissionResult() {
        prompting = false
        if (!showSetup || !canStart || !foreground) return
        permissionError = !granted(RECORD_AUDIO)
        if (permissionError) { error = "Allow microphone access to start a call."; return }
        if (!home.online || home.verification.isNotEmpty()) { error = "Connect to Nod and finish verification first."; return }
        if (locked && Build.VERSION.SDK_INT >= 33 && !granted(POST_NOTIFICATIONS)) {
            locked = false
            error = "Notifications are off. Continue with a foreground call instead."
            return
        }
        begin()
    }

    private fun begin() {
        dismissSetup()
        error = null
        phase = CallPhase.Connecting
        val owner = CallModel()
        session = owner
        history.clear()
        transcript = ""
        connected = false
        prepared = false
        seconds = 0
        muted = false
        focused = true
        review = false
        turn = null
        idle = elapsedRealtime()
        val start = VoiceTarget(home)
        target = start
        val engine = CallAudio(app, locale.toLanguageTag(),
            onReady = { signal(owner, owner.token, true, true) }, onLevel = { if (session === owner) level = it },
            onPartial = { partial(owner, owner.token, it) }, onFinal = { finishTurn(owner, owner.token, it) },
            onSilence = { listen(350) }, onError = { fail(it) },
            onFocus = { focus(it) }, onEnd = ::end, onMute = ::toggleMute,
            onBackgroundUnavailable = {
                locked = false
                repository.keepCallLink(false)
                error = "Background audio unavailable. Keep Nod open."
                if (!foreground) end()
            }, onSpoken = {
                if (review) end() else { phase = CallPhase.Thinking; reply(home) }
            }, onPrepared = { prepared = true; if (home.pendingReview) review() else model?.let { direct(owner, start, it) } ?: listen() }, onRoute = { speaker = it })
        audio = engine
        repository.keepCallLink(locked)
        engine.start(locked, direct = model != null)
        if (!active) return
        watcher = scope.launch {
            repository.home.collect { current ->
                if (session !== owner || !active) return@collect
                when {
                    !start.matches(current) -> end()
                    !current.awake && live == null -> fail("Nod disconnected. Reconnect before trying again.")
                    current.verification.isNotEmpty() -> fail("Finish payment verification on screen.")
                    current.pendingReview -> review()
                    turn != null -> reply(current)
                }
            }
        }
        clock = scope.launch {
            while (active && session === owner) {
                delay(1000)
                if (!granted(RECORD_AUDIO)) { fail("Microphone permission was removed."); break }
                val now = elapsedRealtime()
                if (connected) seconds = ((now - since) / 1000).toInt()
                if (home.holdsCall(phase, turn) || live != null && phase == CallPhase.Thinking) idle = now
                prompting = now - idle >= 60000
                if (now - idle >= 90000) fail(if (turn == null) "Ended after silence." else "Check chat for Nod’s reply.")
            }
        }
    }

    private fun signal(owner: CallModel, id: Long, ready: Boolean, frame: Boolean) {
        if (session !== owner || !owner.signal(id, ready, frame)) return
        if (!connected) {
            connected = true
            preferences.consent = true
            since = elapsedRealtime()
            idle = since
        }
        phase = CallPhase.Listening
    }
    private fun partial(owner: CallModel, id: Long, text: String) {
        if (owner === session && owner.accepts(id) && phase == CallPhase.Listening) {
            transcript = text
            idle = elapsedRealtime()
        }
    }
    private fun listen(wait: Long = 0) {
        if (!active || muted || !prepared || turn != null || review) return
        val owner = session
        val id = owner.listen()
        input = scope.launch {
            delay(wait)
            if (owner.accepts(id)) audio?.listen()
        }
    }

    private fun direct(owner: CallModel, start: VoiceTarget, google: String) {
        var busy = false
        var playing = false
        fun current() = active && session === owner && start.matches(home) && home.verification.isEmpty()
        fun pose() {
            phase = when {
                busy -> CallPhase.Thinking
                playing -> CallPhase.Speaking
                else -> CallPhase.Listening
            }
        }
        val call = GeminiLive(
            onMic = { amplitude ->
                if (current() && !muted) {
                    if (!connected) signal(owner, owner.token, true, true)
                    if (!playing) level = amplitude
                    pose()
                }
            },
            onSpeech = { amplitude ->
                if (current()) {
                    playing = amplitude != null
                    level = amplitude ?: 0f
                    pose()
                }
            },
            onTranscript = { if (current()) { transcript = it; idle = elapsedRealtime() } },
            save = { rows ->
                if (start.matches(home) && session === owner && home.verification.isEmpty()) {
                    val safe = rows.filter { repository.safeInput(it.second) }
                    for ((role, text) in safe) history.add(if (role == "user") "You: $text" else "Nod: $text")
                    repository.mirrorLive(safe)
                }
            },
            ask = { query -> if (current() && focused && !muted) hostAnswer(start, query) else null },
            busy = { if (current()) { busy = it; pose() } },
            notice = { if (current()) error = it },
            onRetry = {
                busy = false
                playing = false
                phase = CallPhase.Reconnecting
                level = 0f
            })
        live = call
        val context = "Caller locale: ${locale.toLanguageTag()}. " +
            if (home.botId == null) "Main Nod chat." else "A dedicated agent chat is selected."
        input = scope.launch {
            try {
                call.run(preferences.read(), google, preferences.voice, context)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (session === owner && active) fail((e as? LiveFailure)?.reason ?: "Check audio access and your Gemini Live settings.")
            }
        }
    }

    private suspend fun hostAnswer(start: VoiceTarget, query: String): String? {
        val id = UUID.randomUUID().toString()
        if (!home.canSend || home.pendingReview || !repository.send(query, retryId = id)) return null
        return withTimeoutOrNull(60000) {
            val result = repository.home.first { state ->
                !start.matches(state) || !state.online || state.pendingReview || state.verification.isNotEmpty() ||
                    id in state.failedSends || state.stopped || state.spokenReply(id)?.complete == true ||
                    state.messages.any { it.id == id && it.turnId != null && it.turnId == state.failedTurn?.id }
            }
            if (start.matches(result) && result.online && !result.pendingReview && result.verification.isEmpty())
                result.spokenReply(id)?.takeIf { it.complete }?.text?.takeIf(repository::safeInput) else null
        }
    }
    private fun finishTurn(owner: CallModel, id: Long, value: String) {
        if (owner !== session || review) return
        val text = owner.final(id, value) ?: return
        val messageId = UUID.randomUUID().toString()
        if (target?.matches(home) != true || !home.online || home.verification.isNotEmpty() || home.pendingReview ||
            !repository.send(text, retryId = messageId)) return fail("Not sent. Review the message in chat instead.")
        transcript = text
        error = null
        history.add("You: $text")
        level = 0f
        turn = messageId
        spoken = ""
        phase = CallPhase.Thinking
        idle = elapsedRealtime()
    }
    private fun review() {
        if (review || !prepared) return
        if (live != null) return fail("Review the pending request in chat. Voice cannot approve it.")
        if (!connected) return fail("Review the pending request in chat before calling.")
        review = true
        session.listen() // Invalidate queued microphone events before announcing review.
        input?.cancel()
        audio?.interrupt()
        transcript = "This needs your review on screen."
        phase = CallPhase.Speaking
        audio?.speak(transcript)
    }
    private fun reply(current: Home) {
        val id = turn ?: return
        if (review || phase == CallPhase.Speaking || !focused || target?.matches(current) != true) return
        if (id in current.failedSends || current.stopped || current.failedTurn?.id != null &&
            current.messages.any { it.id == id && it.turnId == current.failedTurn.id }) return fail("Check chat to retry this turn.")
        val response = current.spokenReply(id) ?: return
        val text = response.text
        if (!repository.safeInput(text) || !text.startsWith(spoken)) return fail("Read the updated reply in chat.")
        val end = speechEnd(text, spoken.length, response.complete, 280)
        if (end > spoken.length) {
            val sentence = text.substring(spoken.length, end).trim()
            spoken = text.take(end)
            if (sentence.isEmpty() && end < text.length) { scope.launch { yield(); if (turn == id) reply(home) }; return }
            if (sentence.isNotEmpty()) {
                transcript = sentence
                phase = CallPhase.Speaking
                audio?.speak(sentence)
                return
            }
        }
        if (response.complete && spoken.length == text.length) {
            history.add("Nod: $text")
            turn = null
            idle = elapsedRealtime()
            listen(220)
        }
    }
    fun interrupt() {
        if (phase != CallPhase.Speaking) return
        if (review) return end()
        live?.let { it.interrupt(); return }
        audio?.interrupt()
        turn = null
        listen()
    }
    private fun focus(gained: Boolean) {
        focused = gained
        if (!gained) {
            if (live != null) return fail("Call ended because audio focus changed.")
            audio?.interrupt()
            if (review) return end()
            if (phase == CallPhase.Speaking) phase = CallPhase.Thinking
            error = "Audio interrupted. Unmute to resume."
            if (!muted) toggleMute()
        }
    }
    fun toggleMute() {
        if (!active || review || muted && !focused) return
        muted = !muted
        session.mute(muted)
        audio?.setMuted(muted)
        live?.let {
            it.mute(muted)
            level = 0f
            idle = elapsedRealtime()
            return
        }
        if (muted) {
            input?.cancel()
            audio?.stopListening()
            level = 0f
        } else {
            error = null
            idle = elapsedRealtime()
            if (turn == null) listen() else reply(home)
        }
    }
    fun toggleSpeaker() { audio?.toggleSpeaker() }
    fun background() {
        foreground = false
        if (active && !locked) fail("Ended when Nod left the foreground.")
    }
    private fun fail(reason: String) { error = reason; end() }
    fun end() {
        if (!active || !session.end()) return
        phase = if (connected) CallPhase.Ended else CallPhase.Failed
        if (connected) seconds = ((elapsedRealtime() - since) / 1000).toInt()
        input?.cancel()
        live?.finish()
        live = null
        watcher?.cancel()
        clock?.cancel()
        try { audio?.close() } finally {
            repository.keepCallLink(false)
            audio = null
            prompting = false
            level = 0f
            target = null
            muted = false
            locked = false
        }
    }
}
