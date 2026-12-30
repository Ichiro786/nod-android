package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.Bot
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.Home

/** Ordered by urgency so a live local signal can raise, never lower, what the server reported. */
internal enum class ChatStatus { Idle, Working, NeedsYou }

internal enum class DrawerPlace(val title: String) {
    Apps("Apps and channels"), Artifacts("Artifacts"), Settings("Settings"),
}

internal data class DrawerChat(
    /** Null for Nod's main chat. */
    val id: String?,
    val name: String,
    val initial: String,
    val summary: String,
    val status: ChatStatus,
    val active: Boolean,
    /** The bot to open in the editor sheet; null for the main chat, which cannot be edited. */
    val bot: Bot?,
)

/** First letter or digit of [text], upper-cased, or [fallback] when there is none. */
internal fun initialOf(text: String?, fallback: String = "N"): String =
    text?.trim()?.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: fallback

/** Host of the paired server, for display. Never includes the path, query or any credential. */
internal fun serverName(origin: String?): String? {
    if (origin.isNullOrBlank()) return null
    val host = runCatching { java.net.URI(origin.trim()).host }.getOrNull()
        ?: origin.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
            .substringBefore(':')
    return host.removePrefix("www.").takeIf { it.isNotBlank() }
}

/** The paired server's initial. IP addresses have no meaningful initial, so they fall back to Nod's. */
internal fun serverInitial(origin: String?): String {
    val host = serverName(origin) ?: return "N"
    val address = host.startsWith("[") || host.contains(':') || host.all { it.isDigit() || it == '.' }
    return if (address) "N" else initialOf(host)
}

internal fun connectionMood(connection: Connection) = when (connection) {
    Connection.Connected -> "awake"
    Connection.Loading, Connection.Checking -> "waking up"
    Connection.Unauthorized -> "token rejected"
    Connection.Offline, Connection.Unpaired -> "asleep"
}

internal fun pairedLine(origin: String?, connection: Connection) =
    "Paired with ${serverName(origin) ?: "your server"} · ${connectionMood(connection)}"

internal fun botStatus(status: String) = when (status) {
    "needs_you" -> ChatStatus.NeedsYou
    "working" -> ChatStatus.Working
    else -> ChatStatus.Idle
}

/** What this phone sees live in the open chat; the server's bot status can lag behind it. */
internal fun Home.liveStatus() = when {
    needsYou -> ChatStatus.NeedsYou
    working -> ChatStatus.Working
    else -> ChatStatus.Idle
}

private fun summaryFor(status: ChatStatus, idle: String) = when (status) {
    ChatStatus.NeedsYou -> "Needs your nod"
    ChatStatus.Working -> "Working"
    ChatStatus.Idle -> idle
}

internal fun drawerChats(home: Home, recent: List<String> = emptyList(), query: String = ""): List<DrawerChat> {
    val mainActive = home.botId == null
    val mainStatus = if (mainActive) home.liveStatus() else ChatStatus.Idle
    val main = DrawerChat(null, "Nod", "N", summaryFor(mainStatus, "Main chat"), mainStatus, mainActive, null)
    val chats = listOf(main) + home.bots.filter { it.id.isNotBlank() }.distinctBy { it.id }.map { bot ->
        val active = home.botId == bot.id
        val status = maxOf(botStatus(bot.status), if (active) home.liveStatus() else ChatStatus.Idle)
        DrawerChat(bot.id, bot.name.trim().ifBlank { "Untitled bot" }, initialOf(bot.name, "•"),
            summaryFor(status, bot.job), status, active, bot)
    }
    return chats.sortedBy { recent.indexOf(it.id.orEmpty()).takeIf { rank -> rank >= 0 } ?: Int.MAX_VALUE }.matching(query)
}

/** Always start from host order, never MRU. Removed ids vanish and newcomers follow the saved order. */
internal fun botCycle(home: Home, order: List<String>): List<DrawerChat> {
    val live = drawerChats(home).associateByTo(linkedMapOf()) { it.id }
    return buildList {
        add(checkNotNull(live.remove(null)))
        for (id in order) live.remove(id)?.let(::add)
        addAll(live.values)
    }
}

internal fun List<DrawerChat>.nextChat(): DrawerChat? {
    val current = indexOfFirst { it.active }
    return if (size < 2 || current < 0) null else get((current + 1) % size)
}

internal fun List<String>.moved(from: Int, to: Int): List<String> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

internal fun List<DrawerChat>.matching(query: String): List<DrawerChat> {
    val term = query.trim()
    if (term.isEmpty()) return this
    return filter { it.name.contains(term, ignoreCase = true) || (it.bot?.job ?: "Main chat").contains(term, ignoreCase = true) }
}

/** Pinned chats in the order they were pinned, skipping any that no longer exist. */
internal fun pinnedChats(chats: List<DrawerChat>, pinned: List<String>): List<DrawerChat> =
    pinned.mapNotNull { id -> chats.find { it.id.orEmpty() == id } }

internal enum class DrawerFilter(val label: String) {
    All("All chats"), Pinned("Pinned only"), Attention("Needs your nod"), Running("Working");

    fun matches(chat: DrawerChat, pinned: List<String>) = when (this) {
        All -> true
        Pinned -> chat.id.orEmpty() in pinned
        Attention -> chat.status == ChatStatus.NeedsYou
        Running -> chat.status == ChatStatus.Working
    }
}
