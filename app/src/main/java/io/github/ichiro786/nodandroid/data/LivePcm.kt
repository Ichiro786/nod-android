package io.github.ichiro786.nodandroid.data

import android.annotation.SuppressLint
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.WebSocket
import kotlin.math.sqrt

private const val pcm = AudioFormat.ENCODING_PCM_16BIT
private fun ByteArray.amplitude(start: Int, size: Int): Float {
    var energy = 0.0
    for (i in start until start + size step 2) {
        val value = ((this[i].toInt() and 255) or (this[i + 1].toInt() shl 8)).toDouble()
        energy += value * value
    }
    return (sqrt(energy * 2 / size) / 5000).toFloat().coerceIn(0f, 1f)
}

@SuppressLint("MissingPermission") // VoiceController checks permission before setup and throughout the call.
internal suspend fun captureLive(socket: WebSocket, legacy: Boolean, level: (Float) -> Unit) {
    val mono = AudioFormat.CHANNEL_IN_MONO
    val input = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, mono, pcm,
        maxOf(6400, AudioRecord.getMinBufferSize(16000, mono, pcm)))
    val echo = runCatching { AcousticEchoCanceler.create(input.audioSessionId) }.getOrNull()
    val noise = runCatching { NoiseSuppressor.create(input.audioSessionId) }.getOrNull()
    try {
        runCatching { echo?.enabled = true }
        runCatching { noise?.enabled = true }
        input.startRecording()
        check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        val bytes = ByteArray(1280)
        while (currentCoroutineContext().isActive) {
            val size = input.read(bytes, 0, bytes.size)
            currentCoroutineContext().ensureActive()
            check(size > 0 && size % 2 == 0)
            val frame = liveAudio(Base64.encodeToString(bytes, 0, size, Base64.NO_WRAP), legacy)
            withContext(Dispatchers.Main.immediate) {
                if (socket.queueSize() > 128000 || !socket.send(frame)) throw LiveFailure("Gemini audio connection stalled.", true)
                level(bytes.amplitude(0, size))
            }
        }
    } finally {
        runCatching { input.stop() }
        echo?.release()
        noise?.release()
        input.release()
    }
}

/** Nonblocking writes keep barge-in independent of the amount of speech queued by the server. */
internal class LivePlayback(usage: Int = AudioAttributes.USAGE_VOICE_COMMUNICATION, private val level: (Float?) -> Unit) {
    // Gemini sends speech much faster than it plays. A bounded queue would end the call on a long answer.
    private val chunks = Channel<ByteArray>(Channel.UNLIMITED)
    var idle = true
        private set
    private val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
        .setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(pcm).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setSampleRate(24000).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(maxOf(4800, AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, pcm))).build()
    private var generation = 0
    fun queue(data: String) {
        val bytes = Base64.decode(data, Base64.DEFAULT)
        if (bytes.isEmpty() || bytes.size % 2 != 0) return
        idle = false
        chunks.trySend(bytes)
    }
    fun flush() {
        generation++
        while (chunks.tryReceive().isSuccess) Unit
        track.pause()
        track.flush()
        track.play()
        idle = true
        level(null)
    }
    suspend fun play() {
        track.play()
        while (currentCoroutineContext().isActive) {
            val bytes = withTimeoutOrNull(130) { chunks.receive() } ?: run {
                idle = true
                level(null)
                chunks.receive()
            }
            val current = generation
            var offset = 0
            while (current == generation && offset < bytes.size) {
                val n = track.write(bytes, offset, minOf(1920, bytes.size - offset), AudioTrack.WRITE_NON_BLOCKING)
                check(n >= 0)
                if (n == 0) delay(10) else {
                    level(bytes.amplitude(offset, n))
                    offset += n
                    yield()
                }
            }
        }
    }
    fun release() {
        chunks.cancel()
        track.release()
    }
}
