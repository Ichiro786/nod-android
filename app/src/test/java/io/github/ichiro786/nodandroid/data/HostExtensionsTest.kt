package io.github.ichiro786.nodandroid.data

import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class HostExtensionsTest {
    private val thread = "00000000-0000-4000-8000-000000000001"
    private val id = "00000000-0000-4000-8000-000000000002"
    private val turn = "00000000-0000-4000-8000-000000000003"
    private val pair = Pairing.create("https://nod.example", "x".repeat(48))!!
    private val posted = Message(id, "user", "Original", revision = 4)
    private val reply = Message(turn, "assistant", "Reply", turnId = turn, revision = 5)
    private var home = Home(Connection.Connected, origin = pair.origin, thread = thread, messages = listOf(posted, reply), bots = listOf(Bot(id)))
    private val offered = buildJsonObject { putJsonArray("androidCapabilities") { Extension.entries.forEach { add(it.key) } } }
    private val calls = mutableListOf<Pair<String, String>>()
    private var response = """{"ok":true}"""
    private val api = NodApi(pair, Interceptor { chain ->
        val request = chain.request()
        assertEquals("Bearer ${pair.token}", request.header("Authorization"))
        calls += "${request.method} ${request.url.encodedPath}" to request.body?.let { Buffer().also(it::writeTo).readUtf8() }.orEmpty()
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(response.toResponseBody("application/json".toMediaType())).build()
    })
    private val client = HostExtensions(api) { home }
    private fun enable() { home = home.copy(context = ConversationInfo(configuration = offered)) }

    @Test fun ownerLoginNeverProbesOrConfusesGoogleAppsWithNodLogin() {
        fun withCapability(key: String) = home.copy(context = ConversationInfo(configuration = buildJsonObject {
            putJsonArray("androidCapabilities") { add(key) }
        }))
        assertEquals(GoogleOwnerAccess.NotOffered, home.googleOwnerAccess())
        assertEquals(GoogleOwnerAccess.NotOffered, withCapability("gmail").googleOwnerAccess())
        val future = withCapability("owner-google-oauth-v1")
        assertEquals(GoogleOwnerAccess.RequiresClientUpdate, future.googleOwnerAccess())
        assertEquals(GoogleOwnerAccess.Offline, future.copy(connection = Connection.Offline).googleOwnerAccess())
        assertTrue(calls.isEmpty())
    }

    @Test fun absentMalformedAndWithdrawnCapabilitiesNeverProbe() = runBlocking {
        for (config in listOf(JsonObject(emptyMap()), buildJsonObject { put("androidCapabilities", true) })) {
            home = home.copy(context = ConversationInfo(configuration = config))
            assertTrue(Extension.entries.none(home::offers))
            assertTrue(runCatching { client.revise(posted, RevisionAction.Delete) }.isFailure)
            assertTrue(runCatching { client.grants(id) }.isFailure)
            assertTrue(runCatching { client.notes() }.isFailure)
            assertTrue(runCatching { client.exclude(Extension.Files, "/home/Private") }.isFailure)
            assertTrue(runCatching { client.issues() }.isFailure)
            assertTrue(runCatching { client.bind(id, "abc") }.isFailure)
        }
        enable()
        home = home.copy(thread = turn)
        assertTrue(runCatching { client.notes() }.isFailure)
        assertTrue(calls.isEmpty())
    }

    @Test fun revisionsAndMutationsNeedExactTargetsAndAcknowledgements() = runBlocking {
        enable()
        client.revise(posted, RevisionAction.Edit, "Corrected")
        client.revise(posted, RevisionAction.Delete)
        client.revise(reply, RevisionAction.Regenerate)
        assertEquals(listOf("PATCH /api/messages/$id", "DELETE /api/messages/$id", "POST /api/turns/$turn/regenerate"), calls.map { it.first })
        assertEquals("""{"expectedRevision":4,"text":"Corrected"}""", calls.first().second)
        assertFalse(home.canRevise(posted.copy(revision = 2), RevisionAction.Edit))
        assertFalse(home.canRevise(reply, RevisionAction.Delete))
        response = "{}"
        assertTrue(runCatching { client.revise(posted, RevisionAction.Delete) }.isFailure)
    }

    @Test fun scopeIsolationAndGrantsCannotBeInvented() = runBlocking {
        enable()
        response = """{"scope":"thread","threadId":"$id","revision":1,"notes":[]}"""
        assertTrue(runCatching { client.notes() }.isFailure)
        response = response.replace(id, thread)
        val notes = client.notes()
        response = """{"botId":"$id","services":[],"available":["calendar"],"revision":2}"""
        val grants = client.grants(id)
        assertTrue(runCatching { client.saveGrants(grants, setOf("invented")) }.isFailure)
        response = """{"ok":true}"""
        client.saveNotes(notes, listOf("Private"))
        assertTrue(calls.last().second.contains(thread))
        client.saveGrants(grants, setOf("calendar"))
        assertEquals("PUT /api/bots/$id/grants", calls.last().first)
    }

    @Test fun exclusionsIssuesAndPushUseDedicatedRoutes() = runBlocking {
        enable()
        client.exclude(Extension.Files, "/Users/me/Private")
        client.exclude(Extension.Apps, "org.example.private")
        assertTrue(runCatching { client.exclude(Extension.Files, "/Users/../") }.isFailure)
        response = """{"issues":[{"id":"$id","title":"Due","actions":["snooze"]}]}"""
        val issue = client.issues().single()
        assertTrue(runCatching { client.feedback(issue, "dismiss") }.isFailure)
        response = """{"ok":true}"""
        client.feedback(issue, "snooze", Instant.now().plusSeconds(300))
        assertTrue(calls.last().second.contains("snooze"))
        client.bind(id, "example-token")
        client.bind(id, null)
        assertEquals("DELETE /api/devices/$id", calls.last().first)
        val wake = mapOf("deviceId" to id, "wake" to "refresh")
        assertTrue(wakeAllowed(id, wake))
        assertFalse(wakeAllowed(turn, wake))
        assertFalse(wakeAllowed(id, wake + ("action" to "approve")))
    }

    @Test fun feedbackRequiresCurrentCapabilityAndExactAdvertisedAction() = runBlocking {
        val issue = ProactiveIssue(id, "Review", listOf("dismiss", "snooze", "useful", "not_useful", "unknown"))
        val later = Instant.now().plusSeconds(14400)
        assertTrue(runCatching { client.feedback(issue, "dismiss") }.isFailure)
        enable()
        assertTrue(runCatching { client.feedback(issue.copy(id = "bad"), "dismiss") }.isFailure)
        assertTrue(runCatching { client.feedback(issue, "unknown") }.isFailure)
        assertTrue(runCatching { client.feedback(issue, "dismiss", later) }.isFailure)
        assertTrue(runCatching { client.feedback(issue, "snooze", Instant.EPOCH) }.isFailure)
        assertTrue(runCatching { client.feedback(issue, "snooze") }.isFailure)
        assertTrue(calls.isEmpty())
        for (name in listOf("useful", "not_useful", "dismiss")) {
            client.feedback(issue, name)
            assertEquals("POST /api/prepared/$id/feedback" to """{"action":"$name"}""", calls.last())
        }
        client.feedback(issue, "snooze", later)
        assertEquals("""{"action":"snooze","until":"$later"}""", calls.last().second)
    }

    @Test fun preparedHistoryScansMainAndBotsWithoutCrossChatJumps() = runBlocking {
        response = """[
            {"id":"m1","role":"assistant","text":"/prepared/$id"},
            {"id":"m2","role":"assistant","text":"/prepared/$id"},
            {"id":"m3","role":"assistant","botId":"$id","text":"/prepared/$turn"},
            {"id":"m4","role":"assistant","botId":"$turn","text":"/prepared/$thread"},
            {"id":"hidden","role":"assistant","text":"/prepared/$thread"},
            {"id":"private","role":"assistant","text":"/prepared/$thread","displayText":"Hidden"},
            {"id":"payment","role":"assistant","text":"/prepared/$thread","turnId":"sensitive"}
        ]"""
        val result = api.preparedHistory(home.copy(hidden = setOf("hidden"), verification = setOf("sensitive")))
        assertEquals(2, calls.size)
        assertEquals(0, result.failures)
        assertEquals(listOf(id, turn), result.links.map { it.id })
        assertNull(result.links.last().messageId)
    }
}
