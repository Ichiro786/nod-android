package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.ui.NodTab

/** A needs-you badge on a pill tab. [count] 0 is a plain dot: Nod says it needs you but no item is known yet. */
internal data class NavBadge(val count: Int) {
    /** Badge text: empty for a dot, the count up to 9, then "9+". */
    val label get() = when {
        count <= 0 -> ""
        count > 9 -> "9+"
        else -> count.toString()
    }
    val description get() = when {
        count <= 0 -> "Needs your nod"
        count == 1 -> "1 needs your nod"
        else -> "$label need your nod"
    }
}

/**
 * Needs-you badge rules for the pill nav:
 * - Chat counts approvals and questions still waiting in this chat (not answered or dismissed on this phone)
 *   plus payment verifications. Tasks counts tasks waiting on the owner. Each item is badged where it lives.
 * - When Nod reports needs-you but neither list holds a waiting item, Chat gets a dot instead of a count,
 *   unless an item answered or dismissed on this phone accounts for it: the owner already dealt with that.
 * - The tab you're on shows no badge: that screen already lists what's waiting.
 */
internal fun navBadges(home: Home, selected: NodTab?): Map<NodTab, NavBadge> {
    val chat = home.messages.count { it.pending && it.id !in home.answered && it.id !in home.dismissed } +
        home.verification.size
    val tasks = home.tasks.count { it.status == "needs_you" }
    // An item the owner already answered or dismissed here still reads as pending (and as needsYou) until the
    // server catches up; it is a known item, already dealt with, so it must not fall through to the dot.
    val handled = home.messages.any { it.pending && (it.id in home.answered || it.id in home.dismissed) }
    return buildMap {
        when {
            chat > 0 -> put(NodTab.Chat, NavBadge(chat))
            tasks == 0 && !handled && home.needsYou -> put(NodTab.Chat, NavBadge(0))
        }
        if (tasks > 0) put(NodTab.Tasks, NavBadge(tasks))
        selected?.let { remove(it) }
    }
}
