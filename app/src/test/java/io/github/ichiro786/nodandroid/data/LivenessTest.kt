package io.github.ichiro786.nodandroid.data

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LivenessTest {
    private fun live() = Liveness(graceMs = 4_000, freshMs = 60_000).apply { snapshot(0) }

    @Test fun graceIsBetweenThreeAndFiveSeconds() {
        assertTrue(LinkGraceMs in 3_000L..5_000L)
        assertEquals(60_000L, FreshSnapshotMs)
    }

    @Test fun firstStreamCloseWhileConnectedIsHeld() {
        assertEquals(4_000L, live().hold(10_000, connected = true, network = true))
    }

    @Test fun repeatedFailuresCountFromTheFirst() {
        val live = live()
        assertEquals(4_000L, live.hold(10_000, connected = true, network = true))
        assertEquals(2_500L, live.hold(11_500, connected = true, network = true))
        assertEquals(0L, live.hold(14_000, connected = true, network = true))
        assertEquals(0L, live.hold(20_000, connected = true, network = true))
    }

    /** Airplane mode for two seconds: the stream reopens inside the grace, so no banner ever shows. */
    @Test fun reopeningInsideTheGraceStartsOver() {
        val live = live()
        assertEquals(4_000L, live.hold(10_000, connected = true, network = true))
        live.reached()
        assertEquals(4_000L, live.hold(12_000, connected = true, network = true))
    }

    @Test fun aSnapshotEndsTheGrace() {
        val live = live()
        live.hold(10_000, connected = true, network = true)
        live.snapshot(13_000)
        assertEquals(4_000L, live.hold(30_000, connected = true, network = true))
    }

    @Test fun serverErrorsShowAtOnce() {
        assertEquals(0L, live().hold(10_000, connected = true, network = false))
    }

    @Test fun failuresBeforeConnectingShowAtOnce() {
        assertEquals(0L, live().hold(10_000, connected = false, network = true))
    }

    @Test fun backgroundTimeIsNotAFailure() {
        val live = live()
        live.hold(10_000, connected = true, network = true)
        live.paused()
        assertEquals(4_000L, live.hold(40_000, connected = true, network = true))
    }

    @Test fun snapshotsUnderAMinuteOldAreFresh() {
        val live = live()
        assertTrue(live.fresh(0))
        assertTrue(live.fresh(59_999))
        assertFalse(live.fresh(60_000))
        assertFalse(live.fresh(-1))
    }

    @Test fun nothingIsFreshBeforeOrAfterReset() {
        assertFalse(Liveness().fresh(0))
        val live = live()
        live.reset()
        assertFalse(live.fresh(1))
    }

    @Test fun networkFailuresAreTheOnesWithoutAStatus() {
        assertTrue(IOException("timeout").isNetworkFailure())
        assertTrue(HttpFailure(0).isNetworkFailure())
        assertFalse(IllegalStateException("invalid response").isNetworkFailure())
        assertFalse(HttpFailure(502).isNetworkFailure())
        assertFalse(HttpFailure(401).isNetworkFailure())
        assertFalse(HttpFailure(409).isNetworkFailure())
    }
}
