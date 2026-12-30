package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.DrawerMemory
import io.github.ichiro786.nodandroid.data.Bot
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.Home
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NodDrawerModelTest {
    private val research = Bot(id = "b1", name = "research", job = "Reads papers")
    private val ops = Bot(id = "b2", name = "  ops", job = "Keeps servers up", status = "working")
    private val home = Home(Connection.Connected, "https://studio.tail1234.ts.net", bots = listOf(research, ops))

    @Test fun filtersUseUniqueLiveRowsAndTheMainPin() {
        val chats = drawerChats(home.copy(bots = listOf(research, ops, research)))
        assertEquals(3, chats.size)
        assertEquals("b2", chats.single { DrawerFilter.Running.matches(it, emptyList()) }.id)
        assertNull(chats.single { DrawerFilter.Pinned.matches(it, listOf("")) }.id)
        assertTrue(chats.none { DrawerFilter.Attention.matches(it, emptyList()) })
    }

    @Test fun recentChatsIgnoreRemovedBotsAndKeepUnvisitedChatsAvailable() {
        val recent = listOf("b2", "removed", "")
        assertEquals(listOf("b2", null, "b1"), drawerChats(home, recent).map { it.id })
        assertEquals(listOf("b1", "b2", null), drawerChats(home, DrawerMemory(recent).visit("b1").recent).map { it.id })
        assertEquals(listOf("", "b2", "removed"), DrawerMemory(recent).visit(null).recent)
    }

    @Test fun pinnedChatsKeepTheirOrderAndDropRemovedBots() {
        val memory = DrawerMemory().pin("b2").pin("removed")
        assertEquals("the main chat starts pinned", listOf("", "b2", "removed"), memory.pinned)
        assertEquals(listOf(null, "b2"), pinnedChats(drawerChats(home), memory.pinned).map { it.id })
        assertEquals(listOf("b2", "removed"), memory.pin(null).pinned)
    }

    @Test fun searchMatchesNamesAndJobsEvenWhenLiveStatusReplacesTheSummary() {
        assertEquals("b2", drawerChats(home, query = "  SERVERS ").single().id)
        assertEquals("b1", drawerChats(home, query = "Search").single().id)
        assertNull(drawerChats(home, query = "main chat").single().id)
        assertTrue(drawerChats(home, query = "missing").isEmpty())
    }

    @Test fun initialsComeFromRealNames() {
        assertEquals("R", initialOf("research"))
        assertEquals("O", initialOf("  ops"))
        assertEquals("2", initialOf("2nd brain"))
        assertEquals("É", initialOf("éclair"))
        assertEquals("N", initialOf(""))
        assertEquals("N", initialOf(null))
        assertEquals("•", initialOf("🙂", "•"))
    }

    @Test fun serverNameIsTheHostOnly() {
        assertEquals("studio.tail1234.ts.net", serverName("https://studio.tail1234.ts.net"))
        assertEquals("nod.example.com", serverName("https://www.nod.example.com:8443"))
        assertEquals("box.local", serverName("https://box.local/"))
        assertNull(serverName(null))
        assertNull(serverName("  "))
    }

    @Test fun serverInitialFallsBackToNodForAddresses() {
        assertEquals("S", serverInitial("https://studio.tail1234.ts.net"))
        assertEquals("N", serverInitial("https://100.64.0.7:8443"))
        assertEquals("N", serverInitial("https://[fd7a:115c::1]:8443"))
        assertEquals("N", serverInitial(null))
    }

    @Test fun pairedLineSaysAwakeOnlyWhenConnected() {
        val origin = "https://studio.tail1234.ts.net"
        assertEquals("Paired with studio.tail1234.ts.net · awake", pairedLine(origin, Connection.Connected))
        assertEquals("Paired with studio.tail1234.ts.net · asleep", pairedLine(origin, Connection.Offline))
        assertEquals("Paired with studio.tail1234.ts.net · waking up", pairedLine(origin, Connection.Checking))
        assertEquals("Paired with studio.tail1234.ts.net · token rejected", pairedLine(origin, Connection.Unauthorized))
        assertEquals("Paired with your server · asleep", pairedLine(null, Connection.Offline))
    }

    @Test fun mainChatComesFirstThenBotsWithEditableEntries() {
        val chats = drawerChats(home)
        assertEquals(listOf(null, "b1", "b2"), chats.map { it.id })
        assertEquals(listOf("N", "R", "O"), chats.map { it.initial })
        assertEquals(listOf("Nod", "research", "ops"), chats.map { it.name })
        assertNull(chats[0].bot)
        assertEquals(research, chats[1].bot)
        assertTrue(chats[0].active)
        assertFalse(chats[1].active)
        assertEquals("Main chat", chats[0].summary)
        assertEquals("Reads papers", chats[1].summary)
    }

    @Test fun serverBotStatusDrivesTheDot() {
        val chats = drawerChats(home)
        assertEquals(ChatStatus.Idle, chats[1].status)
        assertEquals(ChatStatus.Working, chats[2].status)
        assertEquals("Working", chats[2].summary)
        val waiting = drawerChats(home.copy(bots = listOf(research.copy(status = "needs_you"))))
        assertEquals(ChatStatus.NeedsYou, waiting[1].status)
        assertEquals("Needs your nod", waiting[1].summary)
    }

    @Test fun openChatUsesItsLiveStateButNeverLowersTheServerStatus() {
        // This phone's own turn is running in the open bot chat before the server reports it.
        val busy = drawerChats(home.copy(botId = "b1", turns = setOf("t")))
        assertTrue(busy[1].active)
        assertFalse(busy[0].active)
        assertEquals(ChatStatus.Working, busy[1].status)
        assertEquals(ChatStatus.Idle, busy[0].status)
        // A pending payment verification in the open chat raises it to needs-you.
        val verify = drawerChats(home.copy(botId = "b2", verification = setOf("v")))
        assertEquals(ChatStatus.NeedsYou, verify[2].status)
        // An idle open chat keeps the server's working status.
        assertEquals(ChatStatus.Working, drawerChats(home.copy(botId = "b2"))[2].status)
        // Live state of the main chat shows on the Nod entry only.
        val main = drawerChats(home.copy(turns = setOf("t")))
        assertEquals(ChatStatus.Working, main[0].status)
        assertEquals(ChatStatus.Idle, main[1].status)
    }

    @Test fun botsWithoutIdsAreNotListedAndBlankNamesStillRead() {
        val chats = drawerChats(home.copy(bots = listOf(Bot(name = "ghost"), Bot(id = "b3", name = " "))))
        assertEquals(listOf(null, "b3"), chats.map { it.id })
        assertEquals("Untitled bot", chats[1].name)
        assertEquals("•", chats[1].initial)
    }
}
