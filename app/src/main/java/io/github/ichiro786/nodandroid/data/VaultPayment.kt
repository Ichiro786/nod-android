package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.util.Currency
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.text.NumberFormat
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

private val base32Alphabet = Regex("^[A-Z2-7]+$")
private val base32ValidRemainders = setOf(0, 2, 4, 5, 7)
private val validTotpAlgorithms = setOf("SHA1", "SHA256", "SHA512")
private val validTotpDigits = setOf(6, 7, 8)
private val securityCodePattern = Regex("^\\d{3,4}$")

internal const val MaxVaultIconBytes = 256L * 1024L
internal const val MaxVaultIconDimension = 1024
internal val allowedVaultIconMimeTypes = setOf(
    "image/png",
    "image/jpeg",
    "image/webp",
    "image/gif",
    "image/bmp",
    "image/x-icon",
    "image/vnd.microsoft.icon",
)

private fun normalizeBase32(raw: String): String? {
    val secret = raw.replace(Regex("[\\s-]"), "").trimEnd('=').uppercase()
    if (secret.length !in 16..256) return null
    if (secret.length % 8 !in base32ValidRemainders) return null
    if (!base32Alphabet.matches(secret)) return null
    return secret
}

internal fun isValidAuthenticatorKey(raw: String): Boolean {
    val text = raw.trim()
    if (text.isEmpty() || text.length > 2048) return false
    if (!text.startsWith("otpauth://", ignoreCase = true)) {
        return normalizeBase32(text) != null
    }
    val uri = runCatching { URI(text) }.getOrNull() ?: return false
    if (!uri.scheme.equals("otpauth", ignoreCase = true)) return false
    if (!uri.host.equals("totp", ignoreCase = true)) return false
    val params = uri.rawQuery.orEmpty().split('&')
        .filter { it.isNotEmpty() }
        .associate { part ->
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            java.net.URLDecoder.decode(key, "UTF-8") to java.net.URLDecoder.decode(value, "UTF-8")
        }
    val secret = normalizeBase32(params["secret"].orEmpty()) ?: return false
    val algorithm = (params["algorithm"] ?: "SHA1").uppercase()
    val digits = (params["digits"] ?: "6").toIntOrNull() ?: return false
    val period = (params["period"] ?: "30").toIntOrNull() ?: return false
    return secret.isNotEmpty() &&
        algorithm in validTotpAlgorithms &&
        digits in validTotpDigits &&
        period in 1..300
}

internal fun isValidSecurityCode(raw: String): Boolean = securityCodePattern.matches(raw)

internal fun isValidPaymentOrigin(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty() || trimmed.length > 2048) return false
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
    val host = uri.host ?: return false
    val authority = uri.rawAuthority ?: return false
    return uri.scheme.equals("https", ignoreCase = true) &&
        host.isNotBlank() &&
        uri.rawUserInfo == null &&
        uri.rawPath in listOf("", "/") &&
        uri.rawQuery == null &&
        uri.rawFragment == null &&
        !authority.endsWith(':') &&
        (uri.port == -1 || uri.port in 1..65535)
}

internal fun isValidDestinationOrigin(value: String): Boolean {
    return isValidPaymentOrigin(value)
}

internal fun PaymentDetails.isSafeForApproval(): Boolean =
    isValidPaymentOrigin(origin) &&
        amount.isNotBlank() &&
        card.isNotBlank() &&
        destinations.all(::isValidDestinationOrigin)

@Serializable internal data class PaymentStatusResponse(
    val status: String,
    val notEntered: Boolean = false,
)

internal class PaymentSnapshot(
    val id: String,
    val turnId: String,
    val botId: String? = null,
    val origin: String,
    val amount: String,
    val card: String,
    val destinations: Set<String>,
) {
    fun matches(details: PaymentDetails): Boolean =
        origin == details.origin &&
            amount == details.amount &&
            card == details.card &&
            destinations == details.destinations.toSet()

    fun crossOriginDestinations(): List<String> =
        destinations.filter { it != origin }.sorted()

    override fun toString() = "PaymentSnapshot(id=$id)"

    companion object {
        fun from(request: Verification, details: PaymentDetails): PaymentSnapshot? {
            val id = request.id?.takeIf(wireUuid::matches) ?: return null
            if (request.kind != "payment" || !wireUuid.matches(request.turnId)) return null
            if (!details.isSafeForApproval()) return null
            return PaymentSnapshot(
                id = id,
                turnId = request.turnId,
                botId = request.botId,
                origin = details.origin,
                amount = details.amount,
                card = details.card,
                destinations = details.destinations.toSet(),
            )
        }
    }
}

