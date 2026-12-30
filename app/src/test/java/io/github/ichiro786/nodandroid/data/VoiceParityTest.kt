package io.github.ichiro786.nodandroid.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class VoiceParityTest {
    @Test fun prepareAndPreviewAreDifferentStrictSchemas() {
        assertEquals("""{"inputOnly":true,"locale":"fr-FR"}""", speechRequest(true, locale = "fr-FR").toString())
        assertEquals(JsonPrimitive(false), speechRequest(false)["inputOnly"])
        assertEquals("""{"voice":null}""", speechRequest(locale = "x".repeat(36)).toString())
        val state = wire.decodeFromString<SpeechSettings>("""{"transcriptionFormat":"wav","localInput":{"state":"downloading","progress":24.5},"local":{"state":"ready"}}""")
        assertEquals("Downloading · 24%", state.localInput?.label())
        assertEquals("Ready", state.local?.label())
    }
    @Test fun recordingIsMonoPcmAndRejectsTruncation() {
        val header = ByteBuffer.wrap(waveHeader(32000)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44, header.capacity())
        assertEquals(32036, header.getInt(4))
        assertEquals(1, header.getShort(22).toInt())
        assertEquals(16000, header.getInt(24))
        assertEquals(16, header.getShort(34).toInt())
        assertEquals(32000, header.getInt(40))
        listOf(0, 3, Int.MAX_VALUE).forEach { assertTrue(runCatching { waveHeader(it) }.isFailure) }
    }
    @Test fun captionAndTranscriptAreDistinctAndRespectDisplayRedaction() {
        val item = wire.decodeFromString<Message>("""{"id":"m","role":"user","text":"hello\n\nworld","audioCaption":"hello"}""")
        assertEquals("world", item.transcript)
        assertEquals("redacted", item.copy(displayText = "redacted").transcript)
        assertNull(item.copy(audioCaption = null).transcript)
        assertEquals("hello\n\nworld", item.copy(audioCaption = "").transcript)
    }
}
