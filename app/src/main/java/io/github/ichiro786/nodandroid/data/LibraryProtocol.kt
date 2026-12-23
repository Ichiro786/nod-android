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
    val accountName: String? = null,
    val accountEmail: String? = null,
    val categories: List<String> = emptyList(),
    val description: String? = null,
    val canReconnect: Boolean = false,
    val reconnectRequired: Boolean = false,
    val canRename: Boolean = false,
    val disconnectPending: Boolean = false,
    val accessPaths: List<IntegrationAccess> = emptyList(),
    val logoUrl: String? = null,
) {
    // Host integrations.ts exposes two icon routes. Do not request third-party catalog URLs.
    fun iconPath(): String? {
        val segment = Regex("[a-zA-Z0-9_-]{1,128}")
        return when {
            segment.matches(slug) && logoUrl == "/api/apps/catalog/$slug/icon" -> logoUrl
            connectionId != null && segment.matches(connectionId) && logoUrl == "/api/apps/$connectionId/icon" -> logoUrl
            else -> null
        }
    }

    fun accountLabel(index: Int) = accountName?.trim()?.takeIf {
        it.isNotBlank() && '@' !in it && "://" !in it
    } ?: "$name · Account ${index + 1}"

    val connected get() = status == "connected" && !reconnectRequired && !disconnectPending
}

@Serializable internal data class IntegrationAccess(val kind: String)

internal data class IntegrationGroup(
    val service: NodIntegration, val accounts: List<NodIntegration>, val inCatalog: Boolean,
) {
    val additionalAccountTemplate get() = accounts.firstOrNull { it.accessPaths.isNotEmpty() }?.connectionId
    val canAddAccount: Boolean
        get() = accounts.size < 10 && (inCatalog || additionalAccountTemplate != null ||
            (accounts.isEmpty() && service.status != "not_configured"))
    fun matches(query: String, category: String?, connectedOnly: Boolean): Boolean {
        if (connectedOnly && accounts.isEmpty()) return false
        if (category != null && category !in service.categories) return false
        val terms = query.trim().split(Regex("\\s+"))
        val text = listOf(service.name, service.slug, service.description) + service.categories +
            accounts.flatMap { listOf(it.accountName, it.accountEmail, it.name) }
        return terms.all { term -> text.any { it?.contains(term, ignoreCase = true) == true } }
    }
}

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
    val hash: String, val available: Boolean? = null, val pairingConfirmed: Boolean = false, val error: String? = null,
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
internal data class DiscoveryPath(
    val kind: String, val auth: String, val endpoint: String? = null, val command: String? = null,
    val env: List<String> = emptyList(), val clientIdRequired: Boolean = false, val scope: String? = null,
)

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
    val allowedUserId: String? = null,
    val pairingExpiresAt: String? = null,
) {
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
    val state: String, val pairingId: String? = null, val qr: String? = null, val expiresAt: String? = null,
) {
    fun activeQr(now: Instant): String? = qr?.takeIf {
        state == "awaiting_scan" && runCatching { Instant.parse(expiresAt).isAfter(now) }.getOrDefault(false)
    }
}

internal fun channelPairingUrl(provider: String, value: String?): String? =
    value?.takeIf { url ->
        val host = if (provider == "telegram") "t.me" else "wa.me"
        httpsAddress(url)?.let { it.host == host && it.port in listOf(-1, 443) } == true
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
