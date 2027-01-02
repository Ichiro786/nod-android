package io.github.ichiro786.nodandroid.data

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Why a run failed, in terms of what the owner can do about it. */
@Serializable
internal enum class FailureKind {
    AccessDenied, SignIn, UsageLimit, SpendLimit, RateLimited, ModelUnavailable, TooLong, Offline, HostError, Unknown;

    /** The same request with the same model could work now. */
    val retryHelps get() = this in setOf(RateLimited, ModelUnavailable, Offline, HostError, Unknown)

    /** The model stays unusable until something changes, so sending again is pointless. */
    val blocks get() = this in setOf(AccessDenied, SignIn, UsageLimit)
}

/** [details] is what the host sent, without its advice and with anything secret-looking removed. */
internal data class RunFailure(
    val kind: FailureKind, val provider: String?, val model: String?, val suggestion: String?, val details: String,
    val wait: String? = null,
) {
    val account get() = provider?.let { id -> modelProviders.firstOrNull { it.id == id }?.name ?: id }

    val title get() = when (kind) {
        FailureKind.AccessDenied -> "This model isn’t available to you"
        FailureKind.SignIn -> "${account ?: "The model"} needs a new sign-in"
        FailureKind.UsageLimit -> "Usage limit reached"
        FailureKind.SpendLimit -> "Your monthly limit is reached"
        FailureKind.RateLimited -> "Too many requests at once"
        FailureKind.ModelUnavailable -> "The model isn’t responding"
        FailureKind.TooLong -> "This chat is too long for the model"
        FailureKind.Offline -> "Your computer was offline"
        FailureKind.HostError -> "Something went wrong on your computer"
        FailureKind.Unknown -> "Nod couldn’t finish this"
    }

    /** What happened and whether trying again can help. [name] is the model's display name, when known. */
    fun cause(name: String? = model): String {
        val who = account ?: "The provider"
        return when (kind) {
            FailureKind.AccessDenied -> "$who refused ${name ?: "this model"} for your account. Trying again won’t change that."
            FailureKind.SignIn -> "$who no longer accepts the saved sign-in or key."
            FailureKind.UsageLimit -> "Your $who plan has no usage left" + (wait?.let { ". It should work again in $it." } ?: " until its limit resets.")
            FailureKind.SpendLimit -> "Nod paused model calls at the limit you set. Raise it, or wait for next month."
            FailureKind.RateLimited -> "$who asked Nod to slow down. " + (wait?.let { "Try again in $it." } ?: "Wait a moment, then try again.")
            FailureKind.ModelUnavailable -> "$who didn’t answer for ${name ?: "this model"}. It may work if you try again."
            FailureKind.TooLong -> "Choose a model that can read more, or start a fresh chat."
            FailureKind.Offline -> "Nod couldn’t reach $who. Try again once your computer is back online."
            FailureKind.HostError -> "Nothing you did caused this. Trying again may work."
            FailureKind.Unknown -> "The host didn’t say why. Details has everything it reported."
        }
    }
}

private val failureStream = Regex("^(model-failure|offline-failure|context-failure|failure):")
private val settingsLink = Regex("""\n*\[Change the model or check its connection in [^\]]+]\([^)]+\)\.?\s*$""")
private val alternative = Regex("""\s*Your ([^.\n]+(?:\.\d[^.\n]*)*) connection is also set up: you can switch to it in [^.\n]+\.""")
private val opening = Regex("""^I couldn['’]t finish (?:this|“[^”]+”|"[^"]+")\.\s*""")
private val named = Regex("""(?:The model request failed:\s*)?\b([a-z0-9._-]+)\s*/\s*([A-Za-z0-9._:@/-]+?):\s""")
private val status = Regex("""\bHTTP\s+([1-5]\d{2})\b""", RegexOption.IGNORE_CASE)
private val retryDelay = Regex("""["']?retryDelay["']?:\s*["']?(\d+)(?:\.\d+)?s""")

