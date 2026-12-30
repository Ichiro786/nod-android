package io.github.ichiro786.nodandroid.ui.screens

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One explicitly selected reply. Never send chat text to a preview endpoint. */
@Composable
internal fun ChatSpeech(text: String?, complete: Boolean, stop: () -> Unit) {
    val pose = io.github.ichiro786.nodandroid.ui.components.LocalVoicePose.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var status by remember(lifecycle) { mutableStateOf<Int?>(null) }
    var engine by remember(lifecycle) { mutableStateOf<TextToSpeech?>(null) }
    val latest by rememberUpdatedState(text)
    val saved by rememberUpdatedState(complete)
    DisposableEffect(lifecycle) {
        val tts = TextToSpeech(context.applicationContext) { status = it }
        engine = tts
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                tts.stop()
                stop()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { pose.speaking = false; lifecycle.removeObserver(observer); tts.stop(); tts.shutdown() }
    }
    // A delta marked done can retire the stream before the saved reply reaches the phone.
    LaunchedEffect(text == null) {
        if (text == null) { delay(5000); stop() }
    }
    fun failed() {
        Toast.makeText(context, "Couldn’t read aloud. Check your offline voice settings.", Toast.LENGTH_LONG).show()
        stop()
    }
    LaunchedEffect(status, engine) {
        val state = status ?: return@LaunchedEffect
        val tts = engine ?: return@LaunchedEffect
        if (state != TextToSpeech.SUCCESS || tts.voice?.isNetworkConnectionRequired != false) {
            failed()
            return@LaunchedEffect
        }
        var completed by mutableIntStateOf(0)
        var pending = 0
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { scope.launch { pose.speaking = true } }
            override fun onDone(id: String?) { scope.launch { pose.speaking = false; completed = id?.toIntOrNull() ?: return@launch } }
            override fun onError(id: String?) { scope.launch { failed() } }
        })
        var previous = ""
        var offset = 0
        val limit = minOf(280, TextToSpeech.getMaxSpeechInputLength())
        snapshotFlow { if (completed < pending) null else latest?.let { Triple(it, saved, completed) } }.collect { input ->
            val (value, final) = input ?: return@collect
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                !value.regionMatches(0, previous, 0, offset)) {
                stop()
                return@collect
            }
            previous = value
            while (offset < value.length) {
                val end = speechEnd(value, offset, final, limit)
                if (end == offset) return@collect
                val part = value.substring(offset, end).trim()
                offset = end
                if (part.isEmpty()) continue
                pending = end
                if (tts.speak(part, TextToSpeech.QUEUE_ADD, null, end.toString()) == TextToSpeech.ERROR) failed()
                return@collect
            }
            if (final) stop()
        }
    }
    TextButton(stop) { Text("Stop reading") }
}
