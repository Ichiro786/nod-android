package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

// A newer or older host may add fields, or send null where this app has a default. Neither may lose a whole screen.
internal val wire = Json { ignoreUnknownKeys = true; coerceInputValues = true }

internal data class PairErrors(
    val address: String? = null,
    val token: String? = null,
    val connection: String? = null,
)

internal data class PairValidation(val pair: Pairing?, val errors: PairErrors)

internal fun pairingProbeError(code: Int?) = when {
    code == 401 -> PairErrors(token = "Nod rejected this token. Check the current server token.")
    code == 403 -> PairErrors(address = "Access was denied. Check the public server address and proxy access.")
    code != null && code in 300..399 -> PairErrors(connection = "The server redirected the connection. Check the address and proxy access.")
    else -> PairErrors(connection = "Couldn’t verify the Nod connection. Check that the server is running and reachable.")
}

internal class Pairing private constructor(val origin: String, val token: String) {
    fun safeInput(text: String) = !text.contains("nodpair:", ignoreCase = true) && !text.contains(token)

    companion object {
        private fun origin(address: String): String? = runCatching {
            val url = URI(address.trim())
            require(url.scheme.equals("https", true) && url.host != null && url.rawUserInfo == null)
            require(url.rawPath in listOf("", "/") && url.rawQuery == null && url.rawFragment == null)
            require(!url.rawAuthority.endsWith(":") && (url.port == -1 || url.port in 1..65535))
            val port = if (url.port in listOf(-1, 443)) "" else ":${url.port}"
            "https://${url.host.lowercase()}$port"
        }.getOrNull()

        fun validate(address: String, secret: String): PairValidation {
            val token = secret.trim()
            val validToken = token.matches(Regex("[a-zA-Z0-9_-]{43,}"))
            val origin = origin(address)?.takeUnless { validToken && it.contains(token, ignoreCase = true) }
            val pair = if (origin != null && validToken) Pairing(origin, token) else null
            return PairValidation(pair, PairErrors(
                address = if (origin == null) "Enter an HTTPS server address without a path or credentials." else null,
                token = if (!validToken) "Enter a Nod token of at least 43 letters, numbers, hyphens or underscores." else null,
            ))
        }

        fun create(address: String, secret: String): Pairing? = validate(address, secret).pair

        fun parse(link: String): Pairing? = runCatching {
            val uri = URI(link.trim())
            require(uri.scheme == "nodpair" && uri.rawAuthority == "v1" && uri.rawPath == "" && uri.fragment == null)
            val params = uri.rawQuery.split('&')
            require(params.size == 2)
            val fields = params.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            create(fields.getValue("u"), fields.getValue("t"))
        }.getOrNull()
    }
}

internal enum class NodState { Idle, Thinking, Working, Listening, Speaking, NeedsYou, Done, Error, Asleep }

@Serializable internal data class Snapshot(
    val threadId: String,
    val messages: List<Message>,
    val turns: List<Turn>,
    val chatClearedAt: String? = null,
    val activity: List<Step> = emptyList(),
    val verificationRequests: List<Verification> = emptyList(),
    val pendingAnswerChoiceMessageIds: List<String>? = null,
    val hiddenMessageIds: List<String> = emptyList(),
    val bots: List<Bot> = emptyList(),
    val hasEarlierMessages: Boolean = false,
    val phoneOffer: PhoneOffer? = null,
    val eventRevision: String? = null,
    val chatRecovery: Recovery? = null,
    val sleepNotice: Boolean = false,
    val configuration: JsonObject = JsonObject(emptyMap()),
    val hiddenMessageCount: Int = 0,
    val planningTasks: Boolean = false,
    val planningStep: String? = null,
    val tasks: List<Task>? = null,
)
@Serializable internal data class Recovery(val turnId: String)
@Serializable internal data class Verification(val turnId: String, val botId: String? = null,
    val id: String? = null, val kind: String? = null)
// nod-v0.11.2 src/shared/contracts.ts. A delegated speaker is not the chat's botId.
@Serializable internal data class PhoneOffer(val channels: List<String>, val trigger: String? = null,
    val turnId: String? = null, val messageId: String? = null)