/** The failure this message reports, or null for an ordinary reply. The host marks these by stream id (thread.ts failTurn). */
internal fun Message.failure(): RunFailure? {
    if (role != "assistant" || approval != null || answerChoices != null) return null
    if (streamId == null && !text.startsWith("I couldn")) return null
    val stream = streamId?.let { failureStream.find(it) }?.groupValues?.get(1)
    val worded = settingsLink.containsMatchIn(text) && opening.containsMatchIn(text)
    // Nod words its other failures itself; those stay as it wrote them.
    if (!worded && (stream == null || stream == "failure" && !opening.containsMatchIn(text))) return null
    return parseFailure(text, stream)
}

internal fun parseFailure(raw: String, stream: String? = null): RunFailure {
    val suggestion = alternative.find(raw)?.groupValues?.get(1)?.trim()
    val text = raw.replace(settingsLink, "").replace(alternative, "").replace(opening, "").trim()
    val subject = named.find(text)
    val words = text.lowercase()
    fun has(vararg terms: String) = terms.any { it in words }
    val code = status.findAll(text).lastOrNull()?.groupValues?.get(1)?.toInt()
    val kind = when {
        stream == "offline-failure" || has("no internet connection", "enotfound", "eai_again", "enetunreach") -> FailureKind.Offline
        has("spending limit is reached") -> FailureKind.SpendLimit
        stream == "context-failure" || has("context length", "context window", "request too large", "maximum context") -> FailureKind.TooLong
        has("rate limit", "rate_limit", "too many requests", "per minute", "perminute") && !has("usage limit") -> FailureKind.RateLimited
        has("usage limit", "usage_limit", "insufficient_quota", "quota", "credits", "payment required", "billing") || code == 402 -> FailureKind.UsageLimit
        code == 401 || has("invalid api key", "incorrect api key", "invalid_api_key", "authentication_error", "unauthorized", "token expired", "expired token", "token has expired") -> FailureKind.SignIn
        code == 403 || has("access_denied", "permission_denied", "permission denied", "does not have access", "not allowed") -> FailureKind.AccessDenied
        code == 429 -> FailureKind.RateLimited
        code == 404 || code in 500..599 || has("model_not_found", "does not exist", "overloaded", "unavailable", "timed out", "timeout") -> FailureKind.ModelUnavailable
        stream == "model-failure" || subject != null -> FailureKind.Unknown
        else -> FailureKind.HostError
    }
    val wait = retryDelay.find(text)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { s ->
        if (s < 60) "about $s seconds" else if (s < 3600) "about ${(s + 59) / 60} minutes" else "about ${(s + 3599) / 3600} hours"
    }
    return RunFailure(kind, subject?.groupValues?.get(1), subject?.groupValues?.get(2), suggestion, redactDetails(readableDetails(text)), wait)
}

private val secrets = listOf(
    Regex("""\b(?:sk|pk|rk|xox[abpr]|ghp|gho|AIza)[-_A-Za-z0-9]{8,}"""),
    Regex("""\beyJ[\w-]{8,}(?:\.[\w-]+){1,2}"""),
    Regex("""(?i)(?<=bearer )[\w.~+/=-]{8,}"""),
    Regex("""(?i)(?<=(?:api[_-]?key|token|secret|password|authorization)["']?\s?[:=]\s?["']?)[^\s"',}&]{6,}"""),
    Regex("""[\w.+-]+@[\w-]+\.[\w.-]+"""),
    Regex("""\b[A-Za-z0-9_-]{40,}\b"""),
)

/** Providers answer in JSON. Keep every value they sent, one per line, without the braces. */
private fun readableDetails(text: String): String {
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return text
    val root = runCatching { wire.parseToJsonElement(text.substring(start, end + 1)) }.getOrNull() ?: return text
    val lines = mutableListOf<String>()
    fun read(value: JsonElement, label: String?) {
        when (value) {
            is JsonObject -> value.forEach { (key, item) -> read(item, key) }
            is JsonArray -> value.forEach { read(it, label) }
            is JsonPrimitive -> lines += listOfNotNull(label, value.content).joinToString(": ")
        }
    }
    read(root, null)
    return listOf(text.substring(0, start).trim(), lines.joinToString("\n"), text.substring(end + 1).trim()).filter(String::isNotBlank).joinToString("\n")
}

/** The host redacts what it knows; this removes anything that still looks like a credential or an address. */
internal fun redactDetails(text: String) = secrets.fold(text) { value, pattern -> value.replace(pattern, "[redacted]") }.take(2_000)

