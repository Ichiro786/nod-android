package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class NodIntegration(
    val slug: String,
    val name: String,
    val status: String = "not_configured",
    val connectionId: String? = null,
    val accountId: String? = null,
    val accountName: String? = null,
    val accountEmail: String? = null,
    val logoUrl: String? = null,
    val categories: List<String> = emptyList(),
    val description: String? = null,
    val direct: Boolean = false,
    val savedLogin: Boolean = false,
    val canReconnect: Boolean = false,
    val reconnectRequired: Boolean = false,
    val canRename: Boolean = false,
    val disconnectPending: Boolean = false,
    val triggersEnabled: Boolean = false,
    val triggersActive: Boolean = false,
    val triggerStatus: String? = null,
    val supportsTriggers: Boolean = false,
    val checkedAt: String? = null,
    val browserUrl: String? = null,
    val accessPaths: List<IntegrationAccess> = emptyList(),
) {
    val connected get() = status == "connected" && !reconnectRequired && !disconnectPending

    fun iconPaths(): List<String> = listOfNotNull(
        catalogIconPath(slug, logoUrl),
        connectionIconPath(connectionId),
    ).distinct()

    fun triggerSummary(): String? = when (triggerStatus) {
        "active" -> "Live updates on"
        "pending" -> "Live updates starting"
        "unavailable" -> "Live updates unavailable"
        "disabled" -> if (supportsTriggers) "Live updates off" else null
        else -> if (triggersActive) "Live updates on" else if (supportsTriggers && !triggersEnabled) "Live updates off" else null
    }
}

@Serializable
internal data class IntegrationAccess(
    val kind: String,
    val id: String? = null,
    val endpoint: String? = null,
)

internal data class IntegrationGroup(
    val service: NodIntegration, val accounts: List<NodIntegration>, val inCatalog: Boolean,
) {
    val additionalAccountTemplate get() = accounts.firstOrNull { it.accessPaths.isNotEmpty() }?.connectionId
    val canAddAccount: Boolean
        get() = accounts.size < 10 &&
            !service.savedLogin &&
            service.browserUrl == null &&
            accounts.none { it.savedLogin || it.browserUrl != null } &&
            (inCatalog || additionalAccountTemplate != null ||
                (accounts.isEmpty() && service.status != "not_configured"))

    fun iconPaths(): List<String> = (
        listOfNotNull(catalogIconPath(service.slug, service.logoUrl)) +
            accounts.flatMap { listOfNotNull(catalogIconPath(it.slug, it.logoUrl)) } +
            listOfNotNull(connectionIconPath(service.connectionId)) +
            accounts.mapNotNull { connectionIconPath(it.connectionId) }
        ).distinct()

    fun matches(query: String, category: String?, connectedOnly: Boolean): Boolean {
        if (connectedOnly && accounts.isEmpty()) return false
        if (category != null && category !in service.categories) return false
        val terms = query.trim().split(Regex("\\s+"))
        val text = listOf(service.name, service.slug, service.description) + service.categories +
            accounts.flatMap { listOf(it.accountName, it.accountEmail, it.name) }
        return terms.all { term -> text.any { it?.contains(term, ignoreCase = true) == true } }
    }
}

private val safeCatalogSlug = Regex("[a-z0-9][a-z0-9_-]{0,79}")
private val safeCatalogIconUrl = Regex("^/api/apps/catalog/([a-z0-9][a-z0-9_-]{0,79})/icon$")
private val safeAppIconApiPath = Regex("^apps/(?:catalog/[a-z0-9][a-z0-9_-]{0,79}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12})/icon$")

internal fun catalogIconPath(slug: String, logoUrl: String? = null): String? {
    val matched = logoUrl?.let { safeCatalogIconUrl.matchEntire(it)?.groupValues?.get(1) } ?: return null
    if (matched != slug && matched != slug.removeSuffix("_mcp")) return null
    return "apps/catalog/$matched/icon"
}

internal fun connectionIconPath(connectionId: String?): String? =
    connectionId?.takeIf { wireUuid.matches(it) }?.let { "apps/$it/icon" }

internal fun isSafeAppIconPath(path: String): Boolean = safeAppIconApiPath.matches(path)