@Serializable internal data class Reaction(val actor: String, val reaction: String)
@Serializable internal data class BotMention(val botId: String, val name: String, val offset: Int, val displayOffset: Int? = null)
@Serializable internal data class Turn(
    val id: String, val status: String, val botId: String? = null,
    // user | schedule | event | resume | task. Only owner turns drive the chat's Working state.
    val source: String = "user", val error: String? = null, val createdAt: String = "",
    val handoffMessageId: String? = null, val finishedAt: String? = null,
) {
    val owner get() = source == "user" || source == "resume"
}
@Serializable internal data class Page(val messages: List<Message>, val hasMore: Boolean)
@Serializable internal data class ChoiceAnswer(val choiceIds: List<String>, val text: String? = null)
@Serializable internal data class Work(val kind: String, val id: String, val title: String = "", val turnId: String? = null)
@Serializable internal data class Message(
    val id: String,
    val role: String,
    val text: String = "",
    val createdAt: String = "",
    val turnId: String? = null,
    val streamId: String? = null,
    val displayText: String? = null,
    val replyToMessageId: String? = null,
    val botId: String? = null,
    val work: Work? = null,
    val approval: Approval? = null,
    val answerChoices: Choices? = null,
    val answerChoicesPending: Boolean = false,
    val choiceAnswer: ChoiceAnswer? = null,
    val interaction: Interaction? = null,
    val kind: String? = null,
    val presentation: JsonElement? = null,
    val suggestions: Suggestions? = null,
    val attachments: List<Attachment> = emptyList(),
    val reaction: String? = null,
    val passed: Boolean = false,
    val retryable: Boolean = false,
    val replyTo: ReplyReference? = null,
    val snippet: String? = null,
    val speakerBotId: String? = null,
    val speakerName: String? = null,
    val reactions: List<Reaction> = emptyList(),
    val mentions: List<BotMention>? = null,
    val cardAnswer: Boolean = false, val cardChoice: Boolean = false,
    val scheduleId: String? = null, val revision: Long? = null,
    val audioCaption: String? = null,
    val seenMessageId: String? = null, val afterTurn: Boolean = false,
) {
    fun selectionTarget(answer: Answer) = interaction?.id?.takeIf {
        openQuestion && wireUuid.matches(it) && !answer.custom && answer.ids.isNotEmpty()
    }
    val selectedIds get() = choiceAnswer?.choiceIds
        ?: interaction?.takeIf { it.status == "selected" || it.status == "fulfilled" }?.selectedOptionIds.orEmpty()
    fun isOpenQuestion(now: Instant = Instant.now()) = choiceAnswer == null && answerChoicesPending &&
        (interaction == null || interaction.isOpen(now))
    val openQuestion get() = isOpenQuestion()
    val pending get() = approval?.state == "pending" || openQuestion
    val unsupported get() = kind != null || role !in listOf("user", "assistant")
    // Computer-only is structural: an approval the phone can't verify as a known, complete action.
    // Chat text is never masked by what it says.
    val computerOnly get() = approval?.allowed == false
    val row get() = when {
        unsupported -> ChatRow.Unsupported
        computerOnly -> ChatRow.ComputerOnly
        approval != null -> ChatRow.Approval
        role == "user" -> ChatRow.User
        else -> ChatRow.Reply
    }
    // What a reply bubble shows: the server's text, verbatim.
    /** The words to quote, speak, copy or preview. A failure reads as its plain cause, never the provider's payload. */
    // An empty caption still identifies a voice message. Never reveal text hidden by displayText.
    val transcript get() = audioCaption?.let { caption ->
        val visible = displayText ?: text
        when {
            caption.isEmpty() -> visible
            visible == caption -> ""
            else -> visible.removePrefix("$caption\n\n")
        }
    }
    val replyText get() = failure()?.let { "${it.title}. ${it.cause()}" } ?: text.ifBlank { suggestions?.intro.orEmpty() }
}

internal enum class ChatRow { Unsupported, ComputerOnly, Approval, User, Reply }

// Applies only to structured approval fields, never to chat text.
private val sensitiveAction = Regex(
    """(?i)sign[\s_-]*in|log[\s_-]*in|vault|pass(word|code|key)|credential|secret|token|authenticat|\botp\b|verification code|security code|one[ -]time code|\b2fa\b|\bmfa\b|\bpin\b|\bpay|spending|checkout|credit|debit|\bcard\b|\bcvv\b|\bcvc\b|bank|transfer|purchase|money|invoice|api[ _-]?key|private key|access code|confirmation code|\b(?:\d[ -]?){13,19}\b"""
)
// v0.11.2 redaction.ts and action-presentation.ts may withhold a secret or shorten a list.
private val controlChars = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]""")
private val withheld = Regex(
    """(?i)\[redacted]|\[truncated]| and \d+ more\s*$|[•*]{3,}|[\u202a-\u202e\u2066-\u2069]|bearer\s|basic\s+\S{8}|authorization|cookie\s*[:=]|session[_-]?(?:id|token|cookie)\s*[:=]|passphrase|passwd|\bpwd\b|nodpair:|\b(sk-|gh[pousr]_|github_pat_|xox[baprs]-|glpat-|AKIA|ASIA|AIza|eyJ)[\w-]{8,}|[?&#](code|key|sig|signature)="""
)
internal fun safeApprovalText(value: String) = value.isNotBlank() &&
    !controlChars.containsMatchIn(value) &&
    !sensitiveAction.containsMatchIn(value) && !withheld.containsMatchIn(value)

