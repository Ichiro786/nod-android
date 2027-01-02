package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.net.URLDecoder
import java.text.Normalizer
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
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.KeepGeneratedSerializer
@Serializable(with = MessageSerializer::class)
internal data class Message(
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
        openQuestion && !answer.custom && answerChoices?.answer(answer.ids, "") == answer
    }
    val selectedIds get() = choiceAnswer?.choiceIds
        ?: interaction?.takeIf { it.status == "selected" || it.status == "fulfilled" }?.selectedOptionIds.orEmpty()
    val validQuestion get() = role == "assistant" && !unsupported && approval == null &&
        actionId.matches(id) && (botId == null || actionId.matches(botId)) &&
        answerChoices?.valid == true && text.length <= MessageTextLimit &&
        (interaction == null || interaction.validFor(answerChoices)) &&
        (choiceAnswer == null || choiceAnswer.validFor(answerChoices))
    fun isOpenQuestion(now: Instant = Instant.now()) = validQuestion && choiceAnswer == null && answerChoicesPending &&
        (interaction == null || interaction.isOpen(now))
    val openQuestion get() = isOpenQuestion()
    // Even a broken pending card must not enable reactions or be restored from offline history.
    val pending get() = approval?.state == "pending" || (answerChoicesPending && choiceAnswer == null &&
        (interaction == null || interaction.open))
    val unsupported get() = kind != null || role !in listOf("user", "assistant")
    // Never infer permission from chat text. For a tool, conflicting sensitive context can only veto it.
    val computerOnly get() = reviewBlock != null
    /** The first rule that keeps this approval off the phone. It never carries the words that tripped it. */
    val reviewBlock: ReviewBlock? get() {
        val request = approval ?: return null
        if (role != "assistant" || answerChoices != null || answerChoicesPending || choiceAnswer != null ||
            !actionId.matches(id) || (botId != null && !actionId.matches(botId))) return ReviewBlock.Malformed
        if (request.state == "pending" && interaction?.open == false) return ReviewBlock.Closed
        request.block?.let { return it }
        for (words in listOfNotNull(text, displayText, work?.title, speakerName)) {
            if (words.length > 4_000) return ReviewBlock.Incomplete
            if (words.isNotBlank()) textBlock(words)?.let { return it }
        }
        if (!request.questionOnly) return null
        return request.questionBlock(text) ?: ReviewBlock.Mismatch.takeIf { request.questionWrite && !request.describedBy(text) }
    }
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

// Review and notification boundaries only. Never censor ordinary messages in chat.
private val sensitiveAction = Regex(
    """(?i)sign[\s.-]*(?:in|on)|log[\s.-]*(?:in|on)|vault|pass[\s.-]*(?:word|code|key|phrase)|credential|secret|token|authenticat|oauth|\bauth\b|\bsso\b|\botp\b|(?:verification|security|one[ .-]*time|access|confirmation|recovery|backup)[\s.-]*code|\b[2m]fa\b|\bpin\b|\bpay|payment|spending|check[\s.-]*out|credit|debit|\bcard\b|\bcvv\b|\bcvc\b|bank|transfer|purchase|money|invoice|\b(?:buy|charge|billing|wallet|stripe|venmo|paypal)\b|(?:api|private|signing|access|ssh)[\s.-]*key|\b(?:\d[ -]?){13,19}\b"""
)
// v0.11.2 redaction.ts and action-presentation.ts may withhold a secret or shorten a list.
private val controlChars = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F-\u009F\p{Cf}]""")
private val withheld = Regex(
    """(?i)\b(?:redacted|truncated|withheld)\b| and \d+ more\b|[•*]{3,}|bearer\s|basic\s+\S{8}|authorization|\bcookies?\b|session[ _-]?(?:id|token|cookie)|passwd|\bpwd\b|nodpair:|\b(sk-|gh[pousr]_|github_pat_|xox[baprs]-|glpat-|AKIA|ASIA|AIza|eyJ)[\w-]{8,}|[?&#](code|key|sig|signature)=|[a-zA-Z0-9_-]{40,}"""
)
// "Pin repository" is a verb with something to pin. Any other "pin", such as "enter your PIN" or "pin 1234", is a secret.
private val pinVerb = Regex(
    """(?:^|(?<=[\n.!?"“(])|(?<=\b(?:to|will|can|should|please|and)))[ \t]*[Pp]in(?=[ \t]+(?!(?i:code|number|entry|is|was|has|will|must|for|in|into|here|and|or|to|on|please|required|needed|verification|verified|changed|reset|expired|expires|incorrect|invalid|wrong|accepted)\b|\p{Nd}{3})[\p{L}\p{Nd}@`*'"“])"""
)
private fun textBlock(value: String): ReviewBlock? {
    if (value.length !in 1..MessageTextLimit || value.isBlank()) return ReviewBlock.Incomplete
    if (controlChars.containsMatchIn(value)) return ReviewBlock.Malformed
    val normalized = Normalizer.normalize(value, Normalizer.Form.NFKC)
    val words = normalized.replace('_', ' ')
    return when {
        withheld.containsMatchIn(words) || withheld.containsMatchIn(normalized) -> ReviewBlock.Withheld
        sensitiveAction.containsMatchIn(pinVerb.replace(words, " attach")) -> ReviewBlock.Sensitive
        else -> null
    }
}
internal fun safeApprovalText(value: String) = textBlock(value) == null

