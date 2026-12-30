package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.ui.components.dotHop
import io.github.ichiro786.nodandroid.ui.components.morphRect
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class BrowserAgentTest {
    private fun step(id: String, task: String? = null, background: Boolean = false, run: String? = null, tool: String? = null,
        site: String? = null, recent: List<ActivitySummary> = emptyList()) =
        Step(id, "2026-12-29T10:00:00Z", taskId = task, background = background, runId = run,
            doing = if (tool == null) "model" else "tool", tool = tool, site = site, recent = recent)

    @Test fun aRequestThatBecameATaskStillShowsAsAReply() {
        assertFalse(step("a", task = "t").foreground)
        assertTrue(step("a", task = "t").delegated)
        assertFalse(step("a", task = "t", background = true).delegated)
        assertFalse(step("a", task = "t", run = "r").delegated)
        val home = Home(connection = Connection.Connected, delegated = listOf(step("a", task = "t")))
        assertTrue(home.replying)
        assertFalse(home.copy(stopped = true).replying)
        assertFalse(home.copy(delegated = emptyList()).replying)
        assertEquals("Thinking", home.replyLabel())
    }

    @Test fun browserLabelsSplitFromTheirSite() {
        val live = agentAct("1", "Using Nod’s browser · example.com", null, now = true)!!
        assertEquals("Using Nod’s browser" to "example.com", live.label to live.site)
        assertEquals(ActKind.Browser, live.kind)
        assertEquals("Clicked", agentAct("2", "Nod’s browser: click", null)!!.label)
        assertEquals("Checked open tabs", agentAct("3", "Nod’s browser: tab list", null)!!.label)
        assertEquals("Used Nod’s browser", agentAct("4", "Nod’s browser: something new", null)!!.label)
        assertEquals("example.com", agentAct("5", "Nod’s browser: open", "example.com")!!.site)
    }

    @Test fun textThatIsNotASiteStaysInTheLabel() {
        val act = agentAct("1", "Tidied notes · part two", null)!!
        assertEquals("Tidied notes · part two", act.label)
        assertNull(act.site)
        assertNull(agentAct("2", "{\"raw\":true}", null))
        assertNull(agentAct("3", "Nod’s browser: open", "javascript:alert(1)")!!.site)
    }

    @Test fun actsPutWhatIsHappeningFirst() {
        val home = Home(connection = Connection.Connected, delegated = listOf(step("a", task = "t", tool = "Using Nod’s browser",
            site = "example.com", recent = listOf(ActivitySummary("9", "Nod’s browser: open", "example.com")))))
        assertEquals(listOf("now:a", "9"), home.agentActs().map { it.id })
        assertEquals("example.com", home.browsing?.site)
    }

    @Test fun onlyAHandoffGivesTheOwnerControl() {
        val running = CurrentBrowser("b", status = "running")
        assertEquals(BrowserControl.Idle, browserControl(null, null, false))
        assertEquals(BrowserControl.Nod, browserControl(running, null, true))
        assertEquals(BrowserControl.Offered, browserControl(running, "turn", false))
        assertEquals(BrowserControl.Owner, browserControl(running, "turn", true))
    }

    @Test fun foldingKeepsOrderAndNeverMergesAcrossAClick() {
        val folded = foldInputs(listOf(browserWheel(0, 5), browserWheel(0, 7), browserMouse("down", .5f, .5f), browserMouse("up", .5f, .5f),
            browserMouse("move", .1f, .1f), browserMouse("move", .2f, .2f), browserWheel(0, 1)))
        assertEquals(listOf(browserWheel(0, 12), browserMouse("down", .5f, .5f), browserMouse("up", .5f, .5f), browserMouse("move", .2f, .2f), browserWheel(0, 1)), folded)
        assertEquals(2, foldInputs(listOf(browserText("a"), browserText("b"))).size)
        assertThrows(IllegalArgumentException::class.java) { browserKey("Enter\n") }
        assertThrows(IllegalArgumentException::class.java) { browserMouse("down", Float.NaN, 0f) }
    }

    @Test fun dotsLeaveAndLandOnTheGround() {
        for (i in 0..2) {
            val hops = (0..1000).map { dotHop(it / 1000f, i) }
            assertTrue(hops.all { it in 0f..1f })
            assertTrue(hops.max() > .99f)
            assertTrue(hops.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < .02f })
            assertEquals(hops.first(), hops.last(), .001f)
        }
    }

    @Test fun theSheetStartsAsTheAvatarAndEndsAsThePanel() {
        val from = Rect(100f, 20f, 170f, 90f)
        val to = Rect(8f, 40f, 400f, 720f)
        assertEquals(from, morphRect(from, to, 0f))
        assertEquals(to, morphRect(from, to, 1f))
        assertTrue(morphRect(from, to, -.2f).let { it.width >= 0f && it.height >= 0f })
    }

    private val turnId = "00000000-0000-4000-8000-000000000088"
    private val taskId = "00000000-0000-4000-8000-000000000012"
    private val msgId = "00000000-0000-4000-8000-000000000099"
    private val reqId = "00000000-0000-4000-8000-000000000077"

    private fun v1Browser(
        capabilities: List<String>? = listOf(BrowserControlCapability),
        browserId: String = "br_01J9Z",
        revision: Long? = 42L,
        control: String? = "nod",
        turn: String? = turnId,
        task: String? = taskId,
        origin: String? = "https://example.com",
        privacy: String? = "visible",
        handoffMessageId: String? = null,
        takeover: BrowserTakeoverRequest? = BrowserTakeoverRequest(state = "none"),
        recent: List<BrowserRecentAction> = emptyList(),
        cursor: BrowserCursor? = null,
        paused: Boolean? = false,
        status: String = "running",
    ) = CurrentBrowser(
        browserId = browserId,
        title = "Checkout",
        status = status,
        capabilities = capabilities,
        revision = revision,
        control = control,
        turnId = turn,
        taskId = task,
        origin = origin,
        privacy = privacy,
        handoffMessageId = handoffMessageId,
        takeoverRequest = takeover,
        recentActions = recent,
        cursor = cursor,
        paused = paused,
    )

    @Test fun capabilityGatesControlV1AndDecodesFixture() {
        assertNull(CurrentBrowser("b1", status = "running").validatedControlV1())
        assertNull(v1Browser(capabilities = listOf("other-v1")).validatedControlV1())
        val fixture = """{"currentBrowser":{
            "capabilities":["browser-control-v1"],
            "status":"running",
            "browserId":"br_01J9Z",
            "revision":42,
            "control":"nod",
            "turnId":"$turnId",
            "taskId":"$taskId",
            "title":"Checkout – Example",
            "origin":"https://example.com",
            "privacy":"visible",
            "handoffMessageId":null,
            "takeoverRequest":{"state":"none"},
            "cursor":{"x":0.4,"y":0.6,"visible":true},
            "recentActions":[{"id":"act_9","kind":"navigate","label":"Opened cart","origin":"https://example.com","at":"2026-12-29T22:50:00Z"}]
        }}"""
        val decoded = wire.decodeFromString<BrowserNow>(fixture).currentBrowser!!
        val valid = decoded.validatedControlV1()!!
        assertEquals("br_01J9Z", valid.browserId)
        assertEquals(42L, valid.revision)
        assertEquals(BrowserControl.Nod, valid.control)
        assertEquals(BrowserPrivacy.Visible, valid.privacy)
        assertEquals("https://example.com", valid.origin)
        assertEquals(ValidCursor(0.4f, 0.6f), valid.cursor)
        assertEquals("Opened cart", valid.recentActions.single().label)
        assertEquals("example.com", valid.recentActions.single().site)
    }

    @Test fun invalidControlV1FieldsFailClosed() {
        assertNull(v1Browser(turn = "not-a-uuid").validatedControlV1())
        assertNull(v1Browser(revision = -1L).validatedControlV1())
        assertNull(v1Browser(revision = null).validatedControlV1())
        assertNull(v1Browser(browserId = "../bad").validatedControlV1())
        assertNull(v1Browser(control = "forced").validatedControlV1())
        assertNull(v1Browser(privacy = "masked").validatedControlV1())
        assertNull(v1Browser(origin = "https://example.com/path?secret=1").validatedControlV1())
        assertNull(v1Browser(origin = "https://user:pass@example.com").validatedControlV1())
        assertNull(v1Browser(origin = "javascript:alert(1)").validatedControlV1())
        assertNull(v1Browser(task = "bad").validatedControlV1())
        assertNull(v1Browser(handoffMessageId = "bad").validatedControlV1())
        assertNull(v1Browser(takeover = BrowserTakeoverRequest(state = "unknown")).validatedControlV1())
        assertNull(v1Browser(takeover = BrowserTakeoverRequest(state = "offered", handoffMessageId = null)).validatedControlV1())
        val invalid = v1Browser(revision = -1L, control = "offered", handoffMessageId = msgId)
        assertEquals(BrowserControl.Idle, browserControl(invalid, turnId, driving = true))
        assertFalse(canTakeBrowserControl(invalid, HandoffOffer(turnId, msgId), turnId, online = true))
    }

    @Test fun controlV1EnforcesWaitingTurnMessageOriginAndPrivacy() {
        val offer = HandoffOffer(turnId, msgId)
        val offered = v1Browser(control = "offered", handoffMessageId = msgId)
        assertTrue(canTakeBrowserControl(offered, offer, turnId, online = true))
        assertFalse(canTakeBrowserControl(offered, offer, turnId, online = false))
        assertFalse(canTakeBrowserControl(offered, HandoffOffer(turnId, reqId), turnId, online = true))
        assertFalse(canTakeBrowserControl(offered, null, turnId, online = true))
        assertFalse(canTakeBrowserControl(offered.copy(origin = null), offer, turnId, online = true))
        assertFalse(canTakeBrowserControl(offered.copy(privacy = "private"), offer, turnId, online = true))
        assertEquals(BrowserControl.Paused, browserControl(v1Browser(control = "offered", handoffMessageId = msgId, paused = true), null, driving = false))
        assertEquals(BrowserControl.Paused, browserControl(v1Browser(control = "nod", paused = true), null, driving = false))
        assertEquals(BrowserControl.Nod, browserControl(v1Browser(control = "nod", paused = false), null, driving = false))
        assertEquals(BrowserControl.Offered, browserControl(CurrentBrowser("b1", status = "running"), turnId, driving = false))
        assertTrue(canTakeBrowserControl(CurrentBrowser("b1", status = "running"), null, turnId, online = true))
    }

    @Test fun originsAndRecentActionsRedactSecretsAndTypedContent() {
        assertEquals("https://example.com", strictOrigin("https://example.com/"))
        assertEquals("http://127.0.0.1:9222", strictOrigin("http://127.0.0.1:9222"))
        assertEquals("http://[::1]:3000", strictOrigin("http://[::1]:3000"))
        assertNull(strictOrigin("https://example.com/checkout?token=abc"))
        assertNull(strictOrigin("https://example.com#section"))
        assertNull(strictOrigin("https://user:pw@example.com"))
        assertEquals("https://example.com:8443", redactUrlToOrigin("https://user:pw@Example.com:8443/pay?cvv=999#top"))

        val typed = redactBrowserAction(BrowserRecentAction("1", "type", "Typed my-secret-password", "https://example.com/login?sid=123"))!!
        assertEquals("Typed in a field", typed.label)
        assertEquals("example.com", typed.site)
        val nav = redactBrowserAction(BrowserRecentAction("2", "navigate", "Opened https://user:pw@example.com/cart?token=abc", "https://example.com/cart?token=abc"))!!
        assertEquals("Opened https://example.com", nav.label)
        assertEquals("example.com", nav.site)
        val secret = redactBrowserAction(BrowserRecentAction("3", "click", "Clicked Bearer sk-secret123456", "https://example.com"))!!
        assertEquals("Clicked", secret.label)
    }

    @Test fun cursorIsOnlyReportedForVisibleInBoundsFrames() {
        assertEquals(ValidCursor(0f, 1f), validCursor(BrowserCursor(0.0, 1.0, visible = true), BrowserPrivacy.Visible, frameVisible = true))
        assertNull(validCursor(BrowserCursor(0.5, 0.5, visible = true), BrowserPrivacy.Private, frameVisible = true))
        assertNull(validCursor(BrowserCursor(0.5, 0.5, visible = true), BrowserPrivacy.Visible, frameVisible = false))
        assertNull(validCursor(BrowserCursor(0.5, 0.5, visible = false), BrowserPrivacy.Visible, frameVisible = true))
        assertNull(validCursor(BrowserCursor(Double.NaN, 0.5), BrowserPrivacy.Visible, frameVisible = true))
        assertNull(validCursor(BrowserCursor(-0.01, 0.5), BrowserPrivacy.Visible, frameVisible = true))
        assertNull(validCursor(BrowserCursor(0.5, 1.01), BrowserPrivacy.Visible, frameVisible = true))
        assertNull(v1Browser(privacy = "private", cursor = BrowserCursor(0.5, 0.5)).validatedControlV1()!!.cursor)
        assertEquals(BrowserCursor(0.25, 0.75, visible = true), parseCursorHeaders("0.25", "0.75"))
        assertEquals(BrowserCursor(visible = false), parseCursorHeaders("0.25", "0.75", "false"))
        assertNull(parseCursorHeaders("1.5", "0.5"))
    }

    @Test fun inputRequiresNewRevisionAndAffirmativeReceipt() {
        assertEquals(43L, confirmedBrowserRevision("""{"ok":true,"revision":43}""", 42L))
        for (ack in listOf("{}", """{"ok":true,"revision":42}""", """{"ok":false,"revision":43}""",
            """{"ok":true,"revision":"43"}""")) {
            assertTrue(runCatching { confirmedBrowserRevision(ack, 42L) }.isFailure)
        }
    }

    @Test fun parsesTakeoverAndControlResponses() {
        val pending = parseTakeoverResponse(202, """{"state":"pending","requestId":"$reqId","revision":43}""", reqId)
        assertEquals(TakeoverOutcome.Pending(reqId, 43L), pending)
        assertTrue(parseTakeoverResponse(202, "{}", reqId) is TakeoverOutcome.Conflict)
        assertTrue(parseControlResponse(200, "{}", BrowserControlAction.Pause) is BrowserControlOutcome.Conflict)
        assertTrue(parseControlResponse(200, """{"paused":false,"revision":43}""", BrowserControlAction.Pause) is BrowserControlOutcome.Conflict)
        val offered = parseTakeoverResponse(200, """{"state":"offered","requestId":"$reqId","handoffMessageId":"$msgId","revision":44}""", reqId)
        assertEquals(TakeoverOutcome.Offered(reqId, msgId, 44L), offered)
        assertTrue(parseTakeoverResponse(200, """{"state":"offered","requestId":"$reqId"}""", reqId) is TakeoverOutcome.Conflict)
        assertEquals(TakeoverOutcome.Conflict("denied", "Declined", 45L), parseTakeoverResponse(409, """{"state":"denied","error":"Declined","revision":45}""", reqId))
        assertEquals(TakeoverOutcome.Private("Payment screen"), parseTakeoverResponse(423, """{"error":"Payment screen"}""", reqId))

        assertEquals(BrowserControlOutcome.Updated(true, "nod", 46L), parseControlResponse(200, """{"paused":true,"control":"nod","revision":46}""", BrowserControlAction.Pause))
        assertEquals(BrowserControlOutcome.Conflict("Stale", 47L), parseControlResponse(409, """{"error":"Stale","revision":47}""", BrowserControlAction.Resume))
        assertEquals(BrowserControlOutcome.Private("Private"), parseControlResponse(423, """{"error":"Private"}""", BrowserControlAction.Resume))
    }

    @Test fun repositoryReusesIdempotentTakeoverRequestIdAndSendsControlBody() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        val statuses = ArrayDeque(listOf(202, 503, 409, 200))
        val pair = Pairing.create("https://nod.example.com", "k".repeat(48))!!
        val api = NodApi(pair, Interceptor { chain ->
            val req = chain.request()
            val body = req.body?.let { Buffer().also(it::writeTo).readUtf8() }.orEmpty()
            sent += req.url.encodedPath to body
            val code = statuses.removeFirstOrNull() ?: 200
            val json = when (code) {
                202 -> """{"state":"pending"}"""
                409 -> """{"state":"stale","error":"Stale"}"""
                503 -> """{"error":"Busy"}"""
                else -> if (req.url.encodedPath.endsWith("control")) """{"paused":true,"revision":43}"""
                else """{"state":"offered","handoffMessageId":"$msgId","revision":43}"""
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("Test")
                .body(json.toResponseBody("application/json".toMediaType())).build()
        })
        val repo = WorkRepository(api, onChanged = {}, onRunStarted = {})
        val valid = v1Browser().validatedControlV1()!!
        assertTrue(repo.requestBrowserTakeover(valid) is TakeoverOutcome.Pending)
        try { repo.requestBrowserTakeover(valid); fail("Expected 503") } catch (e: HttpFailure) { assertEquals(503, e.code) }
        assertTrue(repo.requestBrowserTakeover(valid) is TakeoverOutcome.Conflict)
        assertTrue(repo.requestBrowserTakeover(valid) is TakeoverOutcome.Offered)
        val firstId = wire.decodeFromString<kotlinx.serialization.json.JsonObject>(sent[0].second).text("requestId")
        val secondId = wire.decodeFromString<kotlinx.serialization.json.JsonObject>(sent[1].second).text("requestId")
        val thirdId = wire.decodeFromString<kotlinx.serialization.json.JsonObject>(sent[2].second).text("requestId")
        val fourthId = wire.decodeFromString<kotlinx.serialization.json.JsonObject>(sent[3].second).text("requestId")
        assertEquals(firstId, secondId)
        assertEquals(firstId, thirdId)
        assertNotEquals(firstId, fourthId)
        assertEquals(42L, (wire.decodeFromString<kotlinx.serialization.json.JsonObject>(sent[0].second)["expectedRevision"] as JsonPrimitive).longOrNull)

        assertEquals(BrowserControlOutcome.Updated(true, revision = 43L), repo.controlBrowser(valid, BrowserControlAction.Pause))
        val controlBody = wire.decodeFromString<kotlinx.serialization.json.JsonObject>(sent[4].second)
        assertEquals("/api/browser/control", sent[4].first)
        assertEquals(turnId, controlBody.text("turnId"))
        assertEquals("pause", controlBody.text("action"))
        assertEquals(42L, (controlBody["expectedRevision"] as JsonPrimitive).longOrNull)
    }

    @Test fun browserLookTreatsPrivateHeadersAndJsonAsPrivate() = runBlocking {
        val pair = Pairing.create("https://nod.example.com", "k".repeat(48))!!
        fun lookWith(code: Int, contentType: String, body: String, extraHeader: Pair<String, String>? = null) = runBlocking {
            val api = NodApi(pair, Interceptor { chain ->
                val builder = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Test")
                if (extraHeader != null) builder.header(extraHeader.first, extraHeader.second)
                builder.body(body.toResponseBody(contentType.toMediaType())).build()
            })
            api.browserLook()
        }
        assertEquals(BrowserLook.Private, lookWith(423, "application/json", """{"error":"paused"}"""))
        assertEquals(BrowserLook.Private, lookWith(200, "image/png", "not-decoded", "X-Screen-Privacy" to "private"))
        assertEquals(BrowserLook.Private, lookWith(200, "application/json", """{"privacy":"private"}"""))
        assertEquals(BrowserLook.Unavailable(null), lookWith(200, "application/json", """{"privacy":"visible"}"""))
    }
}
