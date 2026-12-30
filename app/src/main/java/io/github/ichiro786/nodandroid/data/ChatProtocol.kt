package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable internal data class Attachment(val id: String, val name: String, val mimeType: String? = null,
    val size: Long? = null, val source: String? = null, val version: JsonObject? = null) {
    val isAudio get() = mimeType?.startsWith("audio/") == true
}
@Serializable internal data class Suggestions(
    val tasks: List<Suggestion> = emptyList(), val intro: String = "",
    val apps: List<String> = emptyList(), val offer: Boolean = false, val connected: Boolean? = null,
)
@Serializable internal data class Suggestion(
    val title: String, val request: String? = null, val id: String = "",
    val source: String = "web", val kind: String? = null, val daily: Boolean = false,
    val pitch: String? = null, val origin: String? = null,
) {
    /** Only the details the host's task cards show: the source when it isn't plain web research, and repeats. */
    val detail: String get() = listOfNotNull(
        source.takeIf { it.isNotBlank() && it != "web" },
        "Repeats".takeIf { kind == "ongoing" },
    ).joinToString(" · ")
    val repeats get() = kind == "ongoing"
}

@Serializable internal data class Bot(
    val id: String = "",
    val name: String = "",
    val job: String = "",
    val instructions: String = "",
    val status: String = "idle",
    val model: JsonObject? = null,
) {
    fun changes(choice: ModelSelection? = null) = buildJsonObject {
        put("name", name.trim())
        if (id.isNotEmpty()) {
            put("job", job.trim())
            put("instructions", instructions.trim())
        }
        if (choice != null && choice != model.selection()) put("model", choice.payload())
    }
}

internal fun Home.payload(
    text: String, id: String, reply: String?, files: List<Attachment> = emptyList(),
    extra: JsonObjectBuilder.() -> Unit = {},
) = buildJsonObject {
    put("text", text)
    putJsonArray("attachmentIds") { files.forEach { add(it.id) } }
    put("clientMessageId", id)
    put("threadId", thread)
    if (botId != null) put("botId", botId) else put("chatClearedAt", JsonPrimitive(cleared))
    if (reply != null) put("replyToMessageId", reply)
    extra()
}

// A message's scheduleId marks a schedule being saved. Runs carry the actual delivery ID.
internal fun Home.briefSchedules() = schedules.filter {
    it.botId == botId && (it.title.contains("morning brief", true) || it.prompt.contains("morning brief", true))
}

internal fun Home.briefMessages(): Set<String> {
    val briefs = briefSchedules()
    val ids = briefs.map { it.id }.toSet()
    return (briefs.mapNotNull { it.lastRun } + runs.filter { it.scheduleId in ids })
        .mapNotNull { it.messageId }.toSet()
}

// Presentation cards (Message.card, ChatCard, CardRow, Picture, artifactId) live in PresentationCards.kt.

// src/web/components/bot-mentions.tsx and src/shared/bot-mentions.ts.
// Explicit picks pin an identity. Nod resolves ordinary typed mentions and Markdown itself.
private val picker = Regex("""(?:^|\s|\()@([^@\n]{0,40})$""")
internal fun mentionStart(text: String, cursor: Int): Int? {
    if (cursor !in 1..text.length) return null
    val before = text.substring(0, cursor)
    if (before.count { it == '`' } % 2 != 0 || before.split("~~~").size % 2 == 0) return null
    return picker.find(before)?.let { cursor - it.groupValues[1].length - 1 }
}

internal fun validMentions(text: String, pins: List<BotMention>, bots: List<Bot>) = pins.filter { pin ->
    val after = pin.offset + 1 + pin.name.length
    text.startsWith("@${pin.name}", pin.offset) && text.getOrNull(after)?.let { it == '_' || it.isLetterOrDigit() } != true &&
        bots.any { it.id == pin.botId && it.name == pin.name }
}.distinctBy { it.offset }.take(100)

internal fun PhoneOffer.answer(choice: String): JsonObject? {
    if (choice != "not_now" && (choice !in channels || choice !in setOf("telegram", "whatsapp"))) return null
    return buildJsonObject { put("choice", choice) }
}

// Only inbox messages already synchronized to this chat. Never display raw schedule previews.
internal fun Home.inbox(): List<Message> {
    val deliveries = runs.mapNotNull { it.messageId }.toSet() + firstBriefIds
    return messages.asReversed().filter {
        it.botId == botId && it.role == "assistant" && it.id !in hidden && it.turnId !in verification &&
            it.id !in answered && (it.pending || it.id in deliveries)
    }.sortedByDescending { it.pending }
}

// Voice and destructive controls still use canSend. Plain follow-ups enter the ordered outbox.
internal val Home.canQueue get() = online && outgoing.none { it.id !in failedSends && it.text.clearsChat() }

internal fun Home.sendResult(id: String, failure: String?): Home {
    val pending = outgoing.find { it.id == id } ?: return this
    if (failure != null) return copy(failedSends = failedSends + id, failures = failures + (id to failure))
    // POST can finish before the next snapshot. Keep the optimistic row under its original lazy key.
    // Clear returns no timestamp. Only the next snapshot can authorize follow-ups.
    if (pending.text.clearsChat()) return this
    val visible = messages.none { it.id == id }
    return copy(outgoing = outgoing - pending, messages = if (visible) messages + pending else messages,
        failedSends = failedSends - id, failures = failures - id)
}

/** A saved row can be in the outbox again. An old snapshot is not an ACK of that retry. */
internal fun Home.retryInFlight(id: String) = id in submitting && messages.any { it.id == id }

internal fun Home.retryTarget(message: Message) = messages.singleOrNull {
    online && it.id == message.id && it.botId == botId && it.role == "user" && it.id !in hidden &&
        it.id !in submitting && it.text == message.text && it.attachments == message.attachments
}

// A successful idempotent POST may just acknowledge the old message. Only host activity proves a rerun.
internal fun Home.finishReplay(id: String, reason: String?): Home = copy(
    outgoing = outgoing.filterNot { it.id == id }, submitting = submitting - id,
    failures = failures + (id to (reason ?: "Retry requested. Your computer may skip a message it already received.")),
)