/** One model's record on this Nod: when it last failed and why, and when it last answered. Times are epoch ms. */
@Serializable
internal data class ModelRecord(
    val provider: String, val model: String, val connection: String? = null,
    val failedAt: Long? = null, val kind: FailureKind? = null, val message: String? = null, val okAt: Long? = null,
) {
    val broken get() = failedAt != null && (okAt ?: 0) < failedAt

    /** A timeout says little about now, and a usage limit resets. Only a refused account stays failed until it answers. */
    fun failing(now: Long = System.currentTimeMillis()) = broken && now - checkNotNull(failedAt) < when (kind) {
        FailureKind.AccessDenied, FailureKind.SignIn -> Long.MAX_VALUE
        FailureKind.UsageLimit -> 24 * 3_600_000L
        else -> 15 * 60_000L
    }
}

/** When the host last reached [connection] again after a refresh or sign-in. Epoch ms. */
@Serializable
internal data class RefreshMark(val provider: String, val connection: String, val at: Long)

/** A refresh of the connection settles these. A plan's access and usage don't change with it. */
private val FailureKind?.clearable get() = this != FailureKind.AccessDenied && this != FailureKind.UsageLimit

/** The one store behind the error card, the composer warning and Models. */
@Serializable
internal data class ModelHealth(val records: List<ModelRecord> = emptyList(), val refreshes: List<RefreshMark> = emptyList()) {
    fun of(connection: ModelConnection, model: String) = records.filter {
        it.provider == connection.provider && it.model == model && (it.connection == null || it.connection == connection.id)
    }.maxByOrNull { maxOf(it.failedAt ?: 0, it.okAt ?: 0) }

    /** The latest word on any model of [connection]. */
    fun of(connection: ModelConnection) = connection.models.mapNotNull { of(connection, it.id) }.maxByOrNull { maxOf(it.failedAt ?: 0, it.okAt ?: 0) }

    fun blocked(connection: ModelConnection, model: String, now: Long = System.currentTimeMillis()) =
        of(connection, model)?.let { it.failing(now) && it.kind?.blocks == true } == true

    /**
     * The host just reached [connection] again. That settles a bad sign-in or an outage, not a plan's access or usage.
     * The time is kept because the old failure is still in the chat, and [learn] will read it again.
     */
    fun refreshed(connection: ModelConnection, now: Long = System.currentTimeMillis()): ModelHealth {
        val settled = records.filter {
            it.provider == connection.provider && (it.connection == null || it.connection == connection.id) && it.broken && it.kind.clearable
        }
        // The host stamps failures with its own clock, which may run ahead of this phone's.
        val at = maxOf(now, settled.maxOfOrNull { it.failedAt ?: 0 } ?: 0)
        val mark = RefreshMark(connection.provider, connection.id, at)
        return copy(records = records - settled.toSet(), refreshes = (listOf(mark) + refreshes.filterNot { it.connection == connection.id }).take(40))
    }

    /** A failure tied to no connection is settled by a refresh of any connection of its provider, as in [refreshed]. */
    private fun settled(failure: RunFailure, connection: String?, time: Long) = failure.kind.clearable &&
        refreshes.any { it.provider == failure.provider && (connection == null || it.connection == connection) && time <= it.at }

    private fun put(record: ModelRecord): ModelHealth {
        val old = records.find { it.provider == record.provider && it.model == record.model && it.connection == record.connection }
        val newer = if (old == null) record else record.copy(
            failedAt = listOfNotNull(old.failedAt, record.failedAt).maxOrNull(), okAt = listOfNotNull(old.okAt, record.okAt).maxOrNull(),
        ).let { if ((record.failedAt ?: 0) >= (old.failedAt ?: 0) && record.kind != null) it else it.copy(kind = old.kind, message = old.message) }
        return if (newer == old) this else copy(records = (listOf(newer) + (records - setOfNotNull(old))).take(40))
    }