/** Why an approval is finished on the computer. Names the rule, never the withheld words. */
internal enum class ReviewBlock(val reason: String) {
    Malformed("Nod sent this request in a form this phone can’t check."),
    Closed("This request is no longer open. Ask Nod again if you still want it."),
    Incomplete("Nod didn’t send the full preview to this phone."),
    Withheld("Nod hid or shortened part of this request."),
    Sensitive("This mentions a sign-in, payment, code or other sensitive detail."),
    Money("This may involve money."),
    Risky("This may delete, replace, send, publish, grant access or commit you to something."),
    Compound("This may do more than one thing."),
    Mismatch("The question doesn’t describe the action Nod named."),
    Unclear("Nod sent no tool details, and the title isn’t a simple action this phone can approve."),
    Destination("The recipient or message needs a full check."),
}

// src/shared/answer-choices.ts and src/server/audio-messages.ts use z.uuid(), not arbitrary strings.
internal val actionId = Regex("""(?i)[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}""")
private val appSlug = Regex("""[a-zA-Z0-9][a-zA-Z0-9._-]{0,79}""")
private val toolRisk = Regex("""(?i)\p{Sc}\s*\d|\b\d+(?:\.\d+)?\s*(?:usd|eur|gbp|inr|jpy)\b|%[\da-f]{2}|^\s*\d{3,8}\s*$""")
// The host sends MCP approvals with an empty app and slug and no arguments. Its own setting, saved sign-in and
// browser approvals look the same, so only one plainly worded read can be answered here.
private val readTitle = Regex("""(?i)^(?:check(?![\s-]*(?:in|out|off)\b)|read|view|list(?!.*\b(?:on|at|for|with)\b)|search|find|look (?:up|at|for)|fetch|show|browse)\s+\S.*""")
private val compoundTitle = Regex("""(?i)[,;&+/|]|\b(?:and|then|to|or)\b""")
private val questionRisk = Regex("""(?i)\b(?:signed|logged)[\s.-]*(?:in|on)\b|\bsaved (?:account|session|details)|\b(?:delet|eras|overwrit|uninstall|revok|grant|permission|sell|for sale|remov)""" +
    // Writes described inside a read. Plural nouns such as "new posts" or "updates" stay readable.
    """|\b(?:post|posting|publish(?:ing)?|send(?:ing)?|submit(?:ting)?|creat(?:e|ing)|updat(?:e|ing)|chang(?:e|ing)|edit(?:ing)?|writ(?:e|ing)|replac(?:e|ing)|invit(?:e|ing)|upload(?:ing)?|install(?:ing)?|cancel(?:ing|ling)?|reply(?:ing)?|shar(?:e|ing)|booking|ordering|(?:book|order) (?:a|an|the|my|your|it))\b""")
// A plainly worded, reversible edit. Sending, publishing, running, deleting and scheduling are not on this list.
private val writeTitle = Regex("""(?i)^(?:pin|unpin|star|unstar|follow|create|add|update|edit|rename|reorder|label|assign|mark|bookmark)\s+\S.*""")
private val compoundWrite = Regex("""(?i)[,;&+|]|(?<![\w.-])/|/(?![\w.-])|\b(?:and|then|or|also|plus)\b""")
// What a write title may not act on. The host's own settings and access approvals arrive in the same shape.
private val writeTarget = Regex("""(?i)\b(?:settings?|preferences?|polic(?:y|ies)|rules?|approvals?|autonomy|automations?|schedules?|routines?|webhooks?|hooks?|keys?|access|roles?|admins?|owners?|members?|collaborators?|users?|people|teams?|groups?|visibility|public|private|protections?|domains?|dns|servers?|databases?|tables?|records?|production|deploy\w*|releases?|workflows?|scripts?|commands?|code|hosts?|computers?|browsers?|desktops?|connections?|integrations?|plugins?|extensions?|apps?|memor(?:y|ies)|messages?|comments?|posts?|tweets?|stor(?:y|ies)|events?|meetings?|calendars?|appointments?|drafts?|campaigns?|ads?|orders?|bookings?|reservations?|subscriptions?|memberships?|contracts?|agreements?|accounts?|contacts?|numbers?|bots?|skills?|models?|limits?|nod)\b""")
// Consequences that stay on the computer wherever they are mentioned. Benign edits may be described in the question.
private val writeRisk = Regex("""(?i)\b(?:signed|logged)[\s.-]*(?:in|on)\b|\bsaved (?:account|session|details)|\b(?:delet|destr|eras|wip(?:e|ing)|purg|discard|overwrit|uninstall|revok|grant|permission|sell|for sale|remov|replac|reset|revert|irrevers|permanent|unpublish|archiv|transfer|deploy|merg|force[\s-]?push)|""" +
    """\b(?:post|posting|publish(?:ing|es)?|send(?:s|ing)?|submit(?:s|ting)?|e-?mail(?:s|ing)?|invit(?:e|es|ing)|upload(?:s|ing)?|install(?:s|ing)?|cancel(?:s|ing|ling)?|shar(?:e|es|ing)|booking|ordering|book (?:a|an|the|my|your|it)|order (?:a|an|the|my|your|it)|subscrib\w*|renew\w*|agree to|accept (?:the )?terms|sign (?:the|a|an|this|your)|make (?:it|them|this|these|the \w+) (?:public|private)|all (?:files|data|repos|repositories))\b""")
