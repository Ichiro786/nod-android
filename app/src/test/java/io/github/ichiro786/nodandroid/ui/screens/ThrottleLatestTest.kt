package io.github.ichiro786.nodandroid.ui.screens

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThrottleLatestTest {
    @Test fun aBurstOfDeltasRendersAtMostTwiceAndEndsOnTheNewest() = runBlocking {
        val shown = flow { for (i in 1..200) emit("x".repeat(i)) }.throttleLatest(StreamRenderMs).toList()
        assertTrue("rendered ${shown.size} times", shown.size <= 2)
        assertEquals(200, shown.last().length)
    }

    @Test fun spacedValuesAllArrive() = runBlocking {
        val shown = flow {
            emit("a")
            delay(250)
            emit("ab")
            delay(250)
            emit("abc")
        }.throttleLatest(50).toList()
        assertEquals(listOf("a", "ab", "abc"), shown)
    }

    @Test fun theLastValueIsNeverDropped() = runBlocking {
        val shown = flow {
            emit(1)
            emit(2)
            delay(10)
            emit(3)
        }.throttleLatest(100).toList()
        assertEquals(3, shown.last())
        // Values only move forward: nothing repeats or arrives out of order.
        assertEquals(shown.sorted().distinct(), shown)
    }

    @Test fun renderPeriodCoalescesTwoNetworkFrames() {
        assertEquals(32L, StreamRenderMs)
    }

    @Test fun frameRevealNeverRewindsOrSplitsASurrogate() {
        val target = "a🌿 in bloom"
        var shown = "a"
        repeat(12) {
            val next = revealNext(shown, target)
            assertTrue(next.startsWith(shown))
            assertTrue(target.startsWith(next))
            assertTrue(!next.last().isHighSurrogate())
            shown = next
        }
        assertEquals(target, shown)
        assertEquals("x🌿", revealNext("x", "x🌿"))
        assertEquals("revised", revealNext("old", "revised"))
        assertEquals("x".repeat(300), revealNext("", "x".repeat(300)))
    }
}
