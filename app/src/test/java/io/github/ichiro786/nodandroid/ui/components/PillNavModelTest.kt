package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.NodTab
import org.junit.Assert.*
import org.junit.Test

class PillNavModelTest {
    private val approval = Message("a", "assistant", approval = Approval("x", "pending", "Send email"))
    private val waitingTask = Task("t", "Book", "needs_you", "2026-12-16T09:00:00Z", "2026-12-16T09:00:00Z")

    @Test fun badgeLabelsCapAtNinePlusAndDotHasNoText() {
        assertEquals("", NavBadge(0).label)
        assertEquals("3", NavBadge(3).label)
        assertEquals("9+", NavBadge(12).label)
        assertEquals("Needs your nod", NavBadge(0).description)
        assertEquals("1 needs your nod", NavBadge(1).description)
    }

    @Test fun waitingItemsAreBadgedWhereTheyLive() {
        val home = Home(Connection.Connected, messages = listOf(approval), verification = setOf("v"), tasks = listOf(waitingTask))
        val badges = navBadges(home, selected = null)
        assertEquals(NavBadge(2), badges[NodTab.Chat])
        assertEquals(NavBadge(1), badges[NodTab.Tasks])
    }

    @Test fun answeredOrDismissedItemsAreNotCounted() {
        assertTrue(navBadges(Home(Connection.Connected, messages = listOf(approval), answered = mapOf("a" to "Yes")), null).isEmpty())
        assertTrue(navBadges(Home(Connection.Connected, messages = listOf(approval), hidden = setOf("a")), null).isEmpty())
    }

    @Test fun needsYouWithNoKnownItemIsADotOnChat() {
        val home = Home(Connection.Connected, botId = "b", bots = listOf(Bot("b", "Nod", status = "needs_you")))
        assertEquals(mapOf(NodTab.Chat to NavBadge(0)), navBadges(home, null))
    }

    @Test fun answeredItemIsNotADotButOtherWaitingItemsStillCount() {
        val stale = Home(Connection.Connected, botId = "b", bots = listOf(Bot("b", "Nod", status = "needs_you")),
            messages = listOf(approval), answered = mapOf("a" to "Yes"))
        assertTrue(navBadges(stale, null).isEmpty())
        val another = approval.copy(id = "a2", approval = Approval("y", "pending", "Send email"))
        assertEquals(NavBadge(1), navBadges(stale.copy(messages = listOf(approval, another)), null)[NodTab.Chat])
    }

    @Test fun theSelectedTabShowsNoBadge() {
        val home = Home(Connection.Connected, messages = listOf(approval), tasks = listOf(waitingTask))
        assertEquals(setOf(NodTab.Tasks), navBadges(home, NodTab.Chat).keys)
    }
}
