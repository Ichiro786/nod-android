package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class IntegrationIdentityTest {
    @Test fun onlyScopedHostIconsCanReceiveAuthenticatedRequests() {
        val service = NodIntegration("calendar", "Calendar", connectionId = "account-1")
        val catalog = "/api/apps/catalog/calendar/icon"
        val account = "/api/apps/account-1/icon"
        for (path in listOf(catalog, account)) assertEquals(path, service.copy(logoUrl = path).iconPath())
        for (path in listOf("https://example.invalid$catalog", "/api/apps/other/icon",
            "/api/apps/../icon", "$account?extra", "//example.invalid/image", null)) {
            assertNull(service.copy(logoUrl = path).iconPath())
        }
    }

    @Test fun labelsAvoidAddressesAndPreserveAccountOrder() {
        val app = NodIntegration("calendar", "Calendar", accountName = "test@example.invalid")
        assertEquals("Calendar · Account 2", app.accountLabel(1))
        assertEquals("Office", app.copy(accountName = "Office").accountLabel(1))
    }

    @Test fun ordinaryProseDoesNotTurnIntoAnError() {
        assertNull(Message("m", "assistant", "I couldn't finish reading before lunch.").issue)
    }
}
