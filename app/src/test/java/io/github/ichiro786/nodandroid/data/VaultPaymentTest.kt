package io.github.ichiro786.nodandroid.data

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class VaultPaymentTest {
    private val token = "t".repeat(48)
    private val pair = Pairing.create("https://nod.example", token)!!
    private val paymentId = "11111111-1111-4111-8111-111111111111"
    private val turnId = "22222222-2222-4222-8222-222222222222"
    private val otherTurnId = "33333333-3333-4333-8333-333333333333"
    private val itemId = "44444444-4444-4444-8444-444444444444"
    private val cursorId = "55555555-5555-4555-8555-555555555555"

    private val defaultDetails = PaymentDetails(
        origin = "https://shop.example",
        amount = "$42.00",
        card = "Visa ••4242",
        destinations = listOf("https://pay.example"),
    )
    private val defaultVerification = Verification(turnId = turnId, botId = null, id = paymentId, kind = "payment")
    private val defaultSnapshot = PaymentSnapshot.from(defaultVerification, defaultDetails)!!

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("Status $code")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    private fun stateBody(verificationJson: String) =
        """{"threadId":"th1","messages":[],"turns":[],"verificationRequests":[$verificationJson]}"""

    private fun defaultVerificationJson(turn: String = turnId) =
        """{"id":"$paymentId","turnId":"$turn","kind":"payment"}"""

    private fun defaultDetailsJson(
        origin: String = "https://shop.example",
        amount: String = "$42.00",
        card: String = "Visa ••4242",
        destinations: String = """["https://pay.example"]""",
    ) = """{"origin":"$origin","amount":"$amount","card":"$card","destinations":$destinations}"""

    @Test fun authenticatorKeyValidationMatchesHostRules() {
        assertTrue(isValidAuthenticatorKey("JBSWY3DPEHPK3PXP"))
        assertTrue(isValidAuthenticatorKey("jbsw-y3dp ehpk 3pxp==="))
        assertTrue(isValidAuthenticatorKey("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&algorithm=SHA512&digits=8&period=60"))
        assertFalse(isValidAuthenticatorKey(""))
        assertFalse(isValidAuthenticatorKey("SHORT"))
        assertFalse(isValidAuthenticatorKey("JBSWY3DPEHPK3PX1"))
        assertFalse(isValidAuthenticatorKey("otpauth://hotp/Test?secret=JBSWY3DPEHPK3PXP"))
        assertFalse(isValidAuthenticatorKey("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&algorithm=MD5"))
        assertFalse(isValidAuthenticatorKey("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&digits=5"))
        assertFalse(isValidAuthenticatorKey("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP&period=301"))
    }

    @Test fun securityCodeAndPaymentOriginsAreStrict() {
        assertTrue(isValidSecurityCode("123"))
        assertTrue(isValidSecurityCode("1234"))
        listOf("", "12", "12345", "12a", " 123", "123 ").forEach { assertFalse(it, isValidSecurityCode(it)) }
        assertNull(paymentCodePayload(VaultSecret("12")))
        assertEquals("1234", paymentCodePayload(VaultSecret("1234"))!!.text("code"))
        assertTrue(defaultDetails.isSafeForApproval())
        assertFalse(defaultDetails.copy(origin = "http://shop.example").isSafeForApproval())
        assertFalse(defaultDetails.copy(origin = "https://shop.example/checkout").isSafeForApproval())
        assertFalse(defaultDetails.copy(origin = "https://user@shop.example").isSafeForApproval())
        assertFalse(defaultDetails.copy(destinations = listOf("http://pay.example")).isSafeForApproval())
        assertFalse(defaultSnapshot.toString().contains("4242"))
    }

    @Test fun verifyAndSubmitChecksLiveStateStatusAndDetailsBeforeOnePost() = runBlocking {
        val calls = mutableListOf<String>()
        var postBody: String? = null
        var authHeader: String? = null
        var originHeader: String? = "unexpected"
        val client = PaymentClient(pair, Interceptor { chain ->
            val req = chain.request()
            calls += "${req.method} ${req.url.encodedPath}"
            when {
                req.url.encodedPath == "/api/state" -> jsonResponse(req, 200, stateBody(defaultVerificationJson()))
                req.url.encodedPath == "/api/payment-requests/$paymentId/status" -> jsonResponse(req, 200, """{"status":"pending"}""")
                req.url.encodedPath == "/api/payment-requests/$paymentId" && req.method == "GET" -> jsonResponse(req, 200, defaultDetailsJson())
                req.url.encodedPath == "/api/payment-requests/$paymentId" && req.method == "POST" -> {
                    authHeader = req.header("Authorization")
                    originHeader = req.header("Origin")
                    val buffer = okio.Buffer()
                    req.body!!.writeTo(buffer)
                    postBody = buffer.readUtf8()
                    jsonResponse(req, 200, """{"ok":true}""")
                }
                else -> error("Unexpected request ${req.method} ${req.url}")
            }
        })
        val result = client.verifyAndSubmit(defaultSnapshot, VaultSecret("789"))
        assertEquals(PaymentSubmitResult.Submitted, result)
        assertEquals(
            listOf(
                "GET /api/state",
                "GET /api/payment-requests/$paymentId/status",
                "GET /api/payment-requests/$paymentId",
                "POST /api/payment-requests/$paymentId",
            ),
            calls,
        )
        assertEquals("Bearer $token", authHeader)
        assertNull(originHeader)
        val parsed = wire.decodeFromString<JsonObject>(postBody!!)
        assertEquals(setOf("code"), parsed.keys)
        assertEquals("789", parsed["code"]!!.jsonPrimitive.content)
    }

    @Test fun verifyAndSubmitAbortsWithoutPostWhenRequestOrDetailsChanged() = runBlocking {
        val scenarios = listOf(
            Triple(stateBody(defaultVerificationJson(otherTurnId)), """{"status":"pending"}""", defaultDetailsJson()),
            Triple(stateBody(""), """{"status":"pending"}""", defaultDetailsJson()),
            Triple(stateBody(defaultVerificationJson()), """{"status":"expired"}""", defaultDetailsJson()),
            Triple(stateBody(defaultVerificationJson()), """{"status":"pending","notEntered":true}""", defaultDetailsJson()),
            Triple(stateBody(defaultVerificationJson()), """{"status":"pending"}""", defaultDetailsJson(amount = "$99.00")),
            Triple(stateBody(defaultVerificationJson()), """{"status":"pending"}""", defaultDetailsJson(origin = "https://other.example")),
            Triple(stateBody(defaultVerificationJson()), """{"status":"pending"}""", defaultDetailsJson(card = "Mastercard ••9999")),
            Triple(stateBody(defaultVerificationJson()), """{"status":"pending"}""", defaultDetailsJson(destinations = """["https://evil.example"]""")),
        )
        for ((state, status, details) in scenarios) {
            var posts = 0
            val client = PaymentClient(pair, Interceptor { chain ->
                val req = chain.request()
                if (req.method == "POST") posts++
                when (req.url.encodedPath) {
                    "/api/state" -> jsonResponse(req, 200, state)
                    "/api/payment-requests/$paymentId/status" -> jsonResponse(req, 200, status)
                    else -> jsonResponse(req, 200, details)
                }
            })
            val result = client.verifyAndSubmit(defaultSnapshot, VaultSecret("789"))
            assertTrue("Expected Changed for $result", result is PaymentSubmitResult.Changed)
            assertEquals("Must not POST on mismatch", 0, posts)
        }
    }

    @Test fun verifyAndSubmitNeverRetriesAndScrubsCodeAndToken() = runBlocking {
        var posts = 0
        val rejecting = PaymentClient(pair, Interceptor { chain ->
            val req = chain.request()
            when {
                req.method == "POST" -> {
                    posts++
                    jsonResponse(req, 409, """{"error":"Bad code 789 with token $token"}""")
                }
                req.url.encodedPath == "/api/state" -> jsonResponse(req, 200, stateBody(defaultVerificationJson()))
                req.url.encodedPath.endsWith("/status") -> jsonResponse(req, 200, """{"status":"pending"}""")
                else -> jsonResponse(req, 200, defaultDetailsJson())
            }
        })
        val rejected = rejecting.verifyAndSubmit(defaultSnapshot, VaultSecret("789")) as PaymentSubmitResult.Rejected
        assertEquals(1, posts)
        assertFalse(rejected.message.contains("789"))
        assertFalse(rejected.message.contains(token))

        posts = 0
        val notEnteredClient = PaymentClient(pair, Interceptor { chain ->
            val req = chain.request()
            when {
                req.method == "POST" -> {
                    posts++
                    jsonResponse(req, 409, """{"error":"This private step was stopped before entry. No values were entered in this step."}""")
                }
                req.url.encodedPath == "/api/state" -> jsonResponse(req, 200, stateBody(defaultVerificationJson()))
                req.url.encodedPath.endsWith("/status") -> jsonResponse(req, 200, """{"status":"pending"}""")
                else -> jsonResponse(req, 200, defaultDetailsJson())
            }
        })
        assertTrue(notEnteredClient.verifyAndSubmit(defaultSnapshot, VaultSecret("789")) is PaymentSubmitResult.NotEntered)
        assertEquals(1, posts)

        posts = 0
        val uncertainClient = PaymentClient(pair, Interceptor { chain ->
            val req = chain.request()
            when {
                req.method == "POST" -> {
                    posts++
                    throw IOException("Connection reset")
                }
                req.url.encodedPath == "/api/state" -> jsonResponse(req, 200, stateBody(defaultVerificationJson()))
                req.url.encodedPath.endsWith("/status") -> jsonResponse(req, 200, """{"status":"pending"}""")
                else -> jsonResponse(req, 200, defaultDetailsJson())
            }
        })
        assertTrue(uncertainClient.verifyAndSubmit(defaultSnapshot, VaultSecret("789")) is PaymentSubmitResult.Uncertain)
        assertEquals(1, posts)
    }

    @Test fun vaultActivityDecodesPagesAndMatchesExactItemId() {
        val page = wire.decodeFromString<VaultActivityPage>(
            """{
              "week":{"signIns":3,"payments":1,"held":2},
              "entries":[
                {"id":"e1","at":"2026-12-29T10:00:00Z","action":"card","origin":"https://shop.example","itemId":"$itemId","itemKind":"card","amount":{"minor":4200,"currency":"USD"},"task":"Buy book","reason":"code_typed"},
                {"id":"e2","at":"2026-12-28T10:00:00Z","action":"asked","origin":"https://site.example","task":"Check","reason":"check_failed"}
              ],
              "next":{"at":"2026-12-28T10:00:00Z","id":"$cursorId"}
            }""",
        )
        assertEquals(3, page.week.signIns)
        assertEquals(1, page.week.payments)
        assertEquals(2, page.week.held)
        assertEquals("Security code entered", page.entries[0].reasonText())
        assertEquals("The check failed", page.entries[1].reasonText())
        val cardA = VaultStatus("card", itemId, "Card A", brand = "Visa")
        val cardB = VaultStatus("card", cursorId, "Card B", brand = "Visa")
        assertTrue(page.entries[0].matchesEntry(cardA))
        assertFalse(page.entries[0].matchesEntry(cardB))

        val path = vaultActivityPath(page.next, "https://shop.example", itemId)
        assertTrue(path.startsWith("vault/activity?"))
        assertTrue(path.contains("id=$cursorId"))
        assertTrue(path.contains("item=$itemId"))
        assertTrue(path.contains("origin=https%3A%2F%2Fshop.example"))

        val pager = VaultActivityPager.from(page)
        val stuck = pager.append(page, page.next)
        assertEquals(2, stuck.entries.size)
        assertNull("identical cursor must stop paging", stuck.next)
    }

    @Test fun vaultIconAcceptsSafeRasterAndRejectsSvgRedirectOversizeAndBadUuid() = runBlocking {
        val png = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        fun clientReturning(code: Int, mime: String, bytes: ByteArray) = vaultIconClient(pair, Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Status $code")
                .body(bytes.toResponseBody(mime.toMediaType()))
                .build()
        })
        assertArrayEquals(png, fetchVaultIconBytes(clientReturning(200, "image/png", png), pair, itemId))
        assertNull(fetchVaultIconBytes(clientReturning(200, "image/svg+xml", "<svg/>".toByteArray()), pair, itemId))
        assertNull(fetchVaultIconBytes(clientReturning(302, "image/png", png), pair, itemId))
        assertNull(fetchVaultIconBytes(clientReturning(404, "application/json", "{}".toByteArray()), pair, itemId))
        assertNull(fetchVaultIconBytes(clientReturning(200, "image/png", ByteArray(MaxVaultIconBytes.toInt() + 1)), pair, itemId))
        assertNull(fetchVaultIconBytes(clientReturning(200, "image/png", png), pair, "not-a-uuid"))
    }
}
