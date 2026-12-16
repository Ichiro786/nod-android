package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable internal data class Attachment(val id: String, val name: String, val mimeType: String? = null) {
    val isAudio get() = mimeType?.startsWith("audio/") == true
}
@Serializable internal data class Suggestions(val tasks: List<Suggestion> = emptyList(), val intro: String = "")
@Serializable internal data class Suggestion(val title: String, val request: String? = null)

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
