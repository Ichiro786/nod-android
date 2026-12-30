package io.github.ichiro786.nodandroid.data

import java.io.DataInputStream
import java.io.IOException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.*
import org.junit.Test

class HandoffTest {
    private val turnId = "00000000-0000-4000-8000-000000000088"
    private val msgId = "00000000-0000-4000-8000-000000000099"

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

    @Test fun parsesFrameAckPrivacyOriginRevisionAndCursor() {
        val visible = parseFrameAck("""{"ok":true,"origin":"https://example.com","revision":12,"privacy":"visible","cursor":{"x":0.2,"y":0.8,"visible":true}}""")!!
        assertEquals("https://example.com", visible.origin)
        assertFalse(visible.originMalformed)
        assertEquals(12L, visible.revision)
        assertEquals(BrowserPrivacy.Visible, visible.privacy)
        assertEquals(BrowserCursor(0.2, 0.8, visible = true), visible.cursor)

        val priv = parseFrameAck("""{"ok":true,"origin":"https://example.com","revision":13,"privacy":"private","cursor":{"x":0.2,"y":0.8,"visible":true}}""")!!
        assertEquals(BrowserPrivacy.Private, priv.privacy)
        assertNull(priv.cursor)

        val badOrigin = parseFrameAck("""{"ok":true,"origin":"https://example.com/pay?secret=1","revision":14}""")!!
        assertNull(badOrigin.origin)
        assertTrue(badOrigin.originMalformed)

        val badCursor = parseFrameAck("""{"ok":true,"origin":"https://example.com","revision":-5,"cursor":{"x":2.0,"y":0.1}}""")!!
        assertNull(badCursor.revision)
        assertNull(badCursor.cursor)
        assertNull(parseFrameAck("not-json"))
    }

    @Test fun inputAndNavigateRequestsKeepLegacyStrictAndEnforceV1Preconditions() {
        val legacy = browserInputRequest(turnId, listOf(browserKey("Enter")), controlV1 = false, expectedOrigin = null, expectedRevision = null, handoffMessageId = null)
        assertFalse("expectedOrigin" in legacy)
        assertFalse("expectedRevision" in legacy)
        assertFalse("handoffMessageId" in legacy)

        val v1 = browserInputRequest(turnId, listOf(browserKey("Enter")), controlV1 = true, expectedOrigin = "https://example.com", expectedRevision = 42L, handoffMessageId = msgId)
        assertEquals("https://example.com", v1.text("expectedOrigin"))
        assertEquals(42L, (v1["expectedRevision"] as JsonPrimitive).longOrNull)
        assertEquals(msgId, v1.text("handoffMessageId"))

        assertThrows(IllegalArgumentException::class.java) {
            browserInputRequest(turnId, listOf(browserKey("Enter")), controlV1 = true, expectedOrigin = "https://example.com/path?x=1", expectedRevision = 42L, handoffMessageId = msgId)
        }
        assertThrows(IllegalArgumentException::class.java) {
            browserInputRequest(turnId, listOf(browserKey("Enter")), controlV1 = true, expectedOrigin = "https://example.com", expectedRevision = null, handoffMessageId = msgId)
        }
        assertThrows(IllegalArgumentException::class.java) {
            browserInputRequest(turnId, listOf(browserKey("Enter")), controlV1 = true, expectedOrigin = "https://example.com", expectedRevision = 42L, handoffMessageId = null)
        }

        val navLegacy = browserNavigateRequest(turnId, "reload", controlV1 = false, expectedOrigin = null, expectedRevision = null, handoffMessageId = null)
        assertFalse("expectedOrigin" in navLegacy)
        val navV1 = browserNavigateRequest(turnId, "back", controlV1 = true, expectedOrigin = "https://example.com", expectedRevision = 42L, handoffMessageId = msgId)
        assertEquals("back", navV1.text("action"))
        assertEquals("https://example.com", navV1.text("expectedOrigin"))
        assertEquals(42L, (navV1["expectedRevision"] as JsonPrimitive).longOrNull)
        assertEquals(msgId, navV1.text("handoffMessageId"))
        assertThrows(IllegalArgumentException::class.java) {
            browserNavigateRequest(turnId, "forward", controlV1 = false, expectedOrigin = null, expectedRevision = null, handoffMessageId = null)
        }
    }
}