private val mailTitles = setOf("Send email", "Send an email", "Send a message", "Send message",
    "Reply to thread", "Reply to email", "Create draft", "Create email draft", "Save this draft")
private val slackTitles = setOf("Reply in thread", "Reply to thread", "Send message", "Post message",
    "Send a message", "Post a message")
private val emailTarget = Regex(
    """^[A-Za-z0-9_%+'-]+(?:\.[A-Za-z0-9_%+'-]+)*@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*\.[A-Za-z]{2,63}$"""
)
private val channelTarget = Regex("""^[#@]?[A-Za-z0-9][A-Za-z0-9._-]{0,79}$""")

@Serializable internal data class Field(val label: String, val value: String)
@Serializable internal data class Approval(
    val id: String,
    val state: String,
    val title: String,
    val app: String = "",
    val slug: String = "",
    val fields: List<Field>? = null,
    val body: String? = null,
    val decline: String? = null,
    val cardQuestion: String? = null,
    val bodyCut: Boolean = false,
    val failure: String? = null,
    val reason: String? = null,
    val trustCheck: kotlinx.serialization.json.JsonElement? = null,
) {
    // app.ts strips the action ID and can override the title. Only mail and Slack
    // have reviewable destinations in action-presentation.ts approvalContent.
    val allowed: Boolean get() {
        val preview = fields ?: return false
        if (id.isBlank() || id.length > 128 || id.any { it.isWhitespace() || it.isISOControl() } ||
            bodyCut || body.isNullOrBlank() || body.length > 4000 ||
            state !in listOf("pending", "working", "done", "declined", "expired", "uncertain") ||
            (failure != null && state != "expired" && state != "uncertain") ||
            !listOfNotNull(body, decline, cardQuestion).all(::safeApprovalText) ||
            preview.size !in 1..4 || preview.distinctBy { it.label }.size != preview.size ||
            preview.any { !safeApprovalText(it.value) }) return false

        return when {
            slug == "slack" && app == "Slack" -> title in slackTitles && preview.singleOrNull()?.let {
                it.label == "Channel" && channelTarget.matches(it.value)
            } == true
            (slug == "gmail" && app == "Gmail") || (slug == "outlook" && app == "Outlook") ->
                title in mailTitles && preview.any { it.label == "To" } && preview.all { field ->
                    field.label == "Subject" || (field.label in listOf("To", "Cc", "Bcc") &&
                        field.value.split(',').all { emailTarget.matches(it.trim()) })
                }
            else -> false
        }
    }
    // Reuse Nod's idempotency key after a lost response, even across a restart.
    fun clientId(messageId: String, approved: Boolean) =
        UUID.nameUUIDFromBytes("approval:$messageId:$id:$approved".encodeToByteArray()).toString()

    fun label(approve: Boolean, task: Boolean = false) = when {
        !approve && task && fields == null -> "Skip this step"
        !approve -> decline ?: if (Regex("(?i)^cancel\\b").containsMatchIn(title)) "No" else "Cancel"
        fields != null -> title.substringBefore(" ")
        else -> title
    }
}
@Serializable internal data class Interaction(
    val id: String,
    val status: String,
    val selectedOptionIds: List<String> = emptyList(),
    val validUntil: String? = null,
) {
    fun expiryInstant(): Instant? = validUntil?.let { raw ->
        runCatching { OffsetDateTime.parse(raw.trim()).toInstant() }.getOrNull()
    }
    fun expired(now: Instant = Instant.now()): Boolean = validUntil != null &&
        (expiryInstant()?.let { !it.isAfter(now) } ?: true)
    fun isOpen(now: Instant = Instant.now()) = status == "open" && !expired(now)
    val open get() = isOpen()
    fun statusLabel(now: Instant = Instant.now()) = when {
        expired(now) || status == "expired" -> "Expired"
        status == "superseded" -> "Replaced by a newer step"
        status == "cancelled" -> "Dismissed"
        status == "selected" -> "Selected"
        status == "fulfilled" -> "Done"
        else -> "Closed"
    }
}
@Serializable internal data class Option(val id: String, val label: String, val description: String? = null) {
    val caption get() = description?.trim()?.takeIf { it.isNotEmpty() && !it.equals(label.trim(), true) }
        ?.let { "${label.trim()}: $it" } ?: label.trim()
}
// src/shared/message-limits.ts and the command branch in src/server/app.ts.
internal const val MessageTextLimit = 100_000
internal fun String.clearsChat() = trim { it.isWhitespace() || it == '\uFEFF' }.equals("/clear", ignoreCase = true)

