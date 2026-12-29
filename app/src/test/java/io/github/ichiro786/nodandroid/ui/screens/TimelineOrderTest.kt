package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.Message
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineOrderTest {
    private fun m(id: String, at: String, role: String = "user") = Message(id, role, id, createdAt = at)
    private val saved = listOf(m("a", "2026-12-24T10:00:00Z"), m("b", "2026-12-24T10:01:00Z", "assistant"), m("c", "2026-12-29T09:00:00Z"))
    private fun ids(outgoing: List<Message>, failed: Set<String> = emptySet()) = timeline(saved, outgoing, failed).map { it.id }.reversed()

    @Test fun aMessageBeingSentIsNewestWhateverThePhonesClockSays() =
        assertEquals(listOf("a", "b", "c", "x"), ids(listOf(m("x", "2026-12-20T00:00:00Z"))))

    @Test fun anOldFailureStaysOnItsDay() =
        assertEquals(listOf("a", "b", "x", "c"), ids(listOf(m("x", "2026-12-24T12:00:00Z")), setOf("x")))

    @Test fun theEchoReplacesTheOptimisticCopy() {
        assertEquals(listOf("a", "b", "c"), ids(listOf(m("c", "2026-12-29T09:00:01Z"))))
        assertEquals("replayed twice", listOf("a", "b", "c", "x"), ids(listOf(m("x", "2026-12-29T09:02:00Z"), m("x", "2026-12-29T09:02:00Z"))))
    }

    @Test fun aFailureOlderThanEverythingLoadedGoesFirst() =
        assertEquals(listOf("x", "a", "b", "c"), ids(listOf(m("x", "2026-12-01T00:00:00Z")), setOf("x")))
}
