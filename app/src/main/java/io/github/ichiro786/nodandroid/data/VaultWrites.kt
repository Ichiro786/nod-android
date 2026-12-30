package io.github.ichiro786.nodandroid.data

import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

// src/server/vault.ts loginInput and importLogins. Never infer a website from message text.
internal fun loginPayload(
    label: String,
    site: String,
    username: String,
    password: String,
    authenticatorKey: String = "",
): JsonObject? {
    val url = runCatching { URI(site.trim()) }.getOrNull() ?: return null
    val host = url.host ?: return null
    if (url.scheme != "https" || !host.contains('.') || host.endsWith('.') || url.userInfo != null ||
        url.rawPath !in listOf("", "/") || url.rawQuery != null || url.fragment != null ||
        url.rawAuthority.endsWith(':') || (url.port != -1 && url.port !in 1..65535) ||
        label.trim().length !in 1..100 || site.length > 2048 || password.isEmpty()) return null
    val trimmedKey = authenticatorKey.trim()
    if (trimmedKey.isNotEmpty() && !isValidAuthenticatorKey(trimmedKey)) return null
    return buildJsonObject {
        put("label", label.trim())
        put("origin", "https://${url.rawAuthority}")
        put("username", username)
        put("password", password)
        if (trimmedKey.isNotEmpty()) put("authenticatorKey", trimmedKey)
    }.takeIf { it.toString().toByteArray().size <= 16_384 }
}

private val requiredLoginImportKeys = setOf("label", "origin", "username", "password")
private val allowedLoginImportKeys = requiredLoginImportKeys + "authenticatorKey"

internal fun loginImport(raw: String): JsonObject? {
    if (raw.length > 5_000_000) return null
    val source = runCatching { wire.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val rows = source["logins"] as? JsonArray ?: return null
    if (rows.isEmpty() || source.size != 1) return null
    val logins = rows.map {
        val row = it as? JsonObject ?: return null
        if (!row.keys.containsAll(requiredLoginImportKeys) || !allowedLoginImportKeys.containsAll(row.keys)) return null
        val key = if ("authenticatorKey" in row) row.text("authenticatorKey") ?: return null else ""
        loginPayload(
            row.text("label") ?: return null,
            row.text("origin") ?: return null,
            row.text("username") ?: return null,
            row.text("password") ?: return null,
            key,
        ) ?: return null
    }
    return buildJsonObject { put("logins", JsonArray(logins)) }.takeIf { it.toString().toByteArray().size <= 5_000_000 }
}

@Serializable internal data class VaultImportResult(
    val imported: Int,
    val existing: Int,
    val skipped: Int,
    val authenticatorKeys: Int = 0,
)
@Serializable internal data class PaymentDetails(val origin: String, val amount: String, val card: String, val destinations: List<String> = emptyList())