internal fun paymentCodePayload(secret: VaultSecret): JsonObject? {
    if (!isValidSecurityCode(secret.value)) return null
    return buildJsonObject { put("code", secret.value) }
}

internal sealed interface PaymentSubmitResult {
    data object Submitted : PaymentSubmitResult
    data class Changed(val message: String) : PaymentSubmitResult
    data class NotEntered(val message: String) : PaymentSubmitResult
    data class Rejected(val message: String) : PaymentSubmitResult
    data class Uncertain(val message: String) : PaymentSubmitResult
}

internal fun scrubPaymentError(raw: String?, token: String, code: String?): String? {
    if (raw.isNullOrBlank()) return null
    var cleaned = if (token.length >= 4) raw.replace(token, "[redacted]") else raw
    if (!code.isNullOrEmpty() && isValidSecurityCode(code)) {
        cleaned = cleaned.replace(Regex("(?<!\\d)${Regex.escape(code)}(?!\\d)"), "[redacted]")
    }
    return cleaned.replace(Regex("\\s+"), " ").trim().take(300).takeIf { it.isNotEmpty() }
}

private fun vaultHttpClient(
    pair: Pairing,
    connectSeconds: Long,
    readSeconds: Long,
    transport: Interceptor? = null,
): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(connectSeconds, TimeUnit.SECONDS)
    .readTimeout(readSeconds, TimeUnit.SECONDS)
    .followRedirects(false)
    .retryOnConnectionFailure(false)
    .addInterceptor { chain ->
        val request = chain.request().newBuilder()
            .removeHeader("Origin")
            .header("Authorization", "Bearer ${pair.token}")
            .header("Cache-Control", "no-store")
            .build()
        chain.proceed(request)
    }.apply { transport?.let(::addInterceptor) }.build()

internal fun vaultIconClient(pair: Pairing, transport: Interceptor? = null): OkHttpClient =
    vaultHttpClient(pair, connectSeconds = 10, readSeconds = 10, transport = transport)

internal suspend fun fetchVaultIconBytes(
    client: OkHttpClient,
    pair: Pairing,
    id: String,
): ByteArray? = withContext(Dispatchers.IO) {
    if (!wireUuid.matches(id)) return@withContext null
    val request = Request.Builder()
        .url("${pair.origin}/api/vault/$id/icon")
        .get()
        .build()
    runCatching {
        client.newCall(request).execute().use { response ->
            if (response.code != 200) return@use null
            val mime = response.body?.contentType()?.let { "${it.type}/${it.subtype}".lowercase() }
                ?: return@use null
            if (mime !in allowedVaultIconMimeTypes) return@use null
            val body = response.body ?: return@use null
            val source = body.source()
            if (source.request(MaxVaultIconBytes + 1)) return@use null
            source.readByteArray().takeIf { it.isNotEmpty() }
        }
    }.getOrNull()
}

