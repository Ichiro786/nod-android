package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ProactiveWorkTest {
    private val pair = Pairing.create("https://nod.example", "x".repeat(48))!!
    private val methods = mutableListOf<String>()
    private val enable = buildJsonObject { put("proactivePaused", false) }
    private fun repository(vararg responses: Pair<Int, String>) = CompanionRepository(NodApi(pair, Interceptor { chain ->
        val request = chain.request()
        val (code, body) = responses[methods.size]
        methods += request.method
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Response")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }))

    @Test fun disabledReasonsAndReconnect() {
        assertTrue(proactiveBlocker(false, false, true, false)!!.contains("reconnect"))
        assertTrue(proactiveBlocker(true, true, false, false)!!.contains("Loading"))
        assertTrue(proactiveBlocker(true, false, true, false)!!.contains("load"))
        assertTrue(proactiveBlocker(true, false, false, true)!!.contains("Saving"))
        assertNull(proactiveBlocker(true, false, false, false))
    }

    @Test fun acknowledgementsVerifyAndMissingOrFailedVerificationKeepsAcceptedValue() = runBlocking {
        for (ack in listOf(204 to "", 200 to "{}", 200 to "")) {
            for (verification in listOf(200 to "{}", 400 to "{}")) {
                methods.clear()
                val repo = repository(ack, verification)
                assertFalse(repo.updatePreferences(enable).proactivePaused)
                assertEquals(listOf("PATCH", "GET"), methods)
            }
        }
    }

    @Test fun explicitHostStateWinsAndPartialWritesPreserveQuietHours() = runBlocking {
        val repo = repository(200 to """{"quietStart":"23:00"}""", 200 to enable.toString(),
            200 to "{}", 200 to """{"proactivePaused":true}""")
        val state = PhoneSettings(repo, WorkAction(this))
        state.read.value = repo.preferences()
        state.setEnabled(true)
        assertTrue(notificationSummary(state.read.value!!).contains("Proactive work on"))
        assertTrue(quietSummary(state.read.value!!).startsWith("23:00"))
        assertEquals(listOf("GET", "PATCH"), methods)
        assertTrue(repo.updatePreferences(enable).proactivePaused)
    }

    @Test fun rejectedWriteRollsBackAndExplainsWhy() = runBlocking {
        val repo = repository(400 to """{"error":"Proactive work disabled by administrator"}""")
        val state = PhoneSettings(repo, WorkAction(this))
        state.read.value = PhonePreferences()
        val failure = runCatching { state.setEnabled(true) }.exceptionOrNull() as HttpFailure
        assertTrue(state.read.value!!.proactivePaused)
        assertTrue(proactiveFailure(failure)!!.contains("disabled by administrator"))
        assertTrue(proactiveFailure(HttpFailure(409))!!.contains("changed"))
        assertTrue(proactiveFailure(HttpFailure(413))!!.contains("too large"))
        assertTrue(proactiveFailure(IOException())!!.contains("connection"))
    }
}
