package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class AgentSheetMorphTest {
    @Test fun closeLandsOnMarkNotDisc() {
        assertEquals(.893f, markScale(0f), .0002f)
        val widths = (100 downTo -10).map { SheetAvatar.value * markScale(it / 100f) }
        assertEquals(56f, widths.first(), .001f)
        assertEquals(50f, widths.last(), .001f)
        assertTrue(widths.zipWithNext().all { (a, b) -> b <= a })
        val disc = Rect(100f, 10f, 170f, 80f)
        assertEquals(disc, morphRect(disc, Rect(0f, 0f, 300f, 500f), -.1f))
    }

    @Test fun previewStaysBetweenClosedAndOpen() {
        assertEquals(1f, sheetPreview(0f), 0f)
        assertEquals(.7f, sheetPreview(1f), .001f)
        assertTrue(markScale(sheetPreview(1f)) < markScale(sheetPreview(0f)))
        assertTrue(markScale(sheetPreview(1f)) > markScale(0f))
    }

    @Test fun staleCompletionCannotDismissReopenedSheet() {
        val state = AgentSheetState()
        repeat(10) {
            state.show()
            state.close()
            state.show(AgentTab.Work)
            state.gone()
            assertTrue(state.visible)
            assertFalse(state.closing)
            assertEquals(AgentTab.Work, state.tab)
            state.close()
            state.gone()
            assertFalse(state.visible)
            assertFalse(state.closing)
        }
    }
}