internal fun integrationGroups(catalog: List<NodIntegration>, saved: List<NodIntegration>): List<IntegrationGroup> {
    val accounts = saved.filter { it.connectionId != null }.groupBy { it.slug }
    val listed = catalog.mapTo(HashSet()) { it.slug }
    return (catalog + saved).distinctBy { it.slug }
        .map { IntegrationGroup(it, accounts[it.slug].orEmpty(), it.slug in listed) }
        .filter { it.accounts.isNotEmpty() || it.inCatalog || it.service.status != "not_configured" }
        .sortedBy { it.accounts.isEmpty() }
}

internal val wireUuid = Regex("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")

internal fun discoveryId(value: String, origin: String): String? = runCatching {
    val base = URI(origin)
    val url = base.resolve(value.trim())
    require(url.scheme == base.scheme && url.host.equals(base.host, true) && url.port == base.port &&
        url.userInfo == null && url.path == "/apps" && url.fragment == null)
    url.query?.split('&')?.singleOrNull()?.takeIf { it.startsWith("connect=") }
        ?.removePrefix("connect=")?.takeIf(wireUuid::matches)
}.getOrNull()

internal fun httpsAddress(value: String): URI? = runCatching {
    URI(value).takeIf { it.scheme == "https" && it.host != null && it.userInfo == null }
}.getOrNull()

internal fun setupHash(url: String): String =
    MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal enum class SetupProgress { Waiting, Confirming, Complete, Unavailable }

@Serializable
internal data class AppSetup(val completed: List<String> = emptyList(), val apps: List<AppSetupLink> = emptyList()) {
    fun progress(hash: String): SetupProgress {
        if (hash in completed) return SetupProgress.Complete
        val link = apps.find { it.hash == hash }
        return when {
            link == null || link.available == false || link.error != null -> SetupProgress.Unavailable
            link.pairingConfirmed -> SetupProgress.Confirming
            else -> SetupProgress.Waiting
        }
    }
}

@Serializable
internal data class AppSetupLink(
    val hash: String,
    val slug: String? = null,
    val name: String? = null,
    val logoUrl: String? = null,
    val available: Boolean? = null,
    val pairingConfirmed: Boolean = false,
    val error: String? = null,
)

@Serializable internal data class AppLaunch(val attempt: String? = null, val url: String? = null, val ok: Boolean = false)
@Serializable internal data class McpProposal(val id: String)

// Discovered connections may remove the grant locally even if provider revocation fails.
@Serializable
internal data class AppDisconnect(val ok: Boolean, val revocation: String? = null) {
    val needsRevocation get() = revocation != null && revocation != "revoked"
}

internal const val maxSetupAge = 15 * 60_000L // discovered_connection_proposals.expires_at

@Serializable
internal data class AppSignIn(
    val name: String, val url: String, val proposal: String?,
    val expiresAt: Long,
    val opened: Boolean = false,
) {
    fun validFor(pair: Pairing, now: Long = System.currentTimeMillis()) =
        expiresAt - now in 1L..maxSetupAge && url.length <= 16_000 && httpsAddress(url) != null &&
            pair.safeInput(url) && pair.safeInput(name) && (proposal == null || wireUuid.matches(proposal))

    override fun toString() = "AppSignIn(opened=$opened)"
}

@Serializable
internal data class Discovery(
    val oauthError: String? = null,
    val name: String,
    val service: String? = null,
    val catalogApp: Boolean = false,
    val hints: Map<String, String> = emptyMap(),
    val paths: List<DiscoveryPath> = emptyList(),
    val needsAddress: Boolean = false,
    val localAddress: String? = null,
    val setupUrl: String? = null,
    val setupText: String? = null,
    val callbackUrl: String? = null,
    val authorizationUrl: String? = null,
    val oauthStatus: String? = null,
    val attempt: String? = null,
    val credentialLabels: Map<String, String> = emptyMap(),
)

@Serializable
internal data class DiscoverySource(
    val npm: String? = null,
    val pypi: String? = null,
    val url: String? = null,
    val sha256: String? = null,
)

@Serializable
internal data class DiscoveryPath(
    val kind: String,
    val auth: String,
    val endpoint: String? = null,
    val command: String? = null,
    val env: List<String> = emptyList(),
    val clientIdRequired: Boolean = false,
    val scope: String? = null,
    val testPath: String? = null,
    val testMethod: String? = null,
    val apiKeyHeader: String? = null,
    val testArgv: List<String> = emptyList(),
    val source: DiscoverySource? = null,
) {
    fun readCheckUrl(): String? {
        val base = endpoint?.let(::httpsAddress) ?: return null
        val path = testPath?.trimStart('/')?.takeIf { it.isNotEmpty() } ?: return null
        val baseHref = if (base.toString().endsWith("/")) base else runCatching { URI("$base/") }.getOrNull() ?: return null
        return runCatching { baseHref.resolve(path).toString() }.getOrNull()?.takeIf { httpsAddress(it) != null }
    }
}

