package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class NodSegmentsTest {
    @Test fun selectedSegmentIsAPillAndOthersKeepConnectedCorners() {
        assertEquals(28.dp to 28.dp, segmentCorners(1, 3, selected = true))
        assertEquals(28.dp to 7.dp, segmentCorners(0, 3, selected = false))
        assertEquals(7.dp to 7.dp, segmentCorners(1, 3, selected = false))
        assertEquals(7.dp to 28.dp, segmentCorners(2, 3, selected = false))
    }

    @Test fun singleSegmentIsRoundOnBothEnds() {
        assertEquals(28.dp to 28.dp, segmentCorners(0, 1, selected = false))
    }
}