internal data class Answer(val ids: List<String>, val text: String, val custom: Boolean)
@Serializable internal data class Choices(val options: List<Option>, val multiple: Boolean) {
    fun answer(ids: List<String>, written: String): Answer? {
        if (options.isEmpty() || options.distinctBy { it.id }.size != options.size) return null
        if (ids.distinct().size != ids.size) return null
        val selected = options.filter { it.id in ids }
        val custom = written.isNotBlank()
        if (selected.size != ids.size || ids.size > 6 || (ids.isEmpty() && !custom)) return null
        if (!multiple && (ids.size > 1 || (custom && ids.isNotEmpty()))) return null
        val lines = selected.map { it.caption } + listOfNotNull(written.trim().takeIf { custom })
        val text = lines.joinToString("\n")
        if (text.length > MessageTextLimit || (custom && text.clearsChat())) return null
        return Answer(selected.map { it.id }, text, custom)
    }
}

@Serializable internal data class ActivitySummary(val id: String, val summary: String, val site: String? = null)
@Serializable internal data class Step(
    val turnId: String, val since: String, val title: String? = null,
    val step: String? = null, val botId: String? = null,
    val background: Boolean = false, val taskId: String? = null, val runId: String? = null,
    val scheduleId: String? = null, val doing: String? = null,
    val tool: String? = null, val recent: List<ActivitySummary> = emptyList(),
    val site: String? = null, val quietSince: String? = null, val model: String? = null, val received: Boolean = false,
) {
    // Same rule as the web chat: owner-started work that isn't a task or schedule run.
    val foreground get() = !background && taskId == null && runId == null && scheduleId == null
    /** Owner-started work the host has since given a task. The web chat keeps showing it, and so does this one. */
    val delegated get() = !background && taskId != null && runId == null && scheduleId == null
}

// Turns this chat must not treat as its own: background, task and schedule-run activity, and non-owner sources.
internal fun backgroundTurns(turns: List<Turn>, activity: List<Step>) =
    activity.filterNot { it.foreground }.map { it.turnId }.toSet() + turns.filterNot { it.owner }.map { it.id }

internal fun runningChatTurns(turns: List<Turn>, background: Set<String>) =
    turns.filter { it.status in listOf("running", "queued") && it.id !in background }.map { it.id }.toSet()

// The latest owner turn, if it failed and no assistant message carries its id.
internal fun failedOwnerTurn(turns: List<Turn>, messages: List<Message>, background: Set<String>) =
    turns.filter { it.owner && it.id !in background }.maxByOrNull { it.createdAt }?.takeIf { turn ->
        turn.status == "failed" && messages.none { it.role == "assistant" && it.turnId == turn.id }
    }

// Mirrors the server's code capture while a payment verification is pending: any run of 3+ digits.
private val codeLike = Regex("""\d(?:[\s-]?\d){2,}""")
internal fun paymentCodeLike(text: String) = codeLike.containsMatchIn(text)
@Serializable internal data class Event(
    val type: String, val threadId: String = "", val turnId: String = "",
    val streamId: String? = null, val botId: String? = null,
    val text: String = "", val done: Boolean = false, val items: List<Step> = emptyList(), val eventRevision: String? = null,
)
internal data class Stream(val turn: String, val text: String)
internal data class Streams(
    val active: Map<String, Stream> = emptyMap(),
    private val closed: List<String> = emptyList(),
) {
    fun retire(ids: List<String>): Streams {
        if (ids.isEmpty()) return this
        val set = ids.toSet()
        return Streams(active - set, (closed.filterNot { it in set } + set).takeLast(512))
    }
    fun appendFrame(thread: String, events: List<Event>, botId: String? = null) =
        events.fold(this) { streams, event -> streams.append(thread, event, botId) }

    fun append(thread: String, event: Event, botId: String? = null): Streams {
        val id = event.streamId?.ifBlank { null } ?: "turn:${event.turnId}"
        val prior = active[id]
        if (event.turnId.isBlank() || (event.threadId.isNotEmpty() && thread != event.threadId) || event.botId != botId || id in closed ||
            (prior != null && prior.turn != event.turnId)) return this
        if (event.done) return retire(listOf(id))
        if (event.text.isEmpty()) return this
        return copy(active = active + (id to Stream(event.turnId, prior?.text.orEmpty() + event.text)))
    }

    /** Which streams are live and whose turn each is, without their text: unchanged by a delta to an open stream. */
    fun withoutText() = if (active.values.all { it.text.isEmpty() }) this
        else copy(active = active.mapValues { Stream(it.value.turn, "") })

    /** Live reply text by stream id. */
    fun texts(): Map<String, String> = if (active.isEmpty()) emptyMap() else active.mapValues { it.value.text }
}

