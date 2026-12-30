package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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

    @Test fun channelsStatusDecodesLiveErrorsQueuesAndUpdatesLabel() {
        val status = wire.decodeFromString<ChannelsStatus>(
            """{"channels":[{"provider":"telegram","status":"configured","missing":[],"available":false,"error":"Token revoked","ownerLinked":true,"lastMessageAt":"2026-12-29T10:00:00Z"},{"provider":"whatsapp","status":"setup_required","missing":["WHATSAPP_ALLOWED_NUMBER"],"ownerLinked":false,"lastMessageAt":null}],"error":"Polling paused","inbox":[{"state":"submitted","count":4},{"state":"pending","count":2}],"deliveries":[{"state":"sent","count":9},{"state":"uncertain","count":1}]}""",
        )
        val tg = requireNotNull(status.channel("telegram"))
        val wa = requireNotNull(status.channel("whatsapp"))
        assertEquals("Token revoked", tg.error)
        assertEquals(false, tg.available)
        assertEquals(listOf("WHATSAPP_ALLOWED_NUMBER"), wa.missing)
        assertEquals("2 pending", channelQueueSummary(status.inbox))
        assertEquals("1 uncertain", channelQueueSummary(status.deliveries))
        assertNull(channelQueueSummary(listOf(ChannelQueueCount("sent", 3), ChannelQueueCount("submitted", 1))))

        val tgSetup = ChannelSummary("telegram", enabled = true, allowedUserId = "123")
        assertEquals("Connection failed", tgSetup.statusWith(tg))
        assertEquals("Connected", tgSetup.statusWith(tg.copy(available = true, error = null)))
        assertEquals("Connecting", ChannelSummary("whatsapp", enabled = true, mode = "linked", connectionState = "disconnected").statusWith(wa))
        assertEquals("Needs setup", ChannelSummary("whatsapp", enabled = true, mode = "linked", connectionState = "awaiting_scan").statusWith(wa))
        assertEquals("Managed on server", ChannelSummary("telegram", enabled = true, managed = true).statusWith(tg))
    }

    @Test fun channelSummaryAndLinkDecodeAllHostFields() {
        val summary = wire.decodeFromString<ChannelSummary>(
            """{"provider":"telegram","enabled":true,"accountHandle":"@nod_test_bot","pairedUser":"Owner","pairedUsername":"owner_handle","webhookStatus":"registration_pending","mode":"webhook"}""",
        )
        assertEquals("owner_handle", summary.pairedUsername)
        assertTrue(summary.needsDelivery)
        assertTrue(summary.needsPairing)

        val link = wire.decodeFromString<ChannelLink>(
            """{"state":"awaiting_scan","pairingId":"1503a815-e942-4fcd-9502-82d4daa1447f","rescan":true,"linkedAt":"2026-12-29T00:00:00Z","accountHandle":"+15551234567","accountName":"Test Phone","error":"Scan again"}""",
        )
        assertTrue(link.rescan)
        assertEquals("+15551234567", link.accountHandle)
        assertEquals("Test Phone", link.accountName)
        assertEquals("Scan again", link.error)
        assertFalse(link.canRestart)
        assertTrue(link.copy(state = "expired").canRestart)
    }

    @Test fun telegramAndWhatsappHelpersValidateStrictOriginsAndCommands() {
        assertEquals("https://t.me/My_Bot", telegramBotUrl("@My_Bot"))
        assertNull(telegramBotUrl("My_Bot"))
        assertNull(telegramBotUrl("@bad-handle"))

        val code = "A".repeat(32)
        assertEquals("/start $code", telegramPairingCommand("https://t.me/My_Bot?start=$code", "@My_Bot"))
        assertNull(telegramPairingCommand("https://t.me/Other_Bot?start=$code", "@My_Bot"))
        assertNull(telegramPairingCommand("https://evil.example/My_Bot?start=$code", "@My_Bot"))
        assertNull(telegramPairingCommand("https://t.me/My_Bot?start=$code&extra=1", "@My_Bot"))
        assertNull(telegramPairingCommand("https://t.me/My_Bot?start=short", "@My_Bot"))
        assertNull(telegramPairingCommand("https://t.me/My_Bot?start=$code#frag", "@My_Bot"))

        assertEquals("https://wa.me/15551234567", whatsappChatUrl("+15551234567"))
        assertNull(whatsappChatUrl("+123"))
        assertNull(whatsappChatUrl("123-456-7890"))

        assertEquals("123:ABC", collapseNewlines("123:ABC\r\n"))
        assertEquals(
            wire.parseToJsonElement("""{"botToken":"123:ABC token","webhookUrl":"https://nod.example/api/webhooks/telegram"}""").jsonObject,
            telegramSetupPayload("123:ABC\ntoken", " https://nod.example/api/webhooks/telegram "),
        )
        assertEquals(
            wire.parseToJsonElement("""{"botToken":"123:ABC"}""").jsonObject,
            telegramSetupPayload("123:ABC", "   "),
        )
        assertEquals(
            wire.parseToJsonElement("""{"mode":"linked","policyConfirmed":true}""").jsonObject,
            whatsappLinkedPayload(),
        )
    }

    @Test fun appIconPathsStaySameOriginAndRejectTraversalOrExternalUrls() {
        val connId = "1503a815-e942-4fcd-9502-82d4daa1447f"
        assertEquals("apps/catalog/n8n/icon", catalogIconPath("n8n", "/api/apps/catalog/n8n/icon"))
        assertNull(catalogIconPath("n8n", null))
        assertNull(catalogIconPath("n8n", "https://cdn.example.com/n8n.png"))
        assertNull(catalogIconPath("n8n", "/api/apps/catalog/../secrets/icon"))
        assertNull(catalogIconPath("n8n", "/api/apps/catalog/n8n/icon?x=1"))
        assertEquals("apps/$connId/icon", connectionIconPath(connId))
        assertNull(connectionIconPath("../other"))
        assertTrue(isSafeAppIconPath("apps/catalog/n8n/icon"))
        assertTrue(isSafeAppIconPath("apps/$connId/icon"))
        assertFalse(isSafeAppIconPath("apps/catalog/../n8n/icon"))
        assertFalse(isSafeAppIconPath("https://nod.example/api/apps/$connId/icon"))

        val integration = NodIntegration(
            slug = "custom_app",
            name = "Custom",
            connectionId = connId,
            logoUrl = "/api/apps/catalog/custom_app/icon",
        )
        assertEquals(listOf("apps/catalog/custom_app/icon", "apps/$connId/icon"), integration.iconPaths())
        assertEquals(listOf("apps/$connId/icon"), integration.copy(logoUrl = "https://tracker.example/pixel.png").iconPaths())
    }

    @Test fun discoverySchemaDecodesHintsSourceAndReadCheckUrl() {
        val discovery = wire.decodeFromString<Discovery>(
            """{"name":"My App","service":"myapp","catalogApp":true,"hints":{"clientId":"From portal"},"paths":[{"kind":"http","auth":"oauth","endpoint":"https://api.example.com/v1","testPath":"/me","testMethod":"GET","source":{"npm":"@scope/pkg@1.0.0","sha256":"deadbeef"}}]}""",
        )
        assertEquals("myapp", discovery.service)
        assertTrue(discovery.catalogApp)
        assertEquals("From portal", discovery.hints["clientId"])
        val path = discovery.paths.single()
        assertEquals("https://api.example.com/v1/me", path.readCheckUrl())
        assertNull(path.copy(endpoint = "http://api.example.com/v1").readCheckUrl())
        assertNull(path.copy(endpoint = "https://user:pass@api.example.com/v1").readCheckUrl())
        assertEquals("@scope/pkg@1.0.0", path.source?.npm)
    }

    @Test fun savedLoginAndBrowserAccountsCannotAddAnotherAccountAndMcpPayloadIsStrict() {
        val browser = NodIntegration("browser-example", "Example", status = "connected", connectionId = "saved", savedLogin = true)
        val group = IntegrationGroup(browser, listOf(browser), inCatalog = true)
        assertFalse(group.canAddAccount)

        assertEquals(
            wire.parseToJsonElement("""{"name":"Server","endpoint":"https://mcp.example/mcp","auth":"oauth","clientIdRequired":true}""").jsonObject,
            mcpProposalPayload(" Server ", " https://mcp.example/mcp ", "oauth", clientIdRequired = true),
        )
        assertEquals(
            wire.parseToJsonElement("""{"name":"Server","endpoint":"https://mcp.example/mcp","auth":"bearer"}""").jsonObject,
            mcpProposalPayload("Server", "https://mcp.example/mcp", "bearer", clientIdRequired = true),
        )
    }

    @Test fun nodApiAppIconEnforcesAllowlistMimeAndByteBounds() {
        val pair = requireNotNull(Pairing.create("https://nod.example", "B".repeat(43)))
        val seen = mutableListOf<String>()
        val api = NodApi(pair, Interceptor { chain ->
            val req = chain.request()
            seen += "${req.url.encodedPath}|${req.header("Authorization")}"
            val (code, mime, body) = when (req.url.encodedPath) {
                "/api/apps/catalog/svg_app/icon" -> Triple(200, "image/svg+xml", "<svg/>".toByteArray())
                "/api/apps/catalog/big_app/icon" -> Triple(200, "image/png", ByteArray(256 * 1024 + 10))
                else -> Triple(404, "application/json", "{}".toByteArray())
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(body.toResponseBody(mime.toMediaType()))
                .build()
        })
        runBlocking {
            assertNull(api.appIcon("apps/catalog/svg_app/icon"))
            assertNull(api.appIcon("apps/catalog/big_app/icon"))
            assertNull(api.appIcon("apps/catalog/missing_app/icon"))
            val rejected = runCatching { api.appIcon("apps/catalog/../secret/icon") }.exceptionOrNull()
            assertTrue(rejected is IllegalArgumentException)
        }
        assertEquals(
            listOf(
                "/api/apps/catalog/svg_app/icon|Bearer ${pair.token}",
                "/api/apps/catalog/big_app/icon|Bearer ${pair.token}",
                "/api/apps/catalog/missing_app/icon|Bearer ${pair.token}",
            ),
            seen,
        )
    }
}
