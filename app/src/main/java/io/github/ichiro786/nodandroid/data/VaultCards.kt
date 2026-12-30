package io.github.ichiro786.nodandroid.data

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** src/shared/contracts.ts VaultEntryDetails. It carries what the entry holds, never the password or card number. */
@Serializable internal data class VaultDetails(
    val kind: String, val id: String, val label: String, val origin: String? = null, val username: String? = null,
    val hasPassword: Boolean = false, val hasAuthenticator: Boolean = false, val cardholder: String? = null,
    val brand: String? = null, val last4: String? = null, val expiryMonth: Int? = null, val expiryYear: Int? = null,
    val updatedAt: String? = null, val identifierLabel: String? = null,
) {
    override fun toString() = "VaultDetails(kind=$kind, id=$id)"
}

/** Held only while it is on screen. It prints as nothing, so no log or crash report can carry it. */
internal class VaultSecret(val value: String) {
    override fun toString() = "VaultSecret"
}

internal enum class VaultWarning { Expired, ExpiresSoon, Old }

/** What the owner should know before relying on this entry, from the dates the host keeps. */
internal fun vaultWarning(kind: String, month: Int?, year: Int?, updatedAt: String?, now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault()): VaultWarning? {
    if (kind == "card") {
        val expires = runCatching { YearMonth.of(year!!, month!!) }.getOrNull() ?: return null
        val left = ChronoUnit.MONTHS.between(YearMonth.from(now.atZone(zone)), expires)
        return if (left < 0) VaultWarning.Expired else if (left <= 1) VaultWarning.ExpiresSoon else null
    }
    val changed = runCatching { Instant.parse(updatedAt) }.getOrNull() ?: return null
    return VaultWarning.Old.takeIf { ChronoUnit.DAYS.between(changed, now) >= 365 }
}

internal fun VaultWarning.words() = when (this) {
    VaultWarning.Expired -> "Expired. Replace it before the next payment."
    VaultWarning.ExpiresSoon -> "Expires soon. Have the new card ready."
    VaultWarning.Old -> "Not changed for over a year. Consider a new password."
}

/** 4242424242424242 reads as 4242 4242 4242 4242, and American Express as 4-6-5. */
internal fun groupedCard(number: String): String {
    val digits = number.filter(Char::isDigit)
    return if (digits.length == 15) "${digits.take(4)} ${digits.substring(4, 10)} ${digits.drop(10)}" else digits.chunked(4).joinToString(" ")
}

private fun String.luhn() = reversed().mapIndexed { i, c -> (c - '0').let { if (i % 2 == 1) (it * 2).let { d -> if (d > 9) d - 9 else d } else it } }.sum() % 10 == 0

/** src/server/vault.ts cardInput and cardUpdateInput. A blank [number] keeps the saved one, which only an existing card has. */
internal fun cardPayload(label: String, cardholder: String, number: String, expiry: String, existing: Boolean, now: YearMonth = YearMonth.now()): JsonObject? {
    val parts = Regex("(\\d{1,2})\\s*/\\s*(\\d{2}|\\d{4})").matchEntire(expiry.trim())?.groupValues ?: return null
    val year = parts[2].toInt().let { if (it < 100) 2000 + it else it }
    val expires = runCatching { YearMonth.of(year, parts[1].toInt()) }.getOrNull() ?: return null
    val digits = number.filterNot { it == ' ' || it == '-' }
    if (label.trim().length !in 1..100 || cardholder.trim().length !in 1..200 || expires < now || expires.year > now.year + 30) return null
    if (digits.isEmpty() && !existing) return null
    if (digits.isNotEmpty() && (digits.length !in 12..19 || !digits.all { it in '0'..'9' } || digits.toSet().size <= 1 || !digits.luhn())) return null
    return buildJsonObject {
        put("kind", "card"); put("label", label.trim()); put("cardholder", cardholder.trim())
        put("expiryMonth", expires.monthValue); put("expiryYear", expires.year)
        if (digits.isNotEmpty()) put("cardNumber", digits)
    }.takeIf { it.toString().toByteArray().size <= 16_384 }
}

/** src/server/vault.ts updateInput. The website of a saved login can't be changed, and blank secrets keep what is saved. */
internal fun loginUpdate(
    label: String,
    username: String,
    password: String,
    authenticator: String,
    clearAuthenticator: Boolean = false,
): JsonObject? {
    if (label.trim().length !in 1..100 || authenticator.length > 2048) return null
    if (!clearAuthenticator && authenticator.isNotBlank() && !isValidAuthenticatorKey(authenticator)) return null
    return buildJsonObject {
        put("kind", "login"); put("label", label.trim()); put("username", username)
        if (password.isNotEmpty()) put("password", password)
        if (clearAuthenticator) put("authenticatorKey", "")
        else if (authenticator.isNotBlank()) put("authenticatorKey", authenticator.trim())
    }.takeIf { it.toString().toByteArray().size <= 16_384 }
}
