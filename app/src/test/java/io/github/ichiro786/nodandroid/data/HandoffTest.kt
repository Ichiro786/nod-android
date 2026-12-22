package io.github.ichiro786.nodandroid.data

import java.io.DataInputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class HandoffTest {
    @Test fun tapsAreOrderedAndWithinImageBounds() {
        assertEquals(2, browserTap(1f, 0f).size)
        assertThrows(IllegalArgumentException::class.java) { browserTap(Float.NaN, 0f) }
    }
    @Test fun nudgesAndFragmentedFrames() {
        val stream = DataInputStream(byteArrayOf(0,0,0,0, 0,0,0,2, 3,4, 0,0,0,1, 9).inputStream())
        assertArrayEquals(byteArrayOf(3,4), stream.nextBrowserImage())
        assertArrayEquals(byteArrayOf(9), stream.nextBrowserImage())
    }

    @Test fun rejectsOversizeAndTruncatedFramesBeforeDisplay() {
        for (data in listOf(byteArrayOf(-1,-1,-1,-1), byteArrayOf(0,0,0,2,1), byteArrayOf(1,0,0,0))) {
            assertThrows(IOException::class.java) { DataInputStream(data.inputStream()).nextBrowserImage() }
        }
    }
}
