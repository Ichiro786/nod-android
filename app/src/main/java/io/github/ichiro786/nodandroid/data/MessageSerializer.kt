package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*

/** A broken agent card must not reject its siblings, or silently become a different action.
 * The outer envelope is extensible, the four action objects are closed host contracts.
 * In particular, do not coerce a null/quoted boolean or drop an invalid interaction.
 */
@OptIn(ExperimentalSerializationApi::class)
internal object MessageSerializer : KSerializer<Message> {
    private val delegate get() = Message.generatedSerializer()
    override val descriptor get() = delegate.descriptor
    override fun serialize(encoder: Encoder, value: Message) = delegate.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): Message {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)
        val raw = decoder.decodeJsonElement() as? JsonObject ?: return Message("", "unsupported")
        if (raw.hasCardShape()) {
            try {
                return decoder.json.decodeFromJsonElement(delegate, raw)
            } catch (_: IllegalArgumentException) {
                // Malformed nested value. Never deserialize the rest as a sendable request.
            }
        }
        val id = raw.text("id").orEmpty()
        val bot = raw.text("botId")
        if (raw.text("role") != "assistant" || !actionId.matches(id) ||
            (raw["botId"] != null && raw["botId"] != JsonNull && bot == null)) return Message(id, "unsupported", botId = bot)
        val approval = raw["approval"]?.let {
            Approval("", "pending", (it as? JsonObject)?.text("title")?.take(160).orEmpty())
        }
        return Message(id, "assistant", raw.text("text").orEmpty().take(MessageTextLimit), botId = bot,
            createdAt = raw.text("createdAt").orEmpty(), turnId = raw.text("turnId"), approval = approval,
            answerChoices = if (approval == null) Choices(emptyList(), false) else null,
            answerChoicesPending = raw["answerChoicesPending"] == JsonPrimitive(true))
    }
}

private fun JsonElement.shape(vararg keys: String) = this is JsonObject &&
    all { (key, value) -> key in keys && value != JsonNull }
private fun JsonElement.isBoolean() = this == JsonPrimitive(true) || this == JsonPrimitive(false)
private fun JsonElement.smallList() = this is JsonArray && size <= 6

private fun JsonObject.hasCardShape(): Boolean {
    this["answerChoicesPending"]?.let { if (!it.isBoolean()) return false }
    this["answerChoices"]?.let { ask ->
        if (ask !is JsonObject || !ask.shape("options", "multiple") || ask["multiple"]?.isBoolean() != true) return false
        val rows = ask["options"] as? JsonArray ?: return false
        if (!rows.smallList() || rows.any { !it.shape("id", "label", "description") }) return false
    }
    this["approval"]?.let { approval ->
        if (approval !is JsonObject || !approval.shape("id", "state", "title", "app", "slug", "fields", "body",
                "decline", "cardQuestion", "bodyCut", "failure", "reason", "trustCheck") ||
            approval["bodyCut"]?.isBoolean() == false) return false
        approval["fields"]?.let { rows ->
            if (rows !is JsonArray || !rows.smallList() || rows.any { !it.shape("label", "value") }) return false
        }
    }
    this["interaction"]?.let { action ->
        if (action !is JsonObject || !action.shape("id", "status", "selectedOptionIds", "validUntil") ||
            action["selectedOptionIds"]?.smallList() == false) return false
    }
    this["choiceAnswer"]?.let { answer ->
        if (answer !is JsonObject || !answer.shape("choiceIds", "text") || answer["choiceIds"]?.smallList() != true) return false
    }
    return true
}