internal class PaymentClient(
    private val pair: Pairing,
    transport: Interceptor? = null,
) {
    private val client = vaultHttpClient(pair, connectSeconds = 15, readSeconds = 45, transport = transport)

    suspend fun liveRequest(id: String): Verification? = withContext(Dispatchers.IO) {
        if (!wireUuid.matches(id)) return@withContext null
        val snapshot = getJson<Snapshot>("state")
        snapshot.verificationRequests.firstOrNull { it.id == id && it.kind == "payment" }
    }

    suspend fun status(id: String): PaymentStatusResponse = withContext(Dispatchers.IO) {
        require(wireUuid.matches(id))
        getJson("payment-requests/$id/status")
    }

    suspend fun details(id: String): PaymentDetails = withContext(Dispatchers.IO) {
        require(wireUuid.matches(id))
        getJson<PaymentDetails>("payment-requests/$id").also {
            if (!it.isSafeForApproval()) throw HttpFailure(409, "This payment request has an invalid origin or destination.")
        }
    }

    suspend fun verifyAndSubmit(confirmed: PaymentSnapshot, secret: VaultSecret): PaymentSubmitResult =
        withContext(Dispatchers.IO) {
            if (!wireUuid.matches(confirmed.id) || !wireUuid.matches(confirmed.turnId)) {
                return@withContext PaymentSubmitResult.Rejected("This payment request identifier is invalid.")
            }
            val payload = paymentCodePayload(secret)
                ?: return@withContext PaymentSubmitResult.Rejected("Enter the 3 or 4 digit security code.")
            val live = try {
                liveRequest(confirmed.id)
            } catch (_: Exception) {
                return@withContext PaymentSubmitResult.Changed("Couldn’t confirm this payment is still active. Nothing was sent.")
            }
            if (live == null || live.turnId != confirmed.turnId || live.botId != confirmed.botId || live.kind != "payment") {
                return@withContext PaymentSubmitResult.Changed("This payment request is no longer active. Nothing was sent.")
            }
            val freshStatus = try {
                status(confirmed.id)
            } catch (_: Exception) {
                return@withContext PaymentSubmitResult.Changed("Couldn’t check payment status. Nothing was sent.")
            }
            if (freshStatus.status != "pending" || freshStatus.notEntered) {
                return@withContext PaymentSubmitResult.Changed("This payment request is no longer pending. Nothing was sent.")
            }
            val freshDetails = try {
                details(confirmed.id)
            } catch (_: Exception) {
                return@withContext PaymentSubmitResult.Changed("Couldn’t verify the latest payment details. Nothing was sent.")
            }
            if (!confirmed.matches(freshDetails)) {
                return@withContext PaymentSubmitResult.Changed("Payment details changed before submission. Nothing was sent. Review the updated request.")
            }
            ensureActive()
            val request = Request.Builder()
                .url("${pair.origin}/api/payment-requests/${confirmed.id}")
                .post(object : RequestBody() {
                    override fun isOneShot() = true
                    override fun contentType() = "application/json".toMediaType()
                    override fun writeTo(sink: okio.BufferedSink) { sink.writeUtf8(payload.toString()) }
                })
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    if (response.isSuccessful) {
                        val confirmedEntry = response.peekBody(1024).string().let { wire.decodeFromString<JsonObject>(it) }
                        if (confirmedEntry["ok"] == JsonPrimitive(true)) return@withContext PaymentSubmitResult.Submitted
                        return@withContext PaymentSubmitResult.Uncertain("No confirmation. Check the shop before trying again.")
                    }
                    val errorText = readErrorMessage(response, secret.value)
                    if (code == 400 || code == 409) {
                        val message = errorText
                            ?: "This payment request is no longer open. Check the order before trying again."
                        if (message.contains("stopped before entry", ignoreCase = true)) {
                            PaymentSubmitResult.NotEntered(message)
                        } else {
                            PaymentSubmitResult.Rejected(message)
                        }
                    } else if (code == 401 || code == 403) {
                        PaymentSubmitResult.Rejected("Authorization failed. Check your pairing and payment status before trying again.")
                    } else {
                        PaymentSubmitResult.Uncertain(
                            errorText ?: "The payment result isn’t confirmed. The card may have reached the shop. Check the order before trying again.",
                        )
                    }
                }
            } catch (_: Exception) {
                PaymentSubmitResult.Uncertain(
                    "The payment result isn’t confirmed. The card may have reached the shop. Check the order before trying again.",
                )
            }
        }

    private inline fun <reified T> getJson(path: String): T {
        val request = Request.Builder().url("${pair.origin}/api/$path").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val message = readErrorMessage(response, code = null)
                throw HttpFailure(response.code, message)
            }
            val body = response.body ?: throw java.io.IOException("Empty response.")
            val text = body.string()
            val cleaned = if (pair.token.length >= 4) text.replace(pair.token, "[redacted]") else text
            return wire.decodeFromString(cleaned)
        }
    }

    private fun readErrorMessage(response: okhttp3.Response, code: String?): String? {
        val contentType = response.body?.contentType()?.subtype
        if (contentType != "json") return null
        val raw = runCatching { response.peekBody(16L * 1024L).string() }.getOrNull() ?: return null
        val parsed = runCatching { wire.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        val message = parsed.text("error") ?: parsed.text("message") ?: return null
        return scrubPaymentError(message, pair.token, code)
    }
}

@Serializable internal data class VaultActivityWeek(
    val signIns: Int = 0,
    val payments: Int = 0,
    val held: Int = 0,
)

