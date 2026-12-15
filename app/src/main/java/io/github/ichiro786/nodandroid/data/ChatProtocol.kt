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

internal val artifactId = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
internal data class Picture(val id: String, val alt: String)
internal data class CardRow(
    val label: String, val detail: String = "", val value: String = "",
    val highlight: Boolean = false, val picture: Picture? = null,
)
internal data class ChatCard(val title: String, val caption: String?, val columns: List<CardRow>, val note: String?)

private fun JsonObject.picture() = text("artifactId")?.takeIf(artifactId::matches)?.let {
    Picture(it, text("alt").orEmpty())
}

private fun JsonObject.field() = text("label")?.let { label ->
    text("value")?.let { CardRow(label, text("sub").orEmpty(), it) }
}

internal fun Message.card(): ChatCard? {
    val visual = presentation as? JsonObject ?: return null
    if (visual["version"] != JsonPrimitive(1)) return null
    val title = visual.text("title") ?: return null
    val items = visual.objects("items")
    val rows = when (visual.text("type")) {
        "image" -> listOfNotNull(visual.picture()?.let { CardRow(it.alt, picture = it) })
        "items" -> items.mapNotNull { item ->
            val status = (item["status"] as? JsonObject)?.text("label")
            val facts = item.objects("facts").mapNotNull { it.field()?.run { "$label · $value" } }
            val detail = listOfNotNull(item.text("sub"), item.text("detail"), item.text("warning")) + facts
            CardRow(item.text("title") ?: return@mapNotNull null, detail.joinToString("\n"),
                listOfNotNull(status, item.text("badge"), item.text("value"), item.text("valueSub")).joinToString(" · "),
                status != null, (item["image"] as? JsonObject)?.picture())
        }
        "schedule" -> items.mapNotNull { item ->
            val time = listOfNotNull(item.text("start"), item.text("end")).joinToString(" – ")
            CardRow(item.text("title") ?: return@mapNotNull null, item.text("detail").orEmpty(),
                listOfNotNull(item.text("day"), time).joinToString(" · "), true)
        }
        "facts" -> buildList {
            (visual["status"] as? JsonObject)?.text("label")?.let { add(CardRow(it, highlight = true)) }
            addAll((visual.objects("stats") + items).mapNotNull { it.field() })
            (visual["reference"] as? JsonObject)?.field()?.let { add(it) }
            (visual["action"] as? JsonObject)?.let { action ->
                action.text("url")?.let { add(CardRow(action.text("label") ?: "Details", it)) }
            }
        }
        "compare" -> (visual["columns"] as? JsonArray).orEmpty().mapIndexedNotNull { index, column ->
            val obj = column as? JsonObject
            val label = obj?.text("label") ?: (column as? JsonPrimitive)?.contentOrNull ?: return@mapIndexedNotNull null
            val values = visual.objects("rows").mapNotNull { row ->
                val value = (row["values"] as? JsonArray)?.getOrNull(index) as? JsonPrimitive
                value?.contentOrNull?.let { row.text("label").orEmpty() + " · " + it }
            }
            val winner = visual["winner"] == JsonPrimitive(index)
            CardRow(label, values.joinToString("\n"), if (winner) "Top pick" else "", winner,
                (obj?.get("image") as? JsonObject)?.picture())
        }
        else -> return null
    }
    return if (rows.isEmpty()) null else ChatCard(title, visual.text("caption"), rows, visual.text("note"))
}
