package io.github.ichiro786.nodandroid.ui.screens

import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaPlayer
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

@Composable
internal fun rememberNodAudio(blocked: Boolean = false): NodAudio {
    val scope = rememberCoroutineScope()
    val audio = remember(scope) { NodAudio(scope) }
    SideEffect {
        audio.blocked = blocked
        if (blocked && audio.active != null) audio.stop()
    }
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
    var blocked = false
    private var loading: Job? = null
    private var player: MediaPlayer? = null
    private var display: android.view.SurfaceHolder? = null
    var progress by mutableStateOf<Float?>(null)
        private set
    var aspect by mutableFloatStateOf(16f / 9f)
        private set
    var active by mutableStateOf<String?>(null)
        private set
    var errorFor by mutableStateOf<String?>(null)
        private set

    fun attachVideo(id: String, holder: android.view.SurfaceHolder) {
        if (active == id) {
            display = holder
            player?.setDisplay(holder)
        }
    }

    fun detachVideo(holder: android.view.SurfaceHolder) {
        if (display === holder) stop()
    }

    fun stop() {
        loading?.cancel()
        loading = null
        release()
    }

    private fun release() {
        player?.release()
        player = null
        display = null
        progress = null
        aspect = 16f / 9f
        active = null
    }

    fun toggle(id: String, load: suspend () -> ByteArray) {
        if (blocked) return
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
                display?.let { next.setDisplay(it) }
                next.setOnVideoSizeChangedListener { current, width, height ->
                    if (current === player && height > 0 && width > 0) aspect = width.toFloat() / height
                }
                next.setOnPreparedListener { current ->
                    if (player === current) {
                        current.start()
                        scope.launch {
                            while (player === current) {
                                progress = playbackProgress(current.currentPosition, current.duration)
                                delay(250)
                            }
                        }
                    }
                }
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