@Serializable internal data class Delegation(
    val messageId: String, val name: String, val resultId: String? = null, val parentId: String? = null,
)
@Serializable internal data class Task(
    val id: String, val title: String, val status: String, val createdAt: String, val updatedAt: String,
    val now: String = "", val result: String = "", val doneWhen: String = "", val question: String? = null,
    val steps: List<String> = emptyList(), val stepIndex: Int = 0, val botId: String? = null,
    val model: ModelSelection? = null, val scheduleModel: ModelSelection? = null, val work: String? = null,
    val nextCheck: String? = null, val waitingFor: List<TaskWait> = emptyList(),
    val messageId: String? = null, val questionMessageId: String? = null, val finishMessageId: String? = null,
    val delegation: Delegation? = null, val browserHandoff: Boolean = false,
    val cancelReason: String? = null, val closedAt: String? = null,
    val revision: Int? = null, val appliedRevision: Int? = null,
) {
    val closed get() = status == "done" || status == "cancelled"

    fun visibleIn(chat: String?) = botId == chat || (chat == null && delegation != null)

    // src/web/pages/tasks.tsx routes only the original delegation message to main.
    fun chatTarget(): Pair<String?, String>? {
        val target = (if (status == "done") finishMessageId else questionMessageId) ?: messageId ?: return null
        return (if (target == delegation?.messageId) null else botId) to target
    }

    fun showsToday(day: LocalDate, zone: ZoneId): Boolean =
        status in setOf("needs_you", "working", "queued") || runCatching {
            Instant.parse(updatedAt).atZone(zone).toLocalDate() == day
        }.getOrDefault(false)
}
@Serializable internal data class ScheduleObservation(
    val status: String,
    val sourceUrl: String,
    val summary: String,
    val checkedAt: String,
    val value: String? = null,
)
@Serializable internal data class Schedule(
    val id: String, val title: String, val enabled: Boolean, val nextRun: String? = null,
    val lastRun: Run? = null, val botId: String? = null, val prompt: String = "",
    val kind: String = "recurring", val cron: String? = null, val runAt: String? = null,
    val timeZone: String = "UTC", val revision: Int? = null, val activeRun: ActiveRun? = null,
    val monthlyUsd: Double? = null, val runUsd: Double? = null, val watch: List<String>? = null,
    val model: ModelSelection? = null, val needsInstruction: Boolean = false,
    val baselineObservation: ScheduleObservation? = null,
)
@Serializable internal data class Run(
    val scheduleId: String, val status: String, val createdAt: String, val messagePreview: String? = null,
    val messageId: String? = null, val messageText: String? = null, val title: String = "",
    val id: String = "", val costUsd: Double? = null, val error: String? = null,
    val modelFailed: Boolean = false, val delivery: RunDelivery? = null,
    val turnId: String? = null, val scheduledFor: String? = null, val timeZone: String? = null,
    val observation: ScheduleObservation? = null, val attachmentMessageId: String? = null,
    val quiet: Boolean = false,
)
@Serializable internal data class Runs(val runs: List<Run>, val nextCursor: String? = null)

@Serializable internal data class ReplyReference(val id: String, val role: String = "", val text: String = "", val isQuote: Boolean = false)
@Serializable internal data class ScheduleDraft(val title: String, val prompt: String, val omittedSensitive: Boolean = false, val hasAttachments: Boolean = false)

internal fun Message.passBot() = (presentation as? JsonObject)?.takeIf {
    role == "assistant" && !passed && !computerOnly && it["version"] == JsonPrimitive(1) && it.text("type") == "pass" &&
        it.text("title")?.let { title -> title.isNotBlank() && title.length <= 120 } == true &&
        it.text("body")?.let { body -> body.isNotBlank() && body.length <= 8000 } == true
}?.text("botId")?.takeIf(artifactId::matches)

internal fun Home.mergeAround(page: List<Message>) = (messages + page)
    .filter { it.botId == botId && it.id !in hidden }
    .distinctBy { it.id }.sortedWith(compareBy(Message::createdAt, Message::id))
