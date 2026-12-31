package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GeminiTranscribeTest {
    @Test fun setupAndCredentialBoundary() {
        val request = liveRequest("test-credential-not-a-key")
        assertNull(request.url.query)
        assertEquals("test-credential-not-a-key", request.header("x-goog-api-key"))
        val setup = Json.parseToJsonElement(liveSetup(TranscribeModel)).jsonObject.getValue("setup").jsonObject
        assertEquals("models/gemini-transcribe-live-1", setup["model"]!!.jsonPrimitive.content)
        assertTrue(setup.containsKey("inputAudioTranscription"))
        assertTrue(runCatching { liveSetup("bad/endpoint") }.isFailure)
    }
    @Test fun onlyInputTranscriptionIsFinal() {
        assertSame(LiveEvent.Ready, liveEvent("""{"setupComplete":{}}"""))
        val interim = liveEvent("""{"serverContent":{"interimInputTranscription":{"text":"par"}}}""") as LiveEvent.Text
        assertFalse(interim.final)
        val result = liveEvent("""{"serverContent":{"inputTranscription":{"text":"partial"}}}""") as LiveEvent.Text
        assertTrue(result.final)
        assertEquals("partial", result.text)
        assertNull(liveEvent("""{"serverContent":{"turnComplete":true}}"""))
        val failure = runCatching { liveEvent("""{"error":{"message":"secret"}}""") }.exceptionOrNull() as LiveFailure
        assertFalse(failure.reason.contains("secret"))
    }
}
