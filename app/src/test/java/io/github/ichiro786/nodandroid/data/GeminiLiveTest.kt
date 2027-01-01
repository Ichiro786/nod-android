package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GeminiLiveTest {
    private fun obj(raw: String) = Json.parseToJsonElement(raw).jsonObject
    @Test fun audioOnlyWithVoiceResumptionAndNoKeyInUrl() {
        val request = liveRequest("test-credential-not-a-key")
        assertNull(request.url.query)
        assertEquals("test-credential-not-a-key", request.header("x-goog-api-key"))
        val setup = obj(liveSetup("gemini-3.8-live", "Leda", "resume"))["setup"]!!.jsonObject
        assertEquals("models/gemini-3.8-live", setup.field("model"))
        val config = setup["generationConfig"]!!.jsonObject
        assertEquals("[\"AUDIO\"]", config["responseModalities"].toString())
        assertTrue(config.toString().contains("Leda"))
        assertEquals("resume", setup["sessionResumption"]!!.jsonObject.field("handle"))
        assertTrue(setup.keys.containsAll(listOf("inputAudioTranscription", "outputAudioTranscription", "tools", "systemInstruction")))
        for (bad in listOf("bad/endpoint", "gemini-transcribe-live-1")) assertTrue(runCatching { liveSetup(bad) }.isFailure)
        assertTrue("audio" in obj(liveAudio("xxx", false))["realtimeInput"]!!.jsonObject)
        assertTrue("mediaChunks" in obj(liveAudio("xxx", true))["realtimeInput"]!!.jsonObject)
    }
    @Test fun setupMatchesTheDocumentedVoiceLanguageAndSessionFields() {
        fun setup(model: String, voice: String, language: String? = null, tools: Boolean = true) =
            obj(liveSetup(model, voice, language = language, tools = tools))["setup"]!!.jsonObject
        fun speech(setup: JsonObject) = setup["generationConfig"]!!.jsonObject["speechConfig"]!!.jsonObject
        val custom = speech(setup("gemini-live-1", "voice_abc", "en-IN"))
        assertEquals("""{"voice":"voice_abc"}""", custom["voiceConfig"].toString())
        assertEquals("en-IN", custom.field("languageCode"))
        assertEquals("""{"prebuiltVoiceConfig":{"voiceName":"Kore"}}""", speech(setup("gemini-3.8-live", "Kore"))["voiceConfig"].toString())
        assertNull(speech(setup("gemini-3.8-live", "Kore", "xx-YY")).field("languageCode"))
        assertNull(speech(setup("gemini-3.1-flash-live-preview", "Kore", "en-IN")).field("languageCode"))
        assertTrue("slidingWindow" in setup("gemini-3.8-live", "Kore")["contextWindowCompression"]!!.jsonObject)
        assertFalse("tools" in setup("gemini-3.8-live", "Kore", tools = false))
        assertEquals("say \"hi\"", obj(liveText("say \"hi\""))["realtimeInput"]!!.jsonObject.field("text"))
        assertTrue(waitsForTools("gemini-3.1-flash-live-preview"))
        assertFalse(waitsForTools("gemini-3.8-live"))
    }
    @Test fun bothCaptionsSurviveOneFrameAndDrainOnce() {
        val turns = LiveTurns()
        turns.append(obj("""{"inputTranscription":{"text":"Good "}}"""))
        turns.append(obj("""{"inputTranscription":{"text":"morning"},"outputTranscription":{"text":"Hi!"}}"""))
        assertEquals(listOf("user" to "Good morning", "assistant" to "Hi!"), turns.drain())
        assertTrue(turns.drain().isEmpty())
    }
    @Test fun toolsAreScopedAndNeverReplayed() {
        val turns = LiveTurns()
        fun call(id: String, name: String = "ask_nod", query: String = "check mail") =
            turns.task(obj("""{"id":"$id","name":"$name","args":{"query":"$query"}}"""))
        val task = requireNotNull(call("1"))
        assertEquals("check mail", task.query)
        assertTrue(task.response(null).contains("error"))
        assertTrue(task.response("hi").contains("\"id\":\"1\""))
        assertNull(call("1"))
        turns.cancel("2")
        assertNull(call("2"))
        assertNull(call("3", "approve")?.query)
        assertNull(call("4", query = "/clear")?.query)
    }
    @Test fun localRowsFollowTheirThreadAndNeverPolluteHostLedger() {
        val chat = Home(thread = "a", botId = "b")
        val lines = chat.withLiveLines(listOf("user" to "hey", "assistant" to "hello"))
        val restored = chat.copy(liveLines = wire.decodeFromString<List<LiveLine>>(wire.encodeToString(lines)))
        assertEquals(listOf("hey", "hello"), restored.displayMessages().map { it.text })
        assertTrue(restored.messages.isEmpty())
        assertTrue(restored.copy(thread = "other").displayMessages().isEmpty())
        assertTrue(restored.copy(botId = null).displayMessages().isEmpty())
        assertTrue(restored.copy(cleared = "later").displayMessages().isEmpty())
    }
}
