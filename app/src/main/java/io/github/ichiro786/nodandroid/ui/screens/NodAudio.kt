package io.github.ichiro786.nodandroid.ui.screens

import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaPlayer
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

@Composable
internal fun rememberNodAudio(): NodAudio {
    val scope = rememberCoroutineScope()
    val audio = remember(scope) { NodAudio(scope) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(audio, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) audio.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            audio.stop()
        }
    }
    return audio
}

internal class NodAudio(private val scope: CoroutineScope) {
    private var loading: Job? = null
    private var player: MediaPlayer? = null
    var active by mutableStateOf<String?>(null)
        private set
    var errorFor by mutableStateOf<String?>(null)
        private set

    fun stop() {
        loading?.cancel()
        loading = null
        release()
    }

    private fun release() {
        player?.release()
        player = null
        active = null
    }

    fun toggle(id: String, load: suspend () -> ByteArray) {
        val wasActive = active == id
        stop()
        errorFor = null
        if (wasActive) return
        active = id
        loading = scope.launch {
            try {
                val bytes = load()
                ensureActive()
                val next = MediaPlayer()
                player = next
                next.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                next.setDataSource(object : MediaDataSource() {
                    override fun getSize() = bytes.size.toLong()
                    override fun close() = Unit
                    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                        if (size == 0) return 0
                        if (position < 0 || position >= bytes.size) return -1
                        val start = position.toInt()
                        val count = minOf(size, bytes.size - start)
                        bytes.copyInto(buffer, offset, start, start + count)
                        return count
                    }
                })
                next.setOnPreparedListener { if (player === it) it.start() }
                next.setOnCompletionListener { if (player === it) release() }
                next.setOnErrorListener { current, _, _ ->
                    if (player === current) {
                        release()
                        errorFor = id
                    }
                    true
                }
                next.prepareAsync()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                release()
                errorFor = id
            }
        }
    }
}
