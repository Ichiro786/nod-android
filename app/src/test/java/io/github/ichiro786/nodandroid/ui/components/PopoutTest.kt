package io.github.ichiro786.nodandroid.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class PopoutTest {
    @Test fun aMessageStaysInPlaceWhenThereIsRoom() =
        assertEquals(800, popoutTop(own = 800, peek = 200, above = 150, below = 700, top = 100, bottom = 2200))

    @Test fun itMovesOnlyAsFarAsTheReactionsAndMenuNeed() {
        assertEquals("below the reactions", 250, popoutTop(120, 200, 150, 700, 100, 2200))
        assertEquals("above the menu", 1300, popoutTop(2000, 200, 150, 700, 100, 2200))
        assertEquals("never above the reactions when nothing fits", 250, popoutTop(900, 900, 150, 1400, 100, 2200))
    }

    @Test fun aLongMessageShowsThePartUnderTheFinger() {
        assertEquals(0, peekStart(finger = 50, height = 300, peek = 400))
        assertEquals(700, peekStart(finger = 900, height = 3000, peek = 400))
        assertEquals(0, peekStart(finger = 10, height = 3000, peek = 400))
        assertEquals(2600, peekStart(finger = 2990, height = 3000, peek = 400))
    }
}