internal fun mcpProposalPayload(name: String, endpoint: String, auth: String, clientIdRequired: Boolean) = buildJsonObject {
    put("name", name.trim())
    put("endpoint", endpoint.trim())
    put("auth", auth)
    if (auth == "oauth" && clientIdRequired) put("clientIdRequired", true)
}

@Serializable
internal data class ChannelsStatus(
    val channels: List<ChannelLiveStatus> = emptyList(),
    val error: String? = null,
    val inbox: List<ChannelQueueCount> = emptyList(),
    val deliveries: List<ChannelQueueCount> = emptyList(),
) {
    fun channel(provider: String): ChannelLiveStatus? = channels.find { it.provider == provider }
}

@Serializable
internal data class ChannelLiveStatus(
    val provider: String,
    val status: String = "disabled",
    val missing: List<String> = emptyList(),
    val available: Boolean? = null,
    val error: String? = null,
    val ownerLinked: Boolean = false,
    val lastMessageAt: String? = null,
)

@Serializable
internal data class ChannelQueueCount(val state: String, val count: Int = 0)

internal fun channelQueueSummary(counts: List<ChannelQueueCount>): String? {
    val active = counts.filter { it.count > 0 && it.state != "sent" && it.state != "submitted" }
    if (active.isEmpty()) return null
    return active.joinToString(" · ") { "${it.count} ${it.state.replace('_', ' ')}" }
}

@Serializable
internal data class ChannelSettings(val ready: Boolean = false, val channels: List<ChannelSummary> = emptyList())

@Serializable
internal data class ChannelSummary(
    val provider: String,
    val enabled: Boolean = false,
    val managed: Boolean = false,
    val accountName: String? = null,
    val accountHandle: String? = null,
    val mode: String? = null,
    val connectionState: String? = null,
    val webhookStatus: String? = null,
    val webhookUrl: String? = null,
    val pairedUser: String? = null,
    val pairedUsername: String? = null,
    val allowedUserId: String? = null,
    val pairingExpiresAt: String? = null,
) {
    val needsDelivery: Boolean
        get() = enabled && (webhookStatus == "registration_pending" ||
            (mode == "webhook" && webhookStatus != "registered"))

    val needsPairing: Boolean
        get() = enabled && ((provider == "telegram" && allowedUserId == null) ||
            (mode == "linked" && connectionState != "connected"))

    val isRetrying: Boolean
        get() = mode == "linked" && (connectionState == "connecting" || connectionState == "disconnected")

    fun statusWith(live: ChannelLiveStatus?): String = when {
        managed -> "Managed on server"
        !enabled && live?.status != "configured" -> "Set up"
        isRetrying -> "Connecting"
        connectionState == "awaiting_scan" -> "Needs setup"
        live?.available == false -> "Connection failed"
        needsDelivery -> if (webhookStatus == "manual_setup") "Webhook setup" else "Needs setup"
        needsPairing -> "Finish setup"
        live != null && live.status != "configured" -> "Needs setup"
        provider == "telegram" && allowedUserId != null -> "Connected"
        connectionState == "connected" -> "Linked"
        else -> "Connected"
    }

    val status: String
        get() = when {
            managed -> "Managed on server"
            !enabled -> "Set up"
            provider == "telegram" && allowedUserId != null && webhookStatus != "registration_pending" -> "Connected"
            connectionState == "connected" -> "Linked"
            webhookStatus == "manual_setup" -> "Webhook setup"
            else -> "Finish setup"
        }
}

@Serializable internal data class ChannelResult(val channel: ChannelSummary, val pairingUrl: String? = null)

@Serializable
internal data class ChannelLink(
    val state: String,
    val pairingId: String? = null,
    val qr: String? = null,
    val expiresAt: String? = null,
    val rescan: Boolean = false,
    val linkedAt: String? = null,
    val accountHandle: String? = null,
    val accountName: String? = null,
    val error: String? = null,
) {
    val canRestart: Boolean get() = state in setOf("failed", "expired", "logged_out", "disconnected")

    fun activeQr(now: Instant): String? = qr?.takeIf {
        state == "awaiting_scan" && runCatching { Instant.parse(expiresAt).isAfter(now) }.getOrDefault(false)
    }
}