@Serializable internal data class VaultActivityItem(
    val id: String,
    val at: String,
    val action: String,
    val origin: String = "",
    val itemId: String? = null,
    val itemKind: String? = null,
    val amount: VaultAmount? = null,
    val task: String = "",
    val reason: String = "",
    val because: LedgerReason? = null,
) {
    val filter: ActivityFilter get() = when (action) {
        "card" -> ActivityFilter.Cards
        "sign_in", "session", "code" -> ActivityFilter.SignIns
        else -> ActivityFilter.All
    }

    fun matchesEntry(entry: VaultStatus): Boolean {
        if (itemId != null) return itemId == entry.id
        if (entry.kind == "card") return filter == ActivityFilter.Cards
        return filter == ActivityFilter.SignIns &&
            origin.vaultSite().let { it.isNotEmpty() && it == (entry.origin?.ifBlank { null } ?: entry.label).vaultSite() }
    }

    fun toVaultUse(): VaultUse = VaultUse(
        id = id,
        at = at,
        action = action,
        origin = origin,
        task = task,
        reason = reason,
        itemKind = itemKind,
        amount = amount,
        because = because,
    )

    fun title(): String {
        val label = when (action) {
            "card" -> "Card used"
            "sign_in" -> "Signed in to"
            "session" -> "Used a saved session"
            "code" -> "Used a code"
            "held" -> "Held for review"
            "asked" -> "Asked for permission"
            "permission" -> "Permission changed"
            "reveal" -> "Revealed"
            "uncertain" -> "Result unknown"
            else -> "Vault activity"
        }
        val cleanOrigin = origin.takeUnless { it == "nod:vault" }.orEmpty()
        return when {
            cleanOrigin.isBlank() -> label.removeSuffix(" to")
            action == "sign_in" -> "$label $cleanOrigin"
            action == "card" -> "$label at $cleanOrigin"
            else -> "$label · $cleanOrigin"
        }
    }

    fun money(): String? = amount?.let { value ->
        runCatching {
            val currency = Currency.getInstance(value.currency.uppercase())
            val digits = currency.defaultFractionDigits.coerceAtLeast(0)
            NumberFormat.getCurrencyInstance().apply {
                this.currency = currency
                minimumFractionDigits = digits
                maximumFractionDigits = digits
            }.format(BigDecimal.valueOf(value.minor, digits))
        }.getOrNull()
    }

    fun reasonText(): String = when (because?.kind) {
        "approved" -> "You approved it"
        "scheduleApproval" -> "You approved this schedule"
        "message" -> if (because.whole) "You asked for it" else because.text ?: "Your message"
        "rule", "standing", "schedule" -> because.text ?: because.kind.replace('_', ' ').replaceFirstChar { it.uppercase() }
        else -> when (reason) {
            "asked" -> "Matched your request"
            "schedule" -> "Part of a schedule"
            "always" -> "Always allowed"
            "allowed" -> "Approved for this task"
            "revoked" -> "Access removed"
            "entered" -> "Entered by you"
            "picked" -> "Chosen by you"
            "mailbox" -> "From a mail check"
            "readonly" -> "Read-only access"
            "background" -> "Background task"
            "injection" -> "Blocked suspicious page text"
            "unrequested" -> "Not requested"
            "rule" -> "Matched your rule"
            "check_failed" -> "The check failed"
            "answer_rejected" -> "The check gave no usable answer"
            "payment" -> "Payment approval"
            "code_typed" -> "Security code entered"
            "said_yes" -> "You approved it"
            "owner" -> "Requested by you"
            else -> reason.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
    }
}

@Serializable internal data class VaultActivityPage(
    val week: VaultActivityWeek = VaultActivityWeek(),
    val entries: List<VaultActivityItem> = emptyList(),
    val next: LedgerCursor? = null,
)

internal fun vaultActivityPath(
    cursor: LedgerCursor? = null,
    origin: String? = null,
    item: String? = null,
): String {
    val cleanOrigin = origin?.takeIf { it.isNotBlank() }?.also { require(isValidPaymentOrigin(it)) }
    val cleanItem = item?.takeIf { it.isNotBlank() }?.let { UUID.fromString(it).toString() }
    return "https://localhost/".toHttpUrl().newBuilder()
        .addPathSegments("vault/activity")
        .apply {
            cursor?.let {
                require(it.at.isNotBlank())
                addQueryParameter("at", it.at)
                addQueryParameter("id", UUID.fromString(it.id).toString())
            }
            cleanOrigin?.let { addQueryParameter("origin", it) }
            cleanItem?.let { addQueryParameter("item", it) }
        }.build().let { url ->
            url.encodedPath.removePrefix("/") + (url.encodedQuery?.let { "?$it" } ?: "")
        }
}

internal data class VaultActivityPager(
    val week: VaultActivityWeek = VaultActivityWeek(),
    val entries: List<VaultActivityItem> = emptyList(),
    val next: LedgerCursor? = null,
) {
    fun append(page: VaultActivityPage, requestedCursor: LedgerCursor?): VaultActivityPager {
        val merged = (entries + page.entries).distinctBy { it.id }
        val nextCursor = page.next?.takeUnless { it == requestedCursor }
        return VaultActivityPager(
            week = if (requestedCursor == null) page.week else week,
            entries = merged,
            next = nextCursor,
        )
    }

    companion object {
        fun from(first: VaultActivityPage): VaultActivityPager = VaultActivityPager(
            week = first.week,
            entries = first.entries.distinctBy { it.id },
            next = first.next,
        )
    }
}

private fun String.vaultSite(): String =
    trim().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':').removePrefix("www.").lowercase()
