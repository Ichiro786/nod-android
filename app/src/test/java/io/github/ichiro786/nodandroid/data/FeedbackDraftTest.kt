package io.github.ichiro786.nodandroid.data

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class FeedbackDraftTest {
    private val testToken = "T".repeat(48)
    private val testPair = requireNotNull(Pairing.create("https://nod.example", testToken))
    private val draftId = "C9E55531-4CCB-423E-A861-E92DBEF388A9"
    private val reportId = "1503A815-E942-4FCD-9502-82D4DAA1447F"

    private data class Captured(val method: String, val path: String, val body: String?)

    private fun fakeApi(
        handler: (Captured) -> Pair<Int, String>,
    ): Pair<FeedbackDraftRepository, MutableList<Captured>> {
        val seen = mutableListOf<Captured>()
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val body = request.body?.let { rb ->
                Buffer().also(rb::writeTo).readUtf8()
            }
            val captured = Captured(request.method, request.url.encodedPath, body)
            seen.add(captured)
            val (code, json) = handler(captured)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Test")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return FeedbackDraftRepository(NodApi(testPair, interceptor)) to seen
    }

    @Test fun draftReadSendStatusAndRetryMatchHostRoutesAndStrictBodies() = runBlocking {
        val (repo, calls) = fakeApi { req ->
            when {
                req.method == "GET" && req.path == "/api/feedback/drafts/${draftId.lowercase()}" ->
                    200 to """{"id":"${draftId.lowercase()}","summary":"Private summary","enabled":true,"receipt":null,"extra":1}"""
                req.method == "POST" && req.path == "/api/feedback/drafts/${draftId.lowercase()}/send" ->
                    200 to """{"submissionId":"${draftId.lowercase()}","status":"partial","issueUrl":"https://issues.example/1","message":"Report omitted","canRetryAttachments":true}"""
                req.method == "POST" && req.path == "/api/feedback/${draftId.lowercase()}/retry" ->
                    200 to """{"submissionId":"${draftId.lowercase()}","status":"submitted","issueUrl":"https://issues.example/1"}"""
                req.method == "GET" && req.path == "/api/feedback/${draftId.lowercase()}" ->
                    200 to """{"submissionId":"${draftId.lowercase()}","status":"unknown","message":"Still confirming"}"""
                req.method == "POST" && req.path == "/api/feedback/report" ->
                    200 to """{"id":"${reportId.lowercase()}","content":"{}","expiresAt":"2099-01-01T00:00:00Z"}"""
                req.method == "GET" && req.path == "/api/privacy" ->
                    200 to """{"content":"Public notice"}"""
                else -> 404 to """{"error":"Unexpected ${req.method} ${req.path}"}"""
            }
        }

        val draft = repo.draft(" $draftId ")
        assertEquals(draftId.lowercase(), draft.id)
        assertTrue(draft.enabled)
        assertNull(draft.receipt)
        assertFalse(draft.toString().contains("Private summary"))

        val report = repo.buildReport()
        assertEquals(reportId.lowercase(), report.id)
        assertFalse(report.isExpired(Instant.parse("2026-12-30T00:00:00Z")))
        assertEquals("""{"errorsAvailable":false}""", calls.last().body)

        val partial = repo.sendDraft(draftId, reportId)
        assertEquals("""{"reportId":"${reportId.lowercase()}"}""", calls.last().body)
        assertEquals("partial", partial.status)
        assertTrue(partial.canRetry)
        assertFalse(partial.isSettled)
        assertFalse(partial.toString().contains("issues.example"))
        assertFalse(partial.toString().contains("Report omitted"))

        val nullSend = repo.sendDraft(draftId, null)
        assertEquals("""{"reportId":null}""", calls.last().body)
        assertEquals("partial", nullSend.status)

        val retried = repo.retry(draftId)
        assertEquals("{}", calls.last().body)
        assertTrue(retried.isSettled)

        val status = repo.status(draftId)
        assertTrue(status.needsCheck)
        assertEquals("Still confirming", status.message)

        assertEquals("Public notice", repo.privacy().content)
    }

    @Test fun invalidIdsAndCredentialsAreBlockedBeforeNetwork() = runBlocking {
        val (repo, calls) = fakeApi { 200 to "{}" }
        val badIds = listOf("", "not-a-uuid", "../vault", "$draftId?next=/vault", "$draftId/retry")
        for (bad in badIds) {
            assertNull(bad, normalizeFeedbackId(bad))
            assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.draft(bad) } }
            assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.sendDraft(bad, null) } }
            assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.retry(bad) } }
            assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.status(bad) } }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.sendDraft(draftId, "../bad") }
        }
        val secretFeedback = buildJsonObject {
            put("submissionId", draftId.lowercase())
            put("category", "bug")
            put("feedback", "Token is $testToken")
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.sendFeedback(secretFeedback) }
        }
        assertTrue(calls.isEmpty())
    }

    @Test fun serverErrorsKeepReasonAndScrubPairingToken() = runBlocking {
        val (repo, _) = fakeApi {
            410 to """{"error":"Refresh the diagnostic report before sending. $testToken"}"""
        }
        val error = try {
            repo.sendDraft(draftId, reportId)
            fail("Expected HttpFailure")
            return@runBlocking
        } catch (e: HttpFailure) {
            e
        }
        val shown = feedbackErrorMessage(error, "Fallback")
        assertTrue(shown.contains("Refresh the diagnostic report before sending."))
        assertFalse(shown.contains(testToken))
        assertTrue(isFeedbackRejection(error))
    }

    @Test fun rejectionClassificationMatchesHostContract() {
        listOf(400, 404, 410, 413, 422, 429, 503).forEach { code ->
            assertTrue("HTTP $code should be rejected", isFeedbackRejection(HttpFailure(code)))
        }
        listOf(408, 409, 500, 502, 504).forEach { code ->
            assertFalse("HTTP $code should be unknown", isFeedbackRejection(HttpFailure(code)))
        }
        assertFalse(isFeedbackRejection(IOException("Connection lost")))
        assertFalse(feedbackErrorMessage(HttpFailure(429), "Failed").contains("billing", ignoreCase = true))
        assertTrue(feedbackErrorMessage(HttpFailure(429), "Failed").contains("429"))
    }

    @Test fun draftIdExtractionAndIssueUrlsEnforceSafety() {
        val valid = wire.parseToJsonElement(
            """{"version":1,"type":"bug-report","title":"Bug","draftId":"$draftId","summary":"Broken"}""",
        )
        assertEquals(draftId.lowercase(), bugReportDraftId(valid))
        listOf(
            """{"version":2,"type":"bug-report","draftId":"$draftId"}""",
            """{"version":1,"type":"draft","draftId":"$draftId"}""",
            """{"version":1,"type":"bug-report","draftId":"not-a-uuid"}""",
        ).forEach { raw ->
            assertNull(raw, bugReportDraftId(wire.parseToJsonElement(raw)))
        }

        assertEquals("https://issues.example/123", safeFeedbackIssueUrl("https://issues.example/123", testPair))
        listOf(
            null,
            "",
            "http://issues.example/123",
            "javascript:alert(1)",
            "https://user:pass@issues.example/123",
            "https://issues.example/?t=$testToken",
            "https://issues.example/?link=nodpair://v1",
        ).forEach { bad ->
            assertNull(bad, safeFeedbackIssueUrl(bad, testPair))
        }
    }

    @Test fun reportExpiryFailsClosedOnBadTimestampAndPassesWithoutExpiresAt() {
        val now = Instant.parse("2026-12-30T12:00:00Z")
        assertFalse(FeedbackReportSnapshot(reportId, "{}", null).isExpired(now))
        assertFalse(FeedbackReportSnapshot(reportId, "{}", "2026-12-30T12:00:01Z").isExpired(now))
        assertTrue(FeedbackReportSnapshot(reportId, "{}", "2026-12-30T12:00:00Z").isExpired(now))
        assertTrue(FeedbackReportSnapshot(reportId, "{}", "2026-12-30T11:59:59Z").isExpired(now))
        assertTrue(FeedbackReportSnapshot(reportId, "{}", "not-a-date").isExpired(now))
    }

    @Test fun diagnosticReportEnforcesRedactionInvariantAndMergesToolLogs() {
        val reportJson = """{
          "format":"nod-feedback-report-v3",
          "generatedAt":"2026-12-30T12:00:00Z",
          "environment":{"appVersion":"0.11.4","platform":"darwin-arm64","source":"desktop","development":false},
          "runtime":{"provider":"openai","model":"gpt-5","modelFamily":"gpt","trustModel":"selected"},
          "coverage":{
            "hours":24,"contentIncluded":true,"redaction":"best-effort","truncated":true,
            "logs":{"hours":24,"dropped":0,"truncated":false,"unavailable":false},
            "sections":{
              "messages":{"status":"collected","scope":"recent","rows":1,"truncated":false},
              "logs":{"status":"unavailable","scope":"recent","rows":0,"truncated":true}
            }
          },
          "messages":[{"role":"user","text":"Hello [redacted]","ageMs":65000,"characters":16,"attachmentCount":0,"hasReply":false}],
          "turns":[{"source":"user","status":"failed","error":"Timed out","ageMs":120000,"durationMs":1500}],
          "logs":[
            {"event":"tool_start","turnId":"t1","callId":"c1","ageMs":10000,"data":{"tool":"web","prompt":"search"}},
            {"event":"tool_end","turnId":"t1","callId":"c1","ageMs":9000,"data":{"output":"ok","status":"succeeded"}}
          ],
          "connections":[{"app":"gmail","status":"connected"}],
          "directConnections":[{"reconnectRequired":true,"replaced":false}],
          "modelConnections":[{"provider":"openai","status":"connected"}],
          "appActivity":{"entries":[{"event":"request_failed","ageMs":3000,"properties":{"area":"chat","status":503}}]}
        }"""
        val parsed = requireNotNull(parseDiagnosticReport(reportJson))
        assertTrue(parsed.coverage.hasUnavailable)
        assertTrue(parsed.coverage.truncated)
        assertFalse(parsed.coverage.redactionUnavailable)
        assertEquals("You", parsed.messages.single().roleLabel)
        assertEquals("1m ago", parsed.messages.single().age)
        assertEquals("Timed out", parsed.turns.single().description)
        assertTrue(parsed.turns.single().details.any { it.label == "Duration" && it.value == "1.5 seconds" })
        assertEquals(1, parsed.logs.size)
        assertEquals("succeeded", parsed.logs.single().status)
        assertTrue(parsed.logs.single().details.any { it.label == "Request" && it.value == "search" })
        assertTrue(parsed.logs.single().details.any { it.label == "Result" && it.value == "ok" })
        assertEquals(3, parsed.connections.size)
        assertEquals("reconnect", parsed.connections[1].status)
        assertEquals("Chat request failed", parsed.activity.single().title)

        val omitted = parseDiagnosticReport(
            """{"format":"nod-feedback-report-v3","coverage":{"contentIncluded":false,"redaction":"unavailable"}}""",
        )
        assertNotNull(omitted)
        assertTrue(omitted!!.coverage.redactionUnavailable)

        listOf(
            "{}",
            "not json",
            """{"format":"nod-feedback-report-v2","coverage":{"contentIncluded":true,"redaction":"best-effort"}}""",
            """{"format":"nod-feedback-report-v3","coverage":{"contentIncluded":true,"redaction":"unavailable"}}""",
            """{"format":"nod-feedback-report-v3","coverage":{"contentIncluded":false,"redaction":"best-effort"}}""",
            """{"format":"nod-feedback-report-v3","coverage":{"contentIncluded":true,"redaction":"none"}}""",
        ).forEach { bad ->
            assertNull(bad, parseDiagnosticReport(bad))
        }
    }

    @Test fun draftSendPayloadIsStrictAndReceiptMessagesRespectServerText() {
        val body = draftSendPayload(reportId)
        assertEquals(setOf("reportId"), body.keys)
        assertEquals(JsonPrimitive(reportId.lowercase()), body["reportId"])
        assertEquals(JsonNull, draftSendPayload(null)["reportId"])

        val receipt = FeedbackDeliveryReceipt(
            submissionId = draftId.lowercase(),
            status = "rejected",
            reason = "rate_limited",
        )
        assertEquals("Couldn’t send this report", feedbackReceiptTitle(receipt, hasDraftReport = true))
        assertTrue(feedbackReceiptDetail(receipt).contains("Too many reports"))
        assertEquals("Server note", feedbackReceiptDetail(receipt.copy(message = "Server note")))
    }
}
