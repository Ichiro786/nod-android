package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.screens.linkFailure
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
        var analytics = true
        val api = NodApi(pair, Interceptor { chain ->
            val request = chain.request()
            calls += request.body?.let { Buffer().also(it::writeTo).readUtf8() } ?: request.url.encodedPath
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"settings":{"usageData":$enabled},"analytics":{"enabled":$analytics}}""".toResponseBody("application/json".toMediaType())).build()
        })
        val origin = pair.linkOrigin("https://example.org/private?secret=anything#user")!!
        assertEquals("https://example.org", origin)
        assertNull(pair.linkOrigin("https://user:secret@example.org/"))
        assertNull(pair.linkOrigin(pair.origin))
        assertTrue(runCatching { api.reportOpenedLink(origin, false, LinkSource.ChatText) }.isFailure)
        assertTrue(calls.isEmpty())
        suspend fun blocked() = runCatching { api.reportOpenedLink(origin, true, LinkSource.ChatText) }.exceptionOrNull() as LinkBlocked
        assertEquals("Account usage data is off.", blocked().message)
        assertEquals(listOf("/api/session"), calls)
        analytics = false
        assertEquals(LinkGates(false, false), blocked().gates)
        assertEquals("Account usage data is off.", blocked().message)
        enabled = true
        assertEquals("Host analytics is off.", blocked().message)
        assertTrue(calls.all { it == "/api/session" })
        analytics = true
        assertNull(api.linkGates().blocker)
        api.reportOpenedLink(origin, true, LinkSource.ChatText)
        assertEquals("""{"source":"text","url":"https://example.org"}""", calls.last())
    }

    @Test fun sharingIsOfferedOnlyWhenThisPhoneCanMakeItWork() {
        assertTrue(LinkGates(true, true).askable)
        assertTrue(LinkGates(false, true).askable)
        assertTrue(LinkGates(false, false).askable)
        for (gates in listOf(LinkGates(true, false), LinkGates(true, null), LinkGates(false, null), LinkGates(null, true), LinkGates(null, null)))
            assertFalse("$gates", gates.askable)
    }

    @Test fun enableDoesNotGrantConsentOrAssumeHostAnalytics() = runBlocking {
        val calls = mutableListOf<String>()
        val api = NodApi(pair, Interceptor { chain ->
            val request = chain.request()
            calls += "${request.method} ${request.url.encodedPath}"
            val body = if (request.method == "PATCH") {
                assertEquals("""{"usageData":true}""", Buffer().also { request.body!!.writeTo(it) }.readUtf8())
                "{}"
            } else """{"settings":{"usageData":true}}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        })
        api.enableLinkUsageData()
        val error = runCatching { api.reportOpenedLink("https://example.org", true, LinkSource.ChatText) }.exceptionOrNull()
        assertEquals(LinkGates(true, null), (error as LinkBlocked).gates)
        assertEquals(listOf("PATCH /api/account", "GET /api/session"), calls)
    }

    @Test fun hostRejectionIncludesReasonAndStep() {
        val failure = httpFailure(403, """{"error":"Blocked by policy"}""")
        assertEquals("Host rejected the request while sharing the site (HTTP 403). Blocked by policy",
            linkFailure(failure, "sharing the site"))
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
