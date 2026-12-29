package io.github.ichiro786.nodandroid.data

import android.graphics.Bitmap
import kotlinx.serialization.json.*

/** What a look at Nod's browser came back with. The host decides what may be seen; nothing here fills a gap in. */
internal sealed interface BrowserLook {
    /** The page. [live] is false when the host could only offer an earlier picture, taken at [capturedAt]. */
    data class Page(val image: Bitmap, val live: Boolean, val capturedAt: String?) : BrowserLook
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
    Offered("Waiting for you"),
    Owner("You’re in control"),
}

/**
 * [handoff] is the turn waiting with the page in the owner's hands. The host opens control only then: while Nod is
 * working its page can be watched, not touched.
 */
internal fun browserControl(browser: CurrentBrowser?, handoff: String?, driving: Boolean): BrowserControl = when {
    handoff != null -> if (driving) BrowserControl.Owner else BrowserControl.Offered
    browser?.status == "running" -> BrowserControl.Nod
    else -> BrowserControl.Idle
}

/** The waiting turn that hands this chat's page over, newest first. */
internal val Home.handoffTurn: String? get() = messages.lastOrNull { handoffs[it.id] == it.turnId && it.turnId != null && wireUuid.matches(it.turnId) }?.turnId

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
