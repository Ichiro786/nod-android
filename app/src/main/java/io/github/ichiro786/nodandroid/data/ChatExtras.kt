package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** How a chat attachment renders inline. */
internal enum class AttachmentKind { Image, Audio, File }

// Formats Android decodes natively; anything else opens in the preview sheet or saves.
private val inlineImages = setOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp")

/** True when [Attachment.id] is a Nod file id that /api/artifacts/:id can serve. Others are labels only. */
internal val Attachment.openable get() = wireUuid.matches(id)

internal fun Attachment.kind(): AttachmentKind {
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
    return when {
        !openable -> AttachmentKind.File
        mime in inlineImages -> AttachmentKind.Image
        isAudio -> AttachmentKind.Audio
        else -> AttachmentKind.File
    }
}

/** For the artifact preview and save sheet. Older attachments may omit size (-1). */
internal fun Attachment.file() = ArtifactFile(id, name, mimeType.orEmpty(), size ?: -1L)

/** The message a reply quotes. [author] and [excerpt] are null when that message isn't loaded on the phone. */
internal data class ReplyQuote(val id: String, val author: String?, val excerpt: String?)

internal fun Message.replyQuote(loaded: List<Message>, botName: String): ReplyQuote? {
    val id = replyToMessageId?.takeIf { it.isNotBlank() } ?: replyTo?.id ?: return null
    val target = loaded.find { it.id == id && it.botId == botId }
    val reference = replyTo?.takeIf { it.id == id }
    if (target?.computerOnly == true || target?.unsupported == true) return ReplyQuote(id, null, null)
    val author = when (target?.role ?: reference?.role) {
        "user" -> "You"
        "assistant" -> target?.speakerName?.takeIf { it.isNotBlank() } ?: botName
        else -> null
    }
    val excerpt = reference?.text?.takeIf { it.isNotBlank() }
    val line = (target?.issue?.title ?: excerpt?.let { failureExcerpt(it)?.title ?: it } ?: target?.displayText ?: target?.replyText)
        ?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
        ?: target?.approval?.cardQuestion ?: target?.approval?.title?.takeIf { it.isNotBlank() }
        ?: target?.attachments?.firstOrNull()?.name
    return ReplyQuote(id, author, line?.let { if (it.length > 140) it.take(139).trimEnd() + "…" else it })
}

/**
 * The user message that started [turn], to send again after the turn failed without a reply. The latest user
 * message with that turn id, or else the chat's last message when it is the user's and has no turn id yet.
 * Approval and question answers are never resent as plain text: their structured answer would be lost.
 */
internal fun retryMessage(turn: Turn?, messages: List<Message>): Message? {
    turn ?: return null
    val candidate = messages.lastOrNull { it.role == "user" && it.turnId == turn.id }
        ?: messages.lastOrNull()?.takeIf { it.role == "user" && it.turnId == null }
        ?: return null
    val answers = candidate.replyToMessageId?.let { id ->
        messages.find { it.id == id }?.let { it.approval != null || it.answerChoices != null } ?: true
    } == true
    if (answers || candidate.interaction != null || candidate.choiceAnswer != null || candidate.unsupported || (candidate.text.isBlank() && candidate.attachments.isEmpty())) return null
    return candidate
}

/** `/api/messages/around/:id` returns `{messages: [...]}`; a bare array is accepted too. */
internal fun aroundMessages(raw: String): List<Message> {
    val element = wire.parseToJsonElement(raw)
    return wire.decodeFromJsonElement((element as? JsonObject)?.get("messages") ?: element)
}

internal fun Message.reactionActors(): Map<String, List<String>> {
    val actors = reactions.associate { it.actor to it.reaction }.toMutableMap()
    reaction?.let { actors["user"] = it }
    return actors.entries.groupBy({ it.value }, { it.key })
}

internal fun Message.withMyReaction(value: String?) = copy(
    reaction = value,
    reactions = reactions.filterNot { it.actor == "user" } + listOfNotNull(value?.let { Reaction("user", it) }),
)