    /**
     * Reads the chat's own evidence: failures name their model; an answer after the last failure means the
     * [selection] works, unless it came before the model was chosen at [since]. Reading the same messages again changes nothing.
     */
    fun learn(messages: List<Message>, selection: ModelSelection?, connections: List<ModelConnection>, since: Long = 0): ModelHealth {
        fun at(message: Message) = runCatching { Instant.parse(message.createdAt).toEpochMilli() }.getOrNull()
        var next = this
        val replies = messages.filter { it.role == "assistant" && it.turnId != null && !it.unsupported }
        for (message in replies) {
            val failure = message.failure() ?: continue
            val time = at(message) ?: continue
            if (failure.provider == null || failure.model == null || failure.kind == FailureKind.Offline) continue
            val account = connections.find { it.id == selection?.connectionId }
                ?.takeIf { it.provider == failure.provider && selection?.modelId == failure.model }?.id
            if (settled(failure, account, time)) continue
            next = next.put(ModelRecord(failure.provider, failure.model, account, time, failure.kind, failure.title))
        }
        val answer = replies.lastOrNull()?.takeIf { it.failure() == null } ?: return next
        val time = at(answer) ?: return next
        if (time < since) return next
        val account = connections.find { it.id == selection?.connectionId } ?: return next
        // The host doesn't say which model answered. An old answer proves nothing about a model chosen since.
        val known = next.of(account, selection!!.modelId)
        if (known?.failedAt != null && time < known.failedAt) return next
        return next.put(ModelRecord(account.provider, selection.modelId, known?.connection ?: account.id, okAt = time))
    }
}

/** A model to try instead of a failing one: the host's own suggestion first, then any connected model with no known problem. */
internal fun ModelsSnapshot.alternative(failing: ModelSelection?, suggestion: String?, health: ModelHealth): ModelSelection? {
    val options = connections.flatMap { connection -> connection.pickable(false).map { connection to it } }
        .filterNot { (connection, model) -> connection.id == failing?.connectionId && model.id == failing.modelId }
        .filterNot { (connection, model) -> health.blocked(connection, model.id) }
    val named = suggestion?.let { label ->
        fun plain(value: String) = value.lowercase().filter(Char::isLetterOrDigit)
        options.find { (connection, model) -> plain(label) in listOf(plain(connection.name + model.name), plain(connection.name + connection.label), plain(connection.name)) }
    }
    val choice = named ?: options.find { (connection, _) -> connection.id != failing?.connectionId } ?: options.firstOrNull()
    return choice?.let { (connection, model) -> ModelSelection(connection.id, model.id, model.defaultEffort) }
}

/** Why sending now is likely to fail, and what to use instead. Null when nothing is known to be wrong. */
internal data class ModelWarning(val model: String, val record: ModelRecord, val instead: ModelSelection?, val insteadName: String?)

internal fun ModelsSnapshot.warning(choice: ModelSelection?, health: ModelHealth): ModelWarning? {
    val connection = connections.find { it.id == choice?.connectionId } ?: return null
    val record = health.of(connection, choice!!.modelId)?.takeIf { it.failing() && it.kind?.blocks == true } ?: return null
    val instead = alternative(choice, null, health)
    return ModelWarning(modelName(choice), record, instead, instead?.let(::modelName))
}

internal fun ModelsSnapshot.modelName(choice: ModelSelection) =
    connections.find { it.id == choice.connectionId }?.models?.find { it.id == choice.modelId }?.name ?: choice.modelId

/** A task, schedule or turn error in plain words, for places too small for a card. */
internal fun plainFailure(raw: String): String =
    if (raw.trimStart().startsWith("{") || "{\"" in raw || named.containsMatchIn(raw) || "[request phase:" in raw || status.containsMatchIn(raw)) parseFailure(raw).let { "${it.title}. ${it.cause()}" }
    else redactDetails(raw.replace(settingsLink, "").replace(alternative, "").trim())

/** The owner's request a failed run belongs to, ready to send again. */
internal fun Home.requestOf(failed: Message): Message? {
    val index = messages.indexOfFirst { it.id == failed.id }
    val before = messages.take(index.coerceAtLeast(0))
    return retryMessage(Turn(failed.turnId.orEmpty(), "failed"),
        before.takeIf { list -> list.any { it.role == "user" && it.turnId == failed.turnId } } ?: listOfNotNull(before.lastOrNull { it.role == "user" }?.copy(turnId = null)))
}
