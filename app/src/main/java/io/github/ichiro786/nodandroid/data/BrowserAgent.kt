package io.github.ichiro786.nodandroid.data

import android.graphics.Bitmap
import java.net.URI
import kotlinx.serialization.json.*

internal const val BrowserControlCapability = "browser-control-v1"

internal enum class BrowserPrivacy { Visible, Private }

internal enum class BrowserControlAction(val wire: String) { Pause("pause"), Resume("resume") }

internal data class ValidCursor(val x: Float, val y: Float)

internal data class HandoffOffer(val turnId: String, val messageId: String)

internal data class ValidBrowserControlV1(
    val browserId: String,
    val turnId: String,
    val taskId: String?,
    val revision: Long,
    val control: BrowserControl,
    val origin: String?,
    val privacy: BrowserPrivacy,
    val handoffMessageId: String?,
    val takeoverRequest: BrowserTakeoverRequest,
    val recentActions: List<AgentAct>,
    val cursor: ValidCursor?,
    val paused: Boolean,
)

internal sealed interface TakeoverOutcome {
    data class Pending(val requestId: String, val revision: Long? = null) : TakeoverOutcome
    data class Offered(val requestId: String, val handoffMessageId: String, val revision: Long? = null) : TakeoverOutcome
    data class Conflict(val state: String, val message: String? = null, val revision: Long? = null) : TakeoverOutcome
    data class Private(val message: String? = null) : TakeoverOutcome
}

internal sealed interface BrowserControlOutcome {
    data class Updated(val paused: Boolean, val control: String? = null, val revision: Long? = null) : BrowserControlOutcome
    data class Conflict(val message: String? = null, val revision: Long? = null) : BrowserControlOutcome
    data class Private(val message: String? = null) : BrowserControlOutcome
}

/** What a look at Nod's browser came back with. The host decides what may be seen; nothing here fills a gap in. */
internal sealed interface BrowserLook {
    /** The page. [live] is false when the host could only offer an earlier picture, taken at [capturedAt]. */
    data class Page(
        val image: Bitmap,
        val live: Boolean,
        val capturedAt: String?,
        val origin: String? = null,
        val revision: Long? = null,
        val cursor: BrowserCursor? = null,
    ) : BrowserLook
    /** No page is open yet. */
    data object Empty : BrowserLook
    /** The host hides the page while something private is typed on it. */
    data object Private : BrowserLook
    /** The page couldn't be captured. [reason] is the host's own explanation. */
    data class Unavailable(val reason: String?) : BrowserLook
}

/** Who has the page right now. Exactly one of them, always said on screen. */
internal enum class BrowserControl(val label: String) {
    Idle("Nothing open"),
    Nod("Nod is driving"),
    Paused("Paused"),
    Offered("Waiting for you"),
    Owner("You’re in control"),
}

private val safeBrowserId = Regex("[A-Za-z0-9._-]{1,120}")
private val takeoverStates = setOf("none", "pending", "offered", "denied", "stale", "private", "expired", "cancelled")
private val secretQueryOrToken = Regex(
    """(?i)(?:bearer\s+\S+|\b(?:sk-|gh[pousr]_|github_pat_|xox[baprs]-|glpat-|AKIA|ASIA|AIza|eyJ)[\w-]{6,}|nodpair:)"""
)
private val inlineUrlWithTail = Regex("""(https?://)(?:[^\s/?#@]+@)?([^\s/?#@]+)(?:[^\s]*)""", RegexOption.IGNORE_CASE)
private val safeTypedKinds = setOf("type", "fill", "password", "secret", "credential", "card")

internal val CurrentBrowser.hasControlV1Capability: Boolean
    get() = capabilities?.contains(BrowserControlCapability) == true

internal fun strictOrigin(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 } ?: return null
    if (value.any { it.isWhitespace() || it.isISOControl() || it in "?#@" }) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme !in setOf("http", "https")) return null
    val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
    if (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") return null
    if (uri.port != -1 && uri.port !in 1..65535) return null
    val authorityHost = if (":" in host && !host.startsWith("[")) "[$host]" else host
    val portPart = when {
        uri.port == -1 -> ""
        scheme == "http" && uri.port == 80 -> ""
        scheme == "https" && uri.port == 443 -> ""
        else -> ":${uri.port}"
    }
    return "$scheme://$authorityHost$portPart"
}

