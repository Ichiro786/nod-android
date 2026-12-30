package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.data.Bot
import io.github.ichiro786.nodandroid.data.DrawerMemory
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.Connection
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class BotOrderTest {
    private val home = Home(Connection.Connected, bots = listOf("a", "b", "b", "", "c").map { Bot(id = it, name = it) })

    @Test fun oldCacheAndChangingRoster() {
        val old = Json.decodeFromString<DrawerMemory>("""{"recent":["c"],"pinned":["b"]}""")
        assertEquals("a", botCycle(home, old.botOrder).nextChat()?.id)
        val saved = old.copy(botOrder = listOf("b", "gone", "b", "a")).visit("a").pin("c")
        assertEquals(listOf(null, "b", "a", "c"), botCycle(home, saved.botOrder).map { it.id })
        assertNull(botCycle(home.copy(bots = emptyList()), saved.botOrder).nextChat())
        assertNull(botCycle(home.copy(botId = "gone"), saved.botOrder).nextChat())
        assertEquals("Nod", botCycle(home.copy(botId = "c"), saved.botOrder).nextChat()?.name)
    }

    @Test fun orderIsAMoveNotASwap() {
        val ids = listOf("a", "b", "c")
        assertEquals(listOf("c", "a", "b"), ids.moved(2, 0))
        assertEquals(listOf("b", "c", "a"), ids.moved(0, 2))
        assertSame(ids, ids.moved(-1, 2))
        assertSame(ids, ids.moved(1, 3))
        assertTrue(startsBotLift(2f, -14f))
        assertFalse(startsBotLift(7f, -7f))
        assertFalse(startsBotLift(0f, 20f))
    }
}
