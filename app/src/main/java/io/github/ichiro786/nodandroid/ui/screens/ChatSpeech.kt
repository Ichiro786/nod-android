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
import kotlinx.coroutines.launch

/** Only use an installed offline voice. Never send arbitrary chat text to a preview endpoint. */
@Composable
internal fun ChatSpeech(text: String, stop: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var status by remember(text) { mutableStateOf<Int?>(null) }
    var engine by remember(text) { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(text, lifecycle) {
        val tts = TextToSpeech(context.applicationContext) { status = it }
        engine = tts
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); tts.stop(); tts.shutdown() }
    }
    fun failed() {
        Toast.makeText(context, "Couldn’t read aloud. Check your offline voice settings.", Toast.LENGTH_LONG).show()
        stop()
    }
    LaunchedEffect(status) {
        val state = status ?: return@LaunchedEffect
        val tts = engine ?: return@LaunchedEffect
        if (state != TextToSpeech.SUCCESS || tts.voice?.isNetworkConnectionRequired != false) {
            failed()
            return@LaunchedEffect
        }
        val chunks = text.chunked(TextToSpeech.getMaxSpeechInputLength())
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { if (id == chunks.lastIndex.toString()) scope.launch { stop() } }
            override fun onError(id: String?) { scope.launch { failed() } }
        })
        for ((index, part) in chunks.withIndex()) {
            if (tts.speak(part, TextToSpeech.QUEUE_ADD, null, index.toString()) == TextToSpeech.ERROR) {
                failed()
                break
            }
        }
    }
    TextButton(stop) { Text("Stop reading") }
}
