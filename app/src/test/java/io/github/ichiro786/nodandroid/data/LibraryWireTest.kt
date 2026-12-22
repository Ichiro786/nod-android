package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class LibraryWireTest {
    @Test fun restoredSignInIsTimeBoundAndCannotOpenAnUnsafeUrl() {
        val pair = requireNotNull(Pairing.create("https://nod.example", "A".repeat(43)))
        val saved = AppSignIn("Mail", "https://example.org/login?state=secret", null, expiresAt = 900_000L)
        val restored = wire.decodeFromString<AppSignIn>(wire.encodeToString(AppSignIn.serializer(), saved))
        assertTrue(restored.validFor(pair, 0L))
        assertFalse(restored.validFor(pair, -1L))
        assertFalse(restored.validFor(pair, 900_000L))
        assertFalse(restored.copy(url = "https://example.org/?t=${pair.token}").validFor(pair, 1L))
        assertFalse(restored.copy(url = "https://user:pw@example.org/").validFor(pair, 1L))
        assertFalse(restored.copy(url = "http://example.org/").validFor(pair, 1L))
        assertFalse(restored.copy(proposal = "../settings").validFor(pair, 1L))
        assertFalse(restored.toString().contains("secret"))
    }

    @Test fun disconnectDistinguishesLocalRemovalFromRevocationWithoutExposingHostErrors() {
        val result = wire.decodeFromString<AppDisconnect>(
            """{"ok":true,"revocation":"failed","warning":"raw provider error"}""",
        )
        assertTrue(result.needsRevocation)
        assertFalse(result.toString().contains("raw provider error"))
        assertTrue(result.copy(revocation = "unsupported").needsRevocation)
        assertTrue(result.copy(revocation = "unknown").needsRevocation)
        assertFalse(result.copy(revocation = "revoked").needsRevocation)
        assertFalse(wire.decodeFromString<AppDisconnect>("""{"ok":true}""").needsRevocation)
    }

    @Test fun setupStatusMatchesOnlyTheCurrentLink() {
        val hash = setupHash("https://example.com/")
        assertEquals("0f115db062b7c0dd030b16878c99dea5c354b49dc37b38eb8846179c7783e9d7", hash)
        val status = wire.decodeFromString<AppSetup>(
            """{"completed":["other"],"apps":[{"hash":"other","available":false},{"hash":"$hash","available":true,"pairingConfirmed":true}]}""",
        )
        assertEquals(SetupProgress.Confirming, status.progress(hash))
        assertEquals(SetupProgress.Complete, status.copy(completed = listOf(hash)).progress(hash))
        assertEquals(SetupProgress.Unavailable, status.progress("other-link"))
    }

    @Test fun discoveryLinksMustBelongToThePairedServer() {
        val id = "1503a815-e942-4fcd-9502-82d4daa1447f"
        val origin = "https://nod.example"
        assertEquals(id, discoveryId("/apps?connect=$id", origin))
        assertEquals(id, discoveryId("$origin/apps?connect=$id", origin))
        assertNull(discoveryId("https://other.example/apps?connect=$id", origin))
        assertNull(discoveryId("$origin/api/apps/discovery/$id", origin))
        assertNull(discoveryId("$origin/apps?connect=../channels", origin))
    }

    @Test fun accountCatalogKeepsDisconnectedAccountsAndMatchesCategories() {
        val catalog = listOf(NodIntegration("calendar", "Calendar", categories = listOf("Productivity")))
        val saved = listOf(NodIntegration("calendar", "Work calendar", status = "disconnected", connectionId = "saved"))
        val groups = integrationGroups(catalog, saved)
        assertEquals("Calendar", groups.single().service.name)
        assertEquals("saved", groups.single().accounts.single().connectionId)
        assertTrue(groups.single().matches("WORK", "Productivity", connectedOnly = true))
        assertFalse(groups.single().matches("WORK", "Travel", connectedOnly = true))
    }

    @Test fun aSavedAccountCanNeedReconnectEvenWhenTheProviderIsConnected() {
        val account = NodIntegration("gmail", "Gmail", status = "connected", reconnectRequired = true, canReconnect = true)
        assertFalse(account.connected)
        assertTrue(account.copy(reconnectRequired = false).connected)
        assertFalse(account.copy(reconnectRequired = false, disconnectPending = true).connected)
    }

    @Test fun unavailableCatalogEntriesAreHiddenAndCustomAccountsProvideATemplate() {
        val unavailable = NodIntegration("slack", "Slack")
        val mcp = NodIntegration("mcp-test", "Custom MCP", status = "connected", connectionId = "saved",
            accessPaths = listOf(IntegrationAccess("mcp")))
        val group = integrationGroups(emptyList(), listOf(unavailable, mcp)).single()
        assertEquals("saved", group.additionalAccountTemplate)
        assertTrue(group.canAddAccount)
    }

    @Test fun ownerCredentialsCannotBeUsedAsAnArtifactQueryOrConnectorInput() {
        val owner = "owner_" + "A".repeat(43)
        val pair = requireNotNull(Pairing.create("https://nod.example", owner))
        assertFalse(pair.safeInput("NODPAIR://v1?u=example&t=secret"))
        assertFalse(pair.safeInput("filename $owner"))
        assertTrue(pair.safeInput("Q4 report"))
    }

    @Test fun manualMcpReturnsAProposalRatherThanAnAuthorizationUrl() {
        val proposal = wire.decodeFromString<McpProposal>(
            """{"id":"1503a815-e942-4fcd-9502-82d4daa1447f","name":"My server"}""",
        )
        assertEquals("1503a815-e942-4fcd-9502-82d4daa1447f", proposal.id)
    }

    @Test fun artifactVersionsAttachTheFileIdAndKeepTheGroupIdForDeletion() {
        val page = wire.decodeFromString<ArtifactPage>(
            """{"artifacts":[{"id":"group","title":"Q4 report","type":"docs","version":2,"createdAt":"2026-12-15T00:00:00Z","artifact":{"id":"file","name":"report.pdf","mimeType":"application/pdf","size":500,"url":"/api/artifacts/file"}}],"next":"next"}""",
        )
        assertEquals("group", page.artifacts.single().id)
        assertEquals(Attachment("file", "report.pdf"), page.artifacts.single().artifact.attachment())
        assertEquals("next", page.next)
    }

    @Test fun cloudPayloadUsesStrictServerFieldsAndPreservesTheVerificationToken() {
        val payload = whatsappCloud("123", "44123456789", " token ", " secret ", "verify_1234567890", " ")
        assertEquals(
            wire.parseToJsonElement("""{"phoneNumberId":"123","allowedNumber":"44123456789","accessToken":"token","appSecret":"secret","verifyToken":"verify_1234567890","policyConfirmed":true}""").jsonObject,
            payload,
        )
    }

    @Test fun expiredQrAndAnotherChannelsLinkAreNeverOffered() {
        val link = ChannelLink(state = "awaiting_scan", qr = "qr", expiresAt = "2026-12-15T00:00:00Z")
        assertEquals("qr", link.activeQr(java.time.Instant.parse("2026-12-14T23:59:59Z")))
        assertNull(link.activeQr(java.time.Instant.parse("2026-12-15T00:00:00Z")))
        assertNull(channelPairingUrl("telegram", "https://wa.me/123?text=pair"))
        assertEquals("https://t.me/MyBot?start=pair", channelPairingUrl("telegram", "https://t.me/MyBot?start=pair"))
    }
}