private val cutOff = Regex("""…|\.{3}""")
private val mixedScript = Regex("""\p{IsLatin}[\p{IsCyrillic}\p{IsGreek}]|[\p{IsCyrillic}\p{IsGreek}]\p{IsLatin}""")
private val destinationApps = setOf("gmail", "outlook", "slack")
private fun String.reviewLabel(limit: Int) = length <= limit && trim() == this &&
    none { it.isISOControl() || it == '\u2028' || it == '\u2029' } && safeApprovalText(this)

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
    // Never fall through to the tool path on a mismatched mail/Slack app and slug.
    val generic get() = slug.lowercase() !in destinationApps &&
        Normalizer.normalize(app, Normalizer.Form.NFKC).lowercase() !in destinationApps

    /** No tool details came with this approval. The message text is the whole question, as on the web. */
    val questionOnly get() = app.isEmpty() && slug.isEmpty() && fields == null && body == null && !bodyCut

    /** The title names one reversible edit, such as "Pin repository". */
    val questionWrite get() = questionOnly && writeTitle.matches(title)

    /** The question must be about the named edit. "Create page" with a question about reading posts is not reviewable. */
    fun describedBy(text: String): Boolean {
        val verb = title.substringBefore(' ').lowercase().removeSuffix("e")
        return Regex("\\b" + Regex.escape(verb), RegexOption.IGNORE_CASE).containsMatchIn(Normalizer.normalize(text, Normalizer.Form.NFKC))
    }

    /** Checks the words of a question that came without tool details. Reads and edits have separate lists. */
    fun questionBlock(words: String): ReviewBlock? {
        if (words.isBlank()) return ReviewBlock.Incomplete
        val plain = Normalizer.normalize(words, Normalizer.Form.NFKC).replace('_', ' ')
        return when {
            toolRisk.containsMatchIn(plain) -> ReviewBlock.Money
            !questionWrite -> ReviewBlock.Risky.takeIf { questionRisk.containsMatchIn(plain) }
            cutOff.containsMatchIn(words) -> ReviewBlock.Incomplete
            mixedScript.containsMatchIn(plain) -> ReviewBlock.Malformed
            writeRisk.containsMatchIn(plain) -> ReviewBlock.Risky
            else -> null
        }
    }

    val allowed: Boolean get() = block == null

    val block: ReviewBlock? get() {
        if (!actionId.matches(id) || state !in listOf("pending", "working", "done", "declined", "expired", "uncertain") ||
            (failure != null && state != "expired" && state != "uncertain") || !validReviewMetadata()) return ReviewBlock.Malformed
        if (title.length > 160 || (cardQuestion?.length ?: 0) > 1000 || bodyCut) return ReviewBlock.Incomplete
        for (words in listOfNotNull(title, cardQuestion, decline)) textBlock(words)?.let { return it }
        if (!title.reviewLabel(160) || decline?.reviewLabel(48) == false) return ReviewBlock.Malformed
        if (questionOnly) {
            for (words in listOfNotNull(title, cardQuestion, decline)) questionBlock(words)?.let { return it }
            return when {
                questionWrite -> when {
                    compoundWrite.containsMatchIn(title) -> ReviewBlock.Compound
                    writeTarget.containsMatchIn(title.replace('_', ' ')) -> ReviewBlock.Risky
                    else -> null
                }
                !readTitle.matches(title) -> ReviewBlock.Unclear
                compoundTitle.containsMatchIn(title) -> ReviewBlock.Compound
                else -> null
            }
        }

        val preview = fields ?: return ReviewBlock.Incomplete
        if (body.isNullOrBlank() || body.length > 4000 || preview.size !in 1..6 || app.isEmpty() || slug.isEmpty() ||
            preview.any { it.value.isBlank() || it.value.length > 1000 }) return ReviewBlock.Incomplete
        for (words in listOf(app, slug, body) + preview.flatMap { listOf(it.label, it.value) }) textBlock(words)?.let { return it }
        if (!appSlug.matches(slug) || !app.reviewLabel(80) || preview.any { !it.label.reviewLabel(48) } ||
            preview.distinctBy { Normalizer.normalize(it.label, Normalizer.Form.NFKC).lowercase() }.size != preview.size) return ReviewBlock.Malformed

        return when {
            slug == "slack" && app == "Slack" -> ReviewBlock.Destination.takeUnless {
                title in slackTitles && preview.singleOrNull()?.let { it.label == "Channel" && channelTarget.matches(it.value) } == true
            }
            (slug == "gmail" && app == "Gmail") || (slug == "outlook" && app == "Outlook") -> ReviewBlock.Destination.takeUnless {
                title in mailTitles && preview.any { it.label == "To" } && preview.all { field ->
                    field.label == "Subject" || (field.label in listOf("To", "Cc", "Bcc") &&
                        field.value.split(',').all { emailTarget.matches(it.trim()) })
                }
            }
            !generic -> ReviewBlock.Destination
            else -> ReviewBlock.Money.takeIf { (listOfNotNull(app, slug, title, body, cardQuestion, decline) +
                preview.flatMap { listOf(it.label, it.value) }).any { toolRisk.containsMatchIn(Normalizer.normalize(it, Normalizer.Form.NFKC)) } }
        }
    }
    // Reuse Nod's idempotency key after a lost response, even across a restart.
    fun clientId(messageId: String, approved: Boolean) =
        UUID.nameUUIDFromBytes("approval:$messageId:$id:$approved".encodeToByteArray()).toString()

    fun label(approve: Boolean, task: Boolean = false) = when {
        generic -> if (approve) "Approve" else "Decline"
        !approve && task && fields == null -> "Skip this step"
        !approve -> decline?.takeIf { it in setOf("No", "Cancel", "Decline", "Skip", "Don’t send", "Don't send") } ?: "Cancel"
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
    fun expiryInstant(): Instant? = validUntil?.takeIf { it.length in 16..40 }?.let { raw ->
        runCatching { OffsetDateTime.parse(raw).toInstant().also { it.toEpochMilli() } }.getOrNull()
    }
    fun expired(now: Instant = Instant.now()): Boolean = validUntil != null &&
        (expiryInstant()?.let { !it.isAfter(now) } ?: true)
    fun isOpen(now: Instant = Instant.now()) = actionId.matches(id) && status == "open" && selectedOptionIds.isEmpty() && !expired(now)
    fun validFor(choices: Choices) = actionId.matches(id) && when (status) {
        "open", "cancelled", "superseded", "expired" -> selectedOptionIds.isEmpty()
        "selected", "fulfilled" -> selectedOptionIds.isEmpty() || choices.answer(selectedOptionIds, "") != null
        else -> false
    }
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
private fun ChoiceAnswer.validFor(choices: Choices) = (text == null || text.length <= MessageTextLimit) &&
    (if (choiceIds.isEmpty()) !text.isNullOrBlank() else choices.answer(choiceIds, "") != null)

private fun String.choiceText(max: Int) = length in 1..max && isNotBlank() && !controlChars.containsMatchIn(this)
@Serializable internal data class Choices(val options: List<Option>, val multiple: Boolean) {
    val valid get() = options.size in 1..6 && options.all {
        actionId.matches(it.id) && it.label.choiceText(120) && it.description?.choiceText(400) != false
    } && options.distinctBy { it.id.lowercase() }.size == options.size &&
        options.distinctBy { Normalizer.normalize(it.caption, Normalizer.Form.NFKC).lowercase() }.size == options.size

    fun answer(ids: List<String>, written: String): Answer? {
        if (!valid || ids.size > 6 || ids.distinct().size != ids.size || written.length > MessageTextLimit ||
            '\u0000' in written || written.clearsChat()) return null
        val selected = options.filter { it.id in ids }
        val custom = written.isNotBlank()
        if (selected.size != ids.size || (ids.isEmpty() && !custom)) return null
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
    !passed && !unsupported && approval == null && answerChoices == null && !pending &&
        it.text("type") == "pass" && card()?.type == "pass"
}?.text("botId")?.takeIf(artifactId::matches)

internal fun Home.mergeAround(page: List<Message>) = (messages + page)
    .filter { it.botId == botId && it.id !in hidden }
    .distinctBy { it.id }.sortedWith(compareBy(Message::createdAt, Message::id))
