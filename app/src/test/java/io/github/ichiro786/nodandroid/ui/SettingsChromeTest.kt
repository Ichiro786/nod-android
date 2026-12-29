package io.github.ichiro786.nodandroid.ui

import io.github.ichiro786.nodandroid.ui.screens.TrustSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsChromeTest {
    @Test fun pushedPagesTitleTheSettingsHeader() {
        assertEquals("Settings", settingsChromeTitle(apps = false, trustPage = null, usage = false, notifications = false))
        assertEquals("Apps and channels", settingsChromeTitle(apps = true, trustPage = null, usage = false, notifications = false))
        assertEquals("Memory", settingsChromeTitle(apps = false, trustPage = TrustSegment.Memory, usage = false, notifications = false))
        assertEquals("Vault", settingsChromeTitle(apps = false, trustPage = TrustSegment.Vault, usage = false, notifications = false))
        assertEquals("Approval rules", settingsChromeTitle(apps = false, trustPage = TrustSegment.Rules, usage = false, notifications = false))
        assertEquals("All activity", settingsChromeTitle(apps = false, trustPage = null, usage = true, notifications = false))
        assertEquals("Notifications", settingsChromeTitle(apps = false, trustPage = null, usage = false, notifications = true))
    }

    @Test fun trustPageRouteArgumentRoundTrips() {
        TrustSegment.entries.forEach { assertEquals(it, trustSegment(NodRoute.TrustPage(it.name).segment)) }
        assertNull(trustSegment("Nope"))
        assertNull(trustSegment(null))
    }
}
