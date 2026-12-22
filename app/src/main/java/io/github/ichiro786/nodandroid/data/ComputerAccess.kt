package io.github.ichiro786.nodandroid.data

import java.net.URI
import kotlinx.serialization.Serializable

// nod-v0.11.2 src/server/{computer-use,chrome-browser}.ts status() responses.
@Serializable
internal data class ComputerAccess(
    val available: Boolean,
    val platform: String,
    val enabled: Boolean,
    val keptOut: List<String>,
    val permissions: Permissions,
) {
    @Serializable
    data class Permissions(val accessibility: String, val screen: String, val ready: Boolean, val sandboxed: Boolean)

    fun canRequest(which: String) = available && enabled && platform == "darwin" && when (which) {
        "accessibility" -> permissions.accessibility
        "screen" -> permissions.screen
        else -> null
    } in setOf("denied", "unknown")
}

@Serializable
internal data class ChromeAccess(
    val available: Boolean,
    val enabled: Boolean,
    val allowAllSites: Boolean,
    val chromeInstalled: Boolean,
    val connected: Boolean,
    val activeTab: Tab?,
    val bridgeError: String? = null,
    val allowedHosts: List<String>,
    val onceHosts: List<String>,
) {
    @Serializable
    data class Tab(val host: String? = null)
}

// Ask for a domain, never send pasted URLs, query strings or credentials.
// Nod also checks public addresses and DNS resolution before navigation.
internal fun Pairing.chromeDomain(input: String): String? {
    if (!safeInput(input)) return null
    val host = input.trim().lowercase()
    if (host.length !in 3..253 || '.' !in host || !safeInput(host) ||
        listOf(".localhost", ".local", ".internal", ".home.arpa", ".lan").any { host.endsWith(it) } ||
        host.split('.').any { it.length !in 1..63 } || host.substringAfterLast('.').first() !in 'a'..'z'
    ) return null
    return host.takeIf { runCatching { URI("https://$host").host }.getOrNull() == host }
}
