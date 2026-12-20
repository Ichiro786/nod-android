package io.github.ichiro786.nodandroid.ui

import io.github.ichiro786.nodandroid.ui.screens.SettingsSection
import io.github.ichiro786.nodandroid.ui.screens.TrustSegment
import org.junit.Assert.*
import org.junit.Test

class NodLinkRouterTest {
    private val origin = "https://nod.example"
    private fun route(link: String, from: String? = origin) = NodLinkRouter.route(link, from)

    @Test fun chatBrowserOnlyReceivesValidatedAbsoluteLinks() {
        assertEquals("$origin/settings/models", NodLinkRouter.webUrl("/settings/models", origin))
        assertEquals("$origin/help", NodLinkRouter.webUrl("help", origin))
        assertEquals("https://example.com/page", NodLinkRouter.webUrl("https://example.com/page", origin))
        assertNull(NodLinkRouter.webUrl("file:///document", origin))
        assertNull(NodLinkRouter.webUrl("https://user@example.com", origin))
        assertNull(NodLinkRouter.webUrl("http://example.com", origin))
    }

    @Test fun changeModelLinkOpensModels() {
        assertEquals(NodLink.Models, route("/settings/models"))
        assertEquals(NodLink.Models, route("$origin/settings/models"))
        assertEquals(NodLink.Models, route("/settings/models/"))
        assertEquals(NodLink.Models, route("/Settings/Models?from=chat"))
    }

    @Test fun settingsPagesOpenTheirScreenOrSection() {
        assertEquals(NodLink.Trust(TrustSegment.Memory), route("/settings/memory"))
        assertEquals(NodLink.Trust(TrustSegment.Vault), route("/settings/vault"))
        assertEquals(NodLink.Trust(TrustSegment.Rules), route("/settings/approvals"))
        assertEquals(NodLink.Voice, route("/settings/voice"))
        assertEquals(NodLink.Skills, route("/settings/skills"))
        assertEquals(NodLink.Activity, route("/settings/usage"))
        assertEquals(NodLink.Settings(SettingsSection.Privacy), route("/settings/privacy"))
        assertEquals(NodLink.Settings(SettingsSection.Notifications), route("/settings/notifications"))
        assertEquals(NodLink.Settings(SettingsSection.Phone), route("/settings/appearance"))
        assertEquals(NodLink.Settings(), route("/settings"))
        assertEquals(NodLink.Settings(), route("/settings/something-new"))
    }

    @Test fun topLevelPagesOpenInApp() {
        val id = "1503a815-e942-4fcd-9502-82d4daa1447f"
        assertEquals(NodLink.Apps(), route("/apps"))
        assertEquals(NodLink.Apps(id), route("/apps?connect=$id"))
        assertEquals(NodLink.Apps(), route("/apps?connect=../channels"))
        assertEquals(NodLink.Apps(), route("/channels"))
        assertEquals(NodLink.Channel("telegram"), route("/channels/telegram"))
        assertEquals(NodLink.Tasks(), route("/tasks"))
        assertEquals(NodLink.Tasks(scheduled = true), route("/tasks/scheduled"))
        assertEquals(NodLink.Tasks(scheduled = true), route("/scheduled"))
        assertEquals(NodLink.Prepared(id), route("/prepared/$id"))
        assertEquals(NodLink.Activity, route("/usage"))
        assertEquals(NodLink.Trust(TrustSegment.Vault), route("/vault"))
        assertEquals(NodLink.Chat, route("/"))
    }

    @Test fun otherServerPagesOpenAbsoluteInCustomTab() {
        assertEquals(NodLink.Browser("$origin/help/getting-started"), route("/help/getting-started"))
        assertEquals(NodLink.Browser("$origin/prepared/not-an-id"), route("/prepared/not-an-id"))
        assertEquals(NodLink.Browser("$origin/help"), route("help"))
    }

    @Test fun externalHttpsOpensInCustomTab() {
        assertEquals(NodLink.Browser("https://example.com/a?b=c"), route("https://example.com/a?b=c"))
        // Another host with a Nod-looking path is still external.
        assertEquals(NodLink.Browser("https://other.example/settings/models"), route("https://other.example/settings/models"))
        assertEquals(NodLink.Browser("https://nod.example:8443/settings"), route("https://nod.example:8443/settings"))
    }

    @Test fun unsafeOrUnresolvableLinksAreDropped() {
        assertNull(route("/settings/models", from = null))
        assertNull(route("settings/models", from = null))
        assertNull(route("http://example.com"))
        assertNull(route("javascript:alert(1)"))
        assertNull(route("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(route("file:///etc/hosts"))
        assertNull(route("https://user:pass@example.com"))
        assertNull(route("https://exa mple.com"))
        assertNull(route("   "))
    }

    @Test fun everyBrowserTargetIsAbsolute() {
        listOf("/x", "x", "../x", "?q=1", "https://example.com", "/prepared/abc").forEach { link ->
            val target = route(link)
            if (target is NodLink.Browser) assertTrue(link, java.net.URI(target.url).isAbsolute)
        }
    }

    @Test fun settingsSectionsMatchSlugs() {
        assertEquals(SettingsSection.General, SettingsSection.forSlug("Timezone"))
        assertEquals(SettingsSection.Feedback, SettingsSection.forSlug("feedback"))
        assertNull(SettingsSection.forSlug("nothing"))
    }
}
