package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class LiveCatalogTest {
    @Test fun credentialsStayOutOfUrls() {
        for (voices in listOf(false, true)) {
            val request = catalogRequest("fake-test-key", voices)
            assertEquals("fake-test-key", request.header("x-goog-api-key"))
            assertEquals(if (voices) "/v1beta/voices" else "/v1beta/models", request.url.encodedPath)
            assertEquals(if (voices) "page_size=1000" else "pageSize=1000", request.url.query)
        }
        assertEquals("a&b", catalogRequest("fake-test-key", true, "a&b").url.queryParameter("page_token"))
    }

    @Test fun rankOnlyBidirectionalNonTranscriptionModels() {
        val models = buildJsonObject {
            putJsonArray("models") {
                for (id in listOf("gemini-3.8-live", "gemini-transcribe-live-1", "gemini-2.5-flash-native-audio-latest",
                    "gemini-3.8-live-extended-thinking", "gemini-live-1",
                    "gemini-3.5-live-translate-preview", "gemini-live-duplex-1", "gemini-3.1-flash-live-preview", "gemini-3.8-live", "bad/path")) addJsonObject {
                    put("name", "models/$id")
                    putJsonArray("supportedGenerationMethods") { add("bidiGenerateContent") }
                }
                addJsonObject { put("name", "models/gemini-5-flash-live") }
                add(JsonNull)
            }
        }
        val ids = parseLiveModels(models)
        assertEquals(listOf("gemini-3.8-live", "gemini-live-1", "gemini-3.1-flash-live-preview",
            "gemini-2.5-flash-native-audio-latest", "gemini-3.8-live-extended-thinking"), ids)
        assertEquals(ids.first(), LiveCatalog(ids).model("gone"))
        assertEquals(ids.last(), LiveCatalog(ids).model(ids.last()))
    }

    @Test fun voicesAndCacheRecoverSafely() {
        val voices = parseVoices(Json.parseToJsonElement("""{"prebuiltVoices":["Kore",{"name":"voices/Kore"}],
            "customVoices":[null,{"voiceName":"Nova","style":"Warm"},{"name":false}]}"""))
        assertEquals(listOf(LiveVoice("Kore", "Firm"), LiveVoice("Nova", "Warm")), voices)
        val catalog = LiveCatalog(listOf("new-live"), voices)
        assertEquals(catalog, LiveCatalog.cached(catalog.encode()))
        assertEquals("Nova", catalog.voice("Nova", "gemini-live-1").name)
        assertEquals("Kore", catalog.voice("Nova", "gemini-3.8-live").name)
        assertEquals("Kore", catalog.voice("unknown", "gemini-live-1").name)
        assertEquals(30, LiveCatalog.cached("malformed").voices.distinctBy { it.name }.size)
        assertTrue(parseVoices(JsonNull).isEmpty())
    }

    @Test fun documentedVoiceShapeUsesIdsOnTheWireAndNamesOnScreen() {
        val voices = parseVoices(Json.parseToJsonElement("""{"voices":[
            {"type":"replicated","id":"voice_abc123","display_name":"My voice"},
            {"type":"prompted","id":"voice_designed","display_name":"Ogre"},
            {"type":"prebuilt","id":"Puck","display_name":"Puck","persona":"Lively"},
            {"type":"prebuilt","id":"Marlow","display_name":"Marlow","gender":"male","accent":"British"}],"next_page_token":"n"}"""))
        assertEquals(listOf("voice_abc123", "Puck", "Marlow"), voices.map { it.name })
        assertEquals("My voice", voices.first().label)
        assertEquals("male · British", voices.last().style)
        val catalog = LiveCatalog(listOf("gemini-3.8-live"), voices)
        assertEquals(builtInVoices, catalog.voicesFor("gemini-3.8-live"))
        assertEquals("voice_abc123", catalog.voicesFor("gemini-live-1").first().name)
        assertEquals(32, catalog.voicesFor("gemini-live-1").size)
        assertEquals(catalog, LiveCatalog.cached(catalog.encode()))
    }

    @Test fun refusedKeysAreNotMistakenForAnOutage() {
        for (code in listOf(400, 401, 403)) assertTrue(describe(code, emptyList(), emptyList(), LiveCatalog()).rejected)
        for (code in listOf(0, 429, 503)) {
            val offline = describe(code, emptyList(), emptyList(), LiveCatalog())
            assertFalse(offline.rejected)
            assertEquals("gemini-3.8-live", offline.catalog.models.first())
        }
        assertTrue(describe(200, listOf("gemini-3.8-live"), builtInVoices, LiveCatalog()).status.contains("1 Live models · 30 voices"))
    }
}
