package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class HostDiagnosticsTest {
    private val pair = Pairing.create("https://nod.example.com", "x".repeat(48))!!
    @Test fun telemetryRequiresTwoExplicitPermissionsAndStripsLocation() = runBlocking {
        val calls = mutableListOf<String>()
        var enabled = false
        val api = NodApi(pair, Interceptor { chain ->
            val request = chain.request()
            calls += request.body?.let { Buffer().also(it::writeTo).readUtf8() } ?: request.url.encodedPath
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"settings":{"usageData":$enabled},"analytics":{"enabled":true}}""".toResponseBody("application/json".toMediaType())).build()
        })
        val origin = pair.linkOrigin("https://example.org/private?secret=anything#user")!!
        assertEquals("https://example.org", origin)
        assertNull(pair.linkOrigin("https://user:secret@example.org/"))
        assertNull(pair.linkOrigin(pair.origin))
        assertTrue(runCatching { api.reportOpenedLink(origin, false) }.isFailure)
        assertTrue(calls.isEmpty())
        assertTrue(runCatching { api.reportOpenedLink(origin, true) }.isFailure)
        assertEquals(listOf("/api/session"), calls)
        enabled = true
        api.reportOpenedLink(origin, true)
        assertEquals("""{"source":"text","url":"https://example.org"}""", calls.last())
    }

    @Test fun noRawTranscriptOrCredentialsAndOnlyScopedDraftLinks() {
        val raw = wire.decodeFromString<JsonObject>("""{"summary":"Bearer abcdefghijk","messages":["sensitive"],"usage":{"costUsd":0.4},"output":"private"}""")
        assertEquals(listOf("summary: Bearer [redacted]", "costUsd: 0.4"), raw.diagnosticLines())
        val id = "00000000-0000-4000-8000-000000000001"
        val card = Message("m", "assistant", presentation = buildJsonObject { put("type", "bug-report"); put("version", 1); put("draftId", id) })
        assertEquals(id, card.bugReportDraft())
        assertNull(card.copy(role = "user").bugReportDraft())
    }
}
