package io.github.ichiro786.nodandroid.ui

import io.github.ichiro786.nodandroid.data.discoveryId
import io.github.ichiro786.nodandroid.data.wireUuid
import io.github.ichiro786.nodandroid.ui.screens.SettingsSection
import io.github.ichiro786.nodandroid.ui.screens.TrustSegment
import java.net.URI

/** Where a link in a Nod reply should go: an in-app screen, or a Custom Tab for a full https address. */
internal sealed interface NodLink {
    data object Chat : NodLink
    data object Models : NodLink
    data class Settings(val section: SettingsSection? = null) : NodLink
    data class Trust(val segment: TrustSegment) : NodLink
    data object Skills : NodLink
    data object Voice : NodLink
    data object Artifacts : NodLink
    data class Apps(val proposal: String? = null) : NodLink
    data class Channel(val provider: String) : NodLink
    data class Tasks(val scheduled: Boolean = false) : NodLink
    data class Prepared(val id: String) : NodLink
    data object Activity : NodLink
    /** Always an absolute URL: never hand a relative one to the system. */
    data class Browser(val url: String) : NodLink
}

internal object NodLinkRouter {
    private val channelProviders = setOf("telegram", "whatsapp")

    /**
     * Resolves [raw] (often relative, such as `/settings/models`) against the paired [origin].
     * Returns null for anything that must not be opened: unparsable, relative with no origin,
     * non-web schemes, credentials in the URL, or plain-http addresses on other hosts.
     */
    fun webUrl(raw: String, origin: String?): String? = runCatching {
        val text = raw.trim()
        if (text.isEmpty()) return@runCatching null
        // A base with an empty path resolves "help" to "https://hosthelp" in java.net.URI; give it a root path.
        val base = origin?.let { URI(it.trimEnd('/') + "/") }
        val url = (base?.resolve(text) ?: URI(text)).normalize()
        val scheme = url.scheme?.lowercase()
        if (!url.isAbsolute || url.isOpaque || url.host.isNullOrEmpty() || url.rawUserInfo != null) return@runCatching null
        if (scheme == "https" || (scheme == "http" && base != null && sameOrigin(url, base))) url.toString() else null
    }.getOrNull()

    fun route(raw: String, origin: String?): NodLink? {
        val target = webUrl(raw, origin) ?: return null
        val url = URI(target)
        if (origin != null && sameOrigin(url, URI(origin))) {
            inApp(url, raw.trim(), origin)?.let { return it }
        }
        return NodLink.Browser(target)
    }

    private fun sameOrigin(url: URI, base: URI) =
        url.scheme.equals(base.scheme, true) && url.host.equals(base.host, true) && url.effectivePort() == base.effectivePort()

    private fun URI.effectivePort() = if (port != -1) port else if (scheme.equals("http", true)) 80 else 443

    private fun inApp(url: URI, raw: String, origin: String): NodLink? {
        val parts = url.path.orEmpty().lowercase().split('/').filter { it.isNotEmpty() }
        val first = parts.firstOrNull() ?: return NodLink.Chat
        val second = parts.getOrNull(1)
        return when (first) {
            "chat" -> NodLink.Chat.takeIf { parts.size == 1 }
            "settings" -> settings(second)
            "models" -> NodLink.Models
            "memory" -> NodLink.Trust(TrustSegment.Memory)
            "vault" -> NodLink.Trust(TrustSegment.Vault)
            "rules", "trust" -> NodLink.Trust(if (first == "rules") TrustSegment.Rules else TrustSegment.Memory)
            "skills" -> NodLink.Skills
            "artifacts", "files" -> NodLink.Artifacts
            "apps" -> NodLink.Apps(discoveryId(raw, origin))
            "channels" -> second?.takeIf { it in channelProviders }?.let(NodLink::Channel) ?: NodLink.Apps()
            "tasks" -> NodLink.Tasks(scheduled = second == "scheduled" || second == "schedules")
            "scheduled", "schedules" -> NodLink.Tasks(scheduled = true)
            // Original casing matters for the id; only a well-formed id opens in the app.
            "prepared" -> url.path.split('/').getOrNull(2)?.takeIf { parts.size == 2 && wireUuid.matches(it) }
                ?.let(NodLink::Prepared)
            "usage", "activity", "spending" -> NodLink.Activity
            else -> null
        }
    }

    private fun settings(section: String?): NodLink = when (section) {
        null -> NodLink.Settings()
        "models", "model", "providers" -> NodLink.Models
        "memory" -> NodLink.Trust(TrustSegment.Memory)
        "vault" -> NodLink.Trust(TrustSegment.Vault)
        "rules", "approvals", "trust" -> NodLink.Trust(TrustSegment.Rules)
        "skills" -> NodLink.Skills
        "voice", "audio", "speech" -> NodLink.Voice
        "apps", "integrations", "connections", "channels" -> NodLink.Apps()
        "artifacts", "files" -> NodLink.Artifacts
        "usage", "spending", "billing", "activity" -> NodLink.Activity
        else -> NodLink.Settings(SettingsSection.forSlug(section))
    }
}