internal fun redactUrlToOrigin(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 2048 } ?: return null
    if (value.any { it.isWhitespace() || it.isISOControl() }) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme !in setOf("http", "https")) return null
    val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    if (uri.port != -1 && uri.port !in 1..65535) return null
    val authorityHost = if (":" in host && !host.startsWith("[")) "[$host]" else host
    val portPart = when {
        uri.port == -1 -> ""
        scheme == "http" && uri.port == 80 -> ""
        scheme == "https" && uri.port == 443 -> ""
        else -> ":${uri.port}"
    }
    return "$scheme://$authorityHost$portPart"
}

private fun originDisplayHost(origin: String?): String? {
    val clean = redactUrlToOrigin(origin) ?: return null
    val uri = runCatching { URI(clean) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    return if (uri.port != -1) "$host:${uri.port}" else host
}

internal fun validCursor(cursor: BrowserCursor?, privacy: BrowserPrivacy, frameVisible: Boolean): ValidCursor? {
    if (privacy != BrowserPrivacy.Visible || !frameVisible || cursor == null || !cursor.visible) return null
    val x = cursor.x ?: return null
    val y = cursor.y ?: return null
    if (!x.isFinite() || !y.isFinite() || x !in 0.0..1.0 || y !in 0.0..1.0) return null
    return ValidCursor(x.toFloat(), y.toFloat())
}

internal fun CurrentBrowser.acceptsPage(page: BrowserLook.Page): Boolean {
    if (!hasControlV1Capability) return true
    val control = validatedControlV1() ?: return false
    return control.privacy == BrowserPrivacy.Visible && control.origin != null &&
        page.origin == control.origin && page.revision == control.revision
}

internal fun parseCursorHeaders(rawX: String?, rawY: String?, visible: String? = null): BrowserCursor? {
    if (visible?.equals("false", ignoreCase = true) == true) return BrowserCursor(visible = false)
    val x = rawX?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1.0 } ?: return null
    val y = rawY?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1.0 } ?: return null
    return BrowserCursor(x, y, visible = true)
}

internal fun redactBrowserAction(action: BrowserRecentAction): AgentAct? {
    val id = action.id.trim().takeIf { it.isNotEmpty() && it.length <= 120 && it.none(Char::isISOControl) } ?: return null
    val kind = action.kind.trim().lowercase()
    val label = when {
        kind == "type" -> "Typed in a field"
        kind == "fill" -> "Filled in a field"
        kind in safeTypedKinds -> "Entered private details"
        else -> {
            val cleaned = activityLabel(action.label)
                ?.let { inlineUrlWithTail.replace(it) { match -> match.groupValues[1] + match.groupValues[2] } }
                ?.takeIf { !secretQueryOrToken.containsMatchIn(it) }
            cleaned ?: browserVerbs[kind] ?: BrowserDone
        }
    }
    return AgentAct(id, label, originDisplayHost(action.origin), ActKind.Browser, now = false, since = action.at)
}

internal fun CurrentBrowser.validatedControlV1(): ValidBrowserControlV1? {
    if (!hasControlV1Capability) return null
    val id = browserId.trim().takeIf(safeBrowserId::matches) ?: return null
    val turn = turnId?.takeIf(wireUuid::matches) ?: return null
    val task = taskId?.let { it.takeIf(wireUuid::matches) ?: return null }
    val rev = revision?.takeIf { it >= 0L } ?: return null
    val ctrl = when (control) {
        "idle" -> BrowserControl.Idle
        "nod" -> BrowserControl.Nod
        "offered" -> BrowserControl.Offered
        "owner" -> BrowserControl.Owner
        else -> return null
    }
    val priv = when (privacy) {
        "visible" -> BrowserPrivacy.Visible
        "private" -> BrowserPrivacy.Private
        else -> return null
    }
    val validOrigin = origin?.let { strictOrigin(it) ?: return null }
    val handoffMsg = handoffMessageId?.let { it.takeIf(wireUuid::matches) ?: return null }
    val req = takeoverRequest ?: BrowserTakeoverRequest(state = "none")
    if (req.state !in takeoverStates) return null
    if (req.requestId != null && !wireUuid.matches(req.requestId)) return null
    if (req.handoffMessageId != null && !wireUuid.matches(req.handoffMessageId)) return null
    if (req.state == "offered" && req.handoffMessageId == null) return null
    val safeTakeover = req.copy(reason = req.reason?.let(::activityLabel))
    val actions = recentActions.mapNotNull(::redactBrowserAction)
    val validCur = if (priv == BrowserPrivacy.Visible) validCursor(cursor, priv, frameVisible = true) else null
    val isPaused = paused == true || status == "paused"
    return ValidBrowserControlV1(
        browserId = id,
        turnId = turn,
        taskId = task,
        revision = rev,
        control = ctrl,
        origin = validOrigin,
        privacy = priv,
        handoffMessageId = handoffMsg,
        takeoverRequest = safeTakeover,
        recentActions = actions,
        cursor = validCur,
        paused = isPaused,
    )
}

