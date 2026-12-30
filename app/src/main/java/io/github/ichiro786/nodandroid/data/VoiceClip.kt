package io.github.ichiro786.nodandroid.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.abs

private const val Rate = 16000
private const val Limit = 24 * 1024 * 1024

// Local transcription and audio-capable models require WAV. The hosted providers accept it too.
internal fun waveHeader(bytes: Int): ByteArray {
    require(bytes in 2..Limit && bytes % 2 == 0)
    return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(bytes + 36); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(Rate); putInt(Rate * 2); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(bytes)
    }.array()
}

/** Owns a single microphone until stop, cancel, or lifecycle disposal. No audio kept after upload. */
@SuppressLint("MissingPermission") // Created only from the granted branch of the composer permission check.
internal class VoiceClip(private val file: File, private val failure: (String) -> Unit) {
    private val peak = AtomicInteger()
    fun drainPeak(): Int = peak.getAndSet(0)
    private val input = AudioRecord(MediaRecorder.AudioSource.MIC, Rate, AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT, maxOf(8192, AudioRecord.getMinBufferSize(Rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
    @Volatile private var capturing = false
    @Volatile private var finished = false
    private var worker: Thread? = null

    fun start() {
        input.startRecording()
        check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        capturing = true
        worker = thread(name = "Nod voice") {
            var tooLong = false
            try {
                RandomAccessFile(file, "rw").use { out ->
                    out.seek(44)
                    val samples = ShortArray(640)
                    val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                    val started = System.nanoTime()
                    var size = 0
                    while (capturing) {
                        val count = input.read(samples, 0, samples.size)
                        if (!capturing) break
                        check(count > 0)
                        size += count * 2
                        tooLong = size > Limit
                        check(!tooLong)
                        buffer.clear()
                        var high = 0
                        for (index in 0 until count) {
                            buffer.putShort(samples[index])
                            high = maxOf(high, abs(samples[index].toInt()))
                        }
                        // Retry if the UI drained the peak between the read and publication.
                        var previous = peak.get()
                        while (high > previous && !peak.compareAndSet(previous, high)) previous = peak.get()
                        out.write(buffer.array(), 0, count * 2)
                        // A buffered or virtual microphone can return data faster than real time.
                        // Bound read-ahead to one block without delaying a normally clocked device.
                        val ahead = size * 500_000_000L / Rate - (System.nanoTime() - started)
                        if (ahead > 40_000_000L) Thread.sleep((ahead / 1_000_000L - 40).coerceAtMost(40))
                    }
                    out.seek(0)
                    out.write(waveHeader(size))
                }
                finished = true
            } catch (_: Exception) {
                Handler(Looper.getMainLooper()).post {
                    if (capturing) failure(if (tooLong) "Recording too long. Try a shorter voice message."
                        else "Recording stopped. Check microphone access and available storage.")
                }
            }
        }
    }

    fun stop() {
        capturing = false
        input.stop()
        worker?.join(400)
        check(finished)
    }

    fun release() {
        capturing = false
        runCatching { if (input.recordingState == AudioRecord.RECORDSTATE_RECORDING) input.stop() }
        input.release()
    }
}
