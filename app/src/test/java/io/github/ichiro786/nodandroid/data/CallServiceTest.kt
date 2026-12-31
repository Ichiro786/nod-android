package io.github.ichiro786.nodandroid.data

import android.app.Application
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Android kills the app if a foreground launch stops before promotion, or never promotes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CallServiceTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test fun endingBeforeTheServiceArrivesStillPromotesThenLeaves() {
        val lease = CallService.Lease({}, {}, { fail("Notifications are on") })
        lease.start(app)
        val launch: Intent = shadowOf(app).nextStartedService
        lease.stop(app)
        assertNull("Must not stop an unpromoted launch", shadowOf(app).nextStoppedService)
        val service = Robolectric.buildService(CallService::class.java, launch).create().startCommand(0, 1)
        val shadow = shadowOf(service.get())
        // Only reached after startForeground succeeds. Removing it clears the shadow's notification.
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test fun aPromotedCallStopsNormallyAndItsActionsNeedTheLiveLease() {
        var ended = 0
        val lease = CallService.Lease({}, { ended++ }, { fail("Notifications are on") })
        lease.start(app)
        val launch: Intent = shadowOf(app).nextStartedService
        val service = Robolectric.buildService(CallService::class.java, launch).create().startCommand(0, 1)
        service.get().onStartCommand(Intent(launch).setAction("end").putExtra("call", "stale"), 0, 2)
        assertEquals(0, ended)
        service.get().onStartCommand(Intent(launch).setAction("end"), 0, 3)
        assertEquals(1, ended)
        lease.stop(app)
        assertNotNull(shadowOf(app).nextStoppedService)
    }
}