internal fun channelPairingUrl(provider: String, value: String?): String? =
    value?.takeIf { url ->
        val host = if (provider == "telegram") "t.me" else "wa.me"
        httpsAddress(url)?.let { it.host == host && it.port in listOf(-1, 443) } == true
    }

private val telegramHandleRegex = Regex("^@[A-Za-z0-9_]{1,64}$")
private val telegramStartCodeRegex = Regex("^[A-Za-z0-9_-]{32}$")
private val whatsappDigitsRegex = Regex("^\\d{7,15}$")

internal fun telegramBotUrl(handle: String?): String? =
    handle?.takeIf { telegramHandleRegex.matches(it) }?.let { "https://t.me/${it.drop(1)}" }

internal fun telegramPairingCommand(pairingUrl: String?, accountHandle: String?): String? {
    val handle = accountHandle?.takeIf { telegramHandleRegex.matches(it) }?.drop(1) ?: return null
    val uri = pairingUrl?.let(::httpsAddress) ?: return null
    if (!uri.host.equals("t.me", ignoreCase = true) || uri.port !in listOf(-1, 443) || uri.rawFragment != null) return null
    if (!uri.rawPath.equals("/$handle", ignoreCase = true)) return null
    val param = uri.rawQuery?.split('&')?.singleOrNull()?.takeIf { it.startsWith("start=") } ?: return null
    val code = param.removePrefix("start=")
    return code.takeIf { telegramStartCodeRegex.matches(it) }?.let { "/start $it" }
}

internal fun whatsappChatUrl(accountHandle: String?): String? {
    val digits = accountHandle?.trim()?.removePrefix("+") ?: return null
    return digits.takeIf { whatsappDigitsRegex.matches(it) }?.let { "https://wa.me/$it" }
}

internal fun collapseNewlines(value: String): String =
    value.replace(Regex("[\\r\\n]+"), " ").trim()

internal fun telegramSetupPayload(botToken: String, webhookUrl: String = "") = buildJsonObject {
    put("botToken", collapseNewlines(botToken).trim())
    val hook = webhookUrl.trim()
    if (hook.isNotEmpty()) put("webhookUrl", hook)
}

internal fun whatsappLinkedPayload() = buildJsonObject {
    put("mode", "linked")
    put("policyConfirmed", true)
}

internal fun whatsappCloud(
    phoneId: String, number: String, access: String, secret: String, verification: String, webhook: String,
) = buildJsonObject {
    put("phoneNumberId", phoneId.trim())
    put("allowedNumber", number.trim())
    put("accessToken", access.trim())
    put("appSecret", secret.trim())
    put("verifyToken", verification.trim())
    put("policyConfirmed", true)
    if (webhook.isNotBlank()) put("webhookUrl", webhook.trim())
}

@Serializable internal data class ArtifactPage(val artifacts: List<ArtifactEntry>, val next: String? = null)
@Serializable internal data class ArtifactVersions(val versions: List<ArtifactVersion>)
@Serializable
internal data class ArtifactEntry(
    val id: String, val title: String, val type: String, val version: Int, val createdAt: String, val artifact: ArtifactFile,
)
@Serializable
internal data class ArtifactVersion(val version: Int, val createdAt: String, val artifact: ArtifactFile)
@Serializable
internal data class ArtifactGroup(val id: String, val version: Int)
@Serializable
internal data class ArtifactFile(
    val id: String, val name: String, val mimeType: String, val size: Long,
    val version: ArtifactGroup? = null,
) {
    fun attachment() = Attachment(id, name)
    val mime get() = mimeType.substringBefore(';').trim().lowercase()
    val extension get() = name.substringAfterLast('.', "").lowercase()
    val markdown get() = extension in setOf("md", "markdown", "mdown") || mime in setOf("text/markdown", "text/x-markdown")
}

internal fun artifactLinkId(value: String, origin: String): String? = runCatching {
    val base = URI("$origin/")
    val url = base.resolve(value.trim())
    require(url.scheme == base.scheme && url.host.equals(base.host, true) && url.port == base.port &&
        url.userInfo == null && url.rawPath.startsWith("/api/artifacts/"))
    url.rawPath.removePrefix("/api/artifacts/").takeIf(wireUuid::matches)
}.getOrNull()
