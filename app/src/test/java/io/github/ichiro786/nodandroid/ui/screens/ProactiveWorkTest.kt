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
    private val lostReply = 0
    private val on = """{"proactivePaused":false}"""
    private val off = """{"proactivePaused":true}"""
    private val enable = buildJsonObject { put("proactivePaused", false) }
    private fun repository(vararg responses: Pair<Int, String>) = CompanionRepository(NodApi(pair, Interceptor { chain ->
        val request = chain.request()
        val (code, body) = responses[methods.size]
        methods += request.method
        if (code == lostReply) throw IOException("timeout")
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
        // A real rejection is the host's answer, so it needs no second read.
        assertEquals(listOf("PATCH"), methods)
        assertFalse(state.unconfirmed)
    }

    @Test fun lostPatchReplyShowsTheValueTheHostSaved() = runBlocking {
        for (lost in listOf(lostReply to "", 504 to "{}", 200 to "not json")) {
            methods.clear()
            val state = PhoneSettings(repository(200 to off, lost, 200 to on), WorkAction(this))
            state.reload()
            state.setEnabled(true)
            assertFalse(state.read.value!!.proactivePaused)
            assertFalse(state.unconfirmed)
            assertFalse(state.read.error)
            assertEquals(listOf("GET", "PATCH", "GET"), methods)
        }
    }

    @Test fun lostPatchReplyExplainsWhenTheHostDidNotSave() = runBlocking {
        val state = PhoneSettings(repository(200 to off, lostReply to "", 200 to off), WorkAction(this))
        state.reload()
        val failure = runCatching { state.setEnabled(true) }.exceptionOrNull() as Exception
        assertTrue(state.read.value!!.proactivePaused)
        assertFalse(state.unconfirmed)
        assertTrue(proactiveFailure(failure)!!.contains("connection"))
    }

    @Test fun lostPatchReplyStaysUnconfirmedUntilTheHostReportsTheSwitch() = runBlocking {
        for ((check, failed) in listOf((lostReply to "") to true, (200 to "{}") to false)) {
            methods.clear()
            val state = PhoneSettings(repository(200 to off, lostReply to "", check, 200 to "{}", 200 to on), WorkAction(this))
            state.reload()
            val failure = runCatching { state.setEnabled(true) }.exceptionOrNull() as Exception
            assertTrue(proactiveFailure(failure)!!.contains("didn’t confirm"))
            assertTrue(state.unconfirmed)
            assertEquals(failed, state.read.error)
            assertTrue(proactiveDetail(state.read.value, null, state.unconfirmed).startsWith("Status unconfirmed"))
            assertTrue(notificationSummary(state.read.value!!, state.unconfirmed).endsWith("Proactive work unconfirmed"))
            // A read that leaves the switch out proves nothing.
            state.reload()
            assertTrue(state.unconfirmed)
            state.reload()
            assertFalse(state.unconfirmed)
            assertFalse(state.read.value!!.proactivePaused)
        }
    }

    @Test fun budgetPauseIsShownInsteadOfOn() {
        val running = PhonePreferences(proactivePaused = false)
        val budget = PreparationLimit(monthlyUsd = 5.0, spentUsd = 5.0)
        assertTrue(proactiveDetail(running, budget).startsWith("On · "))
        val spent = proactiveDetail(running, budget.copy(reached = true, exhausted = true))
        assertTrue(spent.startsWith("Paused by budget · "))
        assertTrue(spent.contains("paused until next month"))
        val tight = proactiveDetail(running, budget.copy(reached = true))
        assertTrue(tight.startsWith("On, limited by budget · "))
        assertTrue(tight.contains("doesn’t fit what’s left this month"))
        val ownerPaused = proactiveDetail(PhonePreferences(), budget.copy(exhausted = true))
        assertTrue(ownerPaused.startsWith("Paused · "))
        assertFalse(ownerPaused.contains("next month"))
    }

    @Test fun rowHasNoNextCheckFiller() {
        for (saved in listOf(null, PhonePreferences(), PhonePreferences(proactivePaused = false)))
            assertFalse(proactiveDetail(saved, null).contains("Next check"))
    }
}