/**
 * [handoff] is the turn waiting with the page in the owner's hands. The host opens control only then: while Nod is
 * working its page can be watched, not touched.
 */
internal fun browserControl(browser: CurrentBrowser?, handoff: String?, driving: Boolean): BrowserControl {
    if (browser?.hasControlV1Capability == true) {
        val v1 = browser.validatedControlV1() ?: return BrowserControl.Idle
        return when (v1.control) {
            BrowserControl.Offered -> when {
                handoff != null && driving -> BrowserControl.Owner
                handoff != null && v1.privacy == BrowserPrivacy.Visible -> BrowserControl.Offered
                v1.paused -> BrowserControl.Paused
                else -> BrowserControl.Idle
            }
            BrowserControl.Owner -> when {
                handoff != null && driving && v1.privacy == BrowserPrivacy.Visible -> BrowserControl.Owner
                handoff != null && v1.privacy == BrowserPrivacy.Visible -> BrowserControl.Offered
                v1.paused -> BrowserControl.Paused
                else -> BrowserControl.Nod
            }
            BrowserControl.Nod -> if (v1.paused) BrowserControl.Paused else BrowserControl.Nod
            BrowserControl.Idle -> BrowserControl.Idle
            BrowserControl.Paused -> BrowserControl.Paused
        }
    }
    return when {
        handoff != null -> if (driving) BrowserControl.Owner else BrowserControl.Offered
        browser?.status == "running" -> BrowserControl.Nod
        browser?.status == "paused" -> BrowserControl.Paused
        else -> BrowserControl.Idle
    }
}

/** Whether **Take control** may open the interactive viewer right now. */
internal fun canTakeBrowserControl(browser: CurrentBrowser?, offer: HandoffOffer?, handoffTurn: String?, online: Boolean): Boolean {
    if (!online || handoffTurn == null) return false
    if (browser?.hasControlV1Capability == true) {
        val v1 = browser.validatedControlV1() ?: return false
        if (v1.privacy != BrowserPrivacy.Visible) return false
        if (v1.control !in setOf(BrowserControl.Offered, BrowserControl.Owner)) return false
        if (v1.origin == null || v1.handoffMessageId == null) return false
        if (offer == null) return false
        return offer.turnId == v1.turnId && offer.messageId == v1.handoffMessageId
    }
    return true
}

/** The waiting turn that hands this chat's page over, newest first. */
internal val Home.handoffTurn: String? get() = messages.lastOrNull { handoffs[it.id] == it.turnId && it.turnId != null && wireUuid.matches(it.turnId) }?.turnId

/** The waiting turn and exact handoff message id in this chat, newest first. */
internal val Home.handoffOffer: HandoffOffer? get() = messages.lastOrNull {
    handoffs[it.id] == it.turnId && it.turnId != null && wireUuid.matches(it.turnId) && wireUuid.matches(it.id)
}?.let { HandoffOffer(it.turnId!!, it.id) }

internal fun buildTakeoverRequest(requestId: String, browserId: String, expectedRevision: Long, turnId: String): JsonObject {
    require(wireUuid.matches(requestId))
    require(safeBrowserId.matches(browserId))
    require(expectedRevision >= 0L)
    require(wireUuid.matches(turnId))
    return buildJsonObject {
        put("requestId", requestId)
        put("browserId", browserId)
        put("expectedRevision", expectedRevision)
        put("turnId", turnId)
    }
}

