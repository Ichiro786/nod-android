package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class MessageSearchTest {
    @Test fun restoredChatSearchesOnlyVisibleWordsAndNewestFirst() {
        val first = Message("1", "user", "private", displayText = "Hello")
        val last = Message("2", "assistant", "HELLO there")
        val offline = Home().restore(ChatCache("thread", null, listOf(first, last), emptyList()))
        assertEquals(listOf(last, first), offline.searchMatches(" hello ", emptyList()))
        assertEquals("Hello", first.searchPreview)
        assertTrue(offline.searchMatches("private", emptyList()).isEmpty())
        assertTrue(offline.searchMatches(" ", listOf(last)).isEmpty())
    }

    @Test fun retriesAndHistoryPagesMergeWithoutHiddenOrCrossChatResults() {
        val rows = (0..SearchPageSize).map { Message("m$it", "user", "match", botId = "bot") }
        val hidden = rows.first().copy(id = "hidden")
        val other = hidden.copy(id = "main", botId = null)
        val chat = Home(botId = "bot", messages = rows.drop(1) + hidden + other, hidden = setOf(hidden.id))
        assertEquals(rows.drop(1).reversed(), chat.searchMatches("match", emptyList()))
        val hit = rows.last().copy(snippet = "host excerpt")
        val older = chat.copy(messages = listOf(rows.first()) + chat.messages)
        val merged = older.searchMatches("match", listOf(hit, hidden, other, hit))
        assertEquals(hit, merged.first())
        assertEquals("host excerpt", merged.first().searchPreview)
        assertEquals(rows.reversed().map { it.id }, merged.map { it.id })
        assertEquals(listOf(rows.first()), merged.drop(SearchPageSize))
    }
}