internal fun parseTakeoverResponse(code: Int, raw: String, fallbackRequestId: String): TakeoverOutcome {
    val obj = runCatching { wire.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    val revision = (obj?.get("revision") as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0L }
    val requestId = obj?.text("requestId") ?: fallbackRequestId
    if (requestId != fallbackRequestId || !wireUuid.matches(requestId)) return TakeoverOutcome.Conflict("invalid")
    val message = obj?.text("error") ?: obj?.text("message")
    return when (code) {
        202 -> if (obj?.text("state") == "pending") TakeoverOutcome.Pending(requestId, revision) else TakeoverOutcome.Conflict("invalid")
        200 -> {
            val handoffMessageId = obj?.text("handoffMessageId")?.takeIf(wireUuid::matches)
            if (obj?.text("state") == "offered" && handoffMessageId != null) {
                TakeoverOutcome.Offered(requestId, handoffMessageId, revision)
            } else {
                TakeoverOutcome.Conflict("invalid", "The host didn’t confirm a valid handoff message.", revision)
            }
        }
        423 -> TakeoverOutcome.Private(message)
        409 -> TakeoverOutcome.Conflict(obj?.text("state") ?: "stale", message, revision)
        else -> TakeoverOutcome.Conflict("error", message, revision)
    }
}

internal fun buildControlRequest(turnId: String, expectedRevision: Long, action: BrowserControlAction): JsonObject {
    require(wireUuid.matches(turnId))
    require(expectedRevision >= 0L)
    return buildJsonObject {
        put("turnId", turnId)
        put("expectedRevision", expectedRevision)
        put("action", action.wire)
    }
}

internal fun parseControlResponse(code: Int, raw: String, action: BrowserControlAction): BrowserControlOutcome {
    val obj = runCatching { wire.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    val revision = (obj?.get("revision") as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0L }
    val message = obj?.text("error") ?: obj?.text("message")
    return when (code) {
        in 200..299 -> {
            val paused = action == BrowserControlAction.Pause
            if (obj?.get("paused") != JsonPrimitive(paused) || revision == null) return BrowserControlOutcome.Conflict("Control change not confirmed")
            BrowserControlOutcome.Updated(paused, obj?.text("control"), revision)
        }
        423 -> BrowserControlOutcome.Private(message)
        409 -> BrowserControlOutcome.Conflict(message, revision)
        else -> BrowserControlOutcome.Conflict(message, revision)
    }
}

internal fun browserInputRequest(
    turnId: String,
    inputs: List<JsonObject>,
    controlV1: Boolean,
    expectedOrigin: String?,
    expectedRevision: Long?,
    handoffMessageId: String?,
): JsonObject {
    require(wireUuid.matches(turnId))
    require(inputs.isNotEmpty())
    return buildJsonObject {
        put("turnId", turnId)
        if (controlV1) {
            val origin = requireNotNull(strictOrigin(expectedOrigin)) { "Verified origin required" }
            val revision = requireNotNull(expectedRevision?.takeIf { it >= 0L }) { "Revision required" }
            val msg = requireNotNull(handoffMessageId?.takeIf(wireUuid::matches)) { "Handoff message required" }
            put("expectedOrigin", origin)
            put("expectedRevision", revision)
            put("handoffMessageId", msg)
        }
        put("inputs", JsonArray(inputs))
    }
}

internal fun browserNavigateRequest(
    turnId: String,
    action: String,
    controlV1: Boolean,
    expectedOrigin: String?,
    expectedRevision: Long?,
    handoffMessageId: String?,
): JsonObject {
    require(wireUuid.matches(turnId))
    require(action in setOf("back", "reload"))
    return buildJsonObject {
        put("turnId", turnId)
        put("action", action)
        if (controlV1) {
            val origin = requireNotNull(strictOrigin(expectedOrigin)) { "Verified origin required" }
            val revision = requireNotNull(expectedRevision?.takeIf { it >= 0L }) { "Revision required" }
            val msg = requireNotNull(handoffMessageId?.takeIf(wireUuid::matches)) { "Handoff message required" }
            put("expectedOrigin", origin)
            put("expectedRevision", revision)
            put("handoffMessageId", msg)
        }
    }
}

/** One thing Nod did or is doing, ready to show. */
internal data class AgentAct(
    val id: String, val label: String, val site: String?, val kind: ActKind, val now: Boolean = false, val since: String? = null,
)

internal enum class ActKind { Browser, Search, File, Code, Message, Think, Other }

// src/server/activity.ts labelTool joins a browser label and its site with " · ". action-presentation.ts toolTitle names finished ones.
private const val BrowserLive = "Using Nod’s browser"
private const val BrowserDone = "Used Nod’s browser"
private const val BrowserStep = "Nod’s browser: "
private val chromeWords = Regex("your Chrome( connection| tabs)?$")
private val hostName = Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(:[0-9]+)?")

// src/providers/container-browser/protocol.ts browserAction, as toolTitle prints it, plus the runtime's own screenshot and handoff.
private val browserVerbs = mapOf(
    "open" to "Opened a page", "snapshot" to "Read the page", "screenshot" to "Looked at the page", "click" to "Clicked",
    "fill" to "Filled in a field", "type" to "Typed", "press" to "Pressed a key", "scroll" to "Scrolled", "select" to "Chose an option",
    "check" to "Ticked a box", "uncheck" to "Cleared a box", "hover" to "Pointed at something", "drag" to "Dragged something",
    "back" to "Went back", "forward" to "Went forward", "reload" to "Reloaded the page", "tab list" to "Checked open tabs",
    "tab switch" to "Switched tabs", "evaluate" to "Ran a check on the page", "wait" to "Waited for the page",
    "accept dialog" to "Accepted a dialog", "dismiss dialog" to "Closed a dialog", "handoff" to "Handed you the page",
)

/** Turns a host label into an act. Labels are public tool titles; anything that isn't one is dropped by [activityLabel]. */
internal fun agentAct(id: String, raw: String?, site: String?, now: Boolean = false, since: String? = null): AgentAct? {
    val label = activityLabel(raw) ?: return null
    val cut = label.lastIndexOf(" · ")
    val tail = if (cut < 0) null else label.substring(cut + 3).takeIf(hostName::matches)
    val title = if (tail == null) label else label.substring(0, cut)
    val where = site?.trim()?.takeIf(hostName::matches) ?: tail
    val browser = title == BrowserLive || title == BrowserDone || title.startsWith(BrowserStep) || chromeWords.containsMatchIn(title)
    val words = if (title.startsWith(BrowserStep)) browserVerbs[title.removePrefix(BrowserStep)] ?: BrowserDone else title
    val kind = when {
        browser -> ActKind.Browser
        title.startsWith("Search", ignoreCase = true) -> ActKind.Search
        title.startsWith("Reading a web page") || title.startsWith("Read a web page") || tail != null || where != null -> ActKind.Browser
        "file" in title.lowercase() -> ActKind.File
        "code" in title || "command" in title -> ActKind.Code
        "message" in title -> ActKind.Message
        title == "Thinking" || title == "Queued" -> ActKind.Think
        else -> ActKind.Other
    }
    return AgentAct(id, words, where, kind, now, since)
}

/** What is happening now, then what just happened, across everything the owner started from this chat. Newest first. */
internal fun Home.agentActs(): List<AgentAct> = (current + delegated).flatMap { step ->
    listOfNotNull(agentAct("now:${step.turnId}", step.displayLabel, step.site, now = true, since = step.quietSince ?: step.since)) +
        step.recent.mapNotNull { agentAct(it.id, it.summary, it.site) }
}.distinctBy { it.id }

/** The page Nod is on at this moment, as far as its own steps say. */
internal val Home.browsing: AgentAct? get() = agentActs().let { acts -> acts.firstOrNull { it.now && it.kind == ActKind.Browser } }

/** Asks in the chat, where Nod can hear it: the host has no route that takes a page away from a working turn. */
internal const val AskForPage = "Please pause on the page you have open and hand me the browser."

/** Input waiting to be sent, with moves and scrolls that would only repeat each other folded together. */
internal fun foldInputs(inputs: List<JsonObject>): List<JsonObject> {
    val out = ArrayList<JsonObject>()
    fun JsonObject.isMove() = text("type") == "mouse" && text("event") == "move"
    for (input in inputs) {
        val last = out.lastOrNull()
        when {
            last != null && input.isMove() && last.isMove() -> out[out.lastIndex] = input
            last != null && input.text("type") == "wheel" && last.text("type") == "wheel" ->
                out[out.lastIndex] = browserWheel(last.whole("deltaX") + input.whole("deltaX"), last.whole("deltaY") + input.whole("deltaY"))
            else -> out += input
        }
    }
    return out
}

private fun JsonObject.whole(name: String) = (this[name] as? JsonPrimitive)?.intOrNull ?: 0

// src/shared/browser-handoff.ts
internal fun browserWheel(x: Int, y: Int) = buildJsonObject { put("type", "wheel"); put("deltaX", x); put("deltaY", y) }
internal fun browserMouse(event: String, x: Float, y: Float) = buildJsonObject {
    require(event in setOf("move", "down", "up") && x in 0f..1f && y in 0f..1f)
    put("type", "mouse"); put("event", event); put("x", x); put("y", y)
    if (event != "move") put("button", "left")
}
internal fun browserKey(key: String) = buildJsonObject {
    require(key.matches(Regex("[A-Za-z0-9+]+")))
    put("type", "key"); put("key", key)
}
internal fun browserText(text: String) = buildJsonObject { require(text.isNotEmpty()); put("type", "text"); put("text", text) }
internal fun browserCopy() = buildJsonObject { put("type", "copy") }
