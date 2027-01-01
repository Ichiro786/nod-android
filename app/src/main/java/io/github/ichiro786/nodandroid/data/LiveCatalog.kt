package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*

/** [name] goes on the wire. Replicated voices use an opaque ID, so people see [label]. */
internal data class LiveVoice(val name: String, val style: String, val label: String = name) {
    val custom get() = name.startsWith("voice_")
}

internal val builtInVoices = """
    Zephyr Bright, Puck Upbeat, Charon Informative, Kore Firm, Fenrir Excitable, Leda Youthful,
    Orus Firm, Aoede Breezy, Callirrhoe Easy-going, Autonoe Bright, Enceladus Breathy, Iapetus Clear,
    Umbriel Easy-going, Algieba Smooth, Despina Smooth, Erinome Clear, Algenib Gravelly, Rasalgethi Informative,
    Laomedeia Upbeat, Achernar Soft, Alnilam Firm, Schedar Even, Gacrux Mature, Pulcherrima Forward,
    Achird Friendly, Zubenelgenubi Casual, Vindemiatrix Gentle, Sadachbia Lively, Sadaltager Knowledgeable, Sulafat Warm
""".split(',').map { LiveVoice(it.trim().substringBefore(' '), it.trim().substringAfter(' ')) }

// IDs from ai.google.dev on 2027-01-01. Used only when the key's own list can't be read.
internal val fallbackModels = listOf("gemini-3.8-live", "gemini-live-1", "gemini-4-live",
    "gemini-3.1-flash-live-preview", "gemini-2.5-flash-native-audio-preview-12-2025")
private val builtInNames = builtInVoices.map { it.name }.toSet()
private val extendedVoices = Regex("gemini-(?:live-1|4-live)(?:-.*)?")

internal data class LiveCatalog(val models: List<String> = fallbackModels, val voices: List<LiveVoice> = builtInVoices) {
    fun model(previous: String?) = models.firstOrNull { it == previous } ?: models.first()
    /** Only Gemini Live 1 and 4 Live accept the extended library and replicated voices. */
    fun voicesFor(model: String): List<LiveVoice> = if (!extendedVoices.matches(model)) builtInVoices
        else (voices.filter { it.custom } + builtInVoices + voices.filter { !it.custom && it.name !in builtInNames }).distinctBy { it.name }
    fun voice(previous: String?, model: String) = voicesFor(model).let { usable ->
        usable.firstOrNull { it.name == previous } ?: usable.first { it.name == "Kore" }
    }

    fun encode() = buildJsonObject {
        putJsonArray("models") { models.forEach { add(it) } }
        putJsonArray("voices") { voices.forEach { addJsonObject { put("id", it.name); put("style", it.style); put("display_name", it.label) } } }
    }.toString()

    companion object {
        fun cached(raw: String?): LiveCatalog = runCatching {
            val obj = Json.parseToJsonElement(requireNotNull(raw)).jsonObject
            LiveCatalog(obj.getValue("models").jsonArray.map { it.jsonPrimitive.content }.filter(::validModel)
                .ifEmpty { fallbackModels }, parseVoices(obj).ifEmpty { builtInVoices })
        }.getOrDefault(LiveCatalog())
    }
}

private fun JsonElement?.text() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.ifBlank { null }
private fun validModel(id: String) = id.matches(Regex("[A-Za-z0-9._-]{1,160}")) &&
    listOf("transcribe", "translate", "duplex", "tts").none { id.contains(it, true) }
// Plain 3.8 Live is the requested default. Extended thinking answers later, so it is never chosen automatically.
private fun tier(id: String) = when {
    "thinking" in id -> 4
    id == "gemini-3.8-live" || id.startsWith("gemini-3.8-flash-live") -> 0
    "native-audio" in id -> 2
    "live" in id -> 1
    else -> 3
}
private val version = Regex("""gemini-(\d+)(?:\.(\d+))?""")
private fun component(id: String, index: Int) = version.find(id)?.groupValues?.get(index)?.toIntOrNull() ?: 0

internal fun parseLiveModels(root: JsonElement): List<String> {
    val rows = (root as? JsonObject)?.get("models") as? JsonArray ?: return emptyList()
    return rows.mapNotNull { row ->
        val item = row as? JsonObject ?: return@mapNotNull null
        val methods = item["supportedGenerationMethods"] as? JsonArray ?: return@mapNotNull null
        if (methods.none { it.text().equals("bidiGenerateContent", true) }) return@mapNotNull null
        item["name"].text()?.removePrefix("models/")?.takeIf(::validModel)
    }.distinct().sortedWith(compareBy<String>(::tier).thenBy { "preview" in it }.thenByDescending { component(it, 1) }
        .thenByDescending { component(it, 2) }.thenByDescending { "latest" in it }.thenByDescending { it })
}

internal fun parseVoices(root: JsonElement): List<LiveVoice> {
    val rows = when (root) {
        is JsonArray -> root.toList()
        is JsonObject -> listOf("voices", "prebuiltVoices", "customVoices").flatMap { (root[it] as? JsonArray).orEmpty() }
        else -> emptyList()
    }
    return rows.mapNotNull { row ->
        val obj = row as? JsonObject
        // Google doesn't accept designed voices in Live sessions.
        if (obj?.get("type").text().equals("prompted", true)) return@mapNotNull null
        val name = (obj?.get("id").text() ?: obj?.get("voiceName").text() ?: obj?.get("name").text() ?: row.text())
            ?.removePrefix("voices/") ?: return@mapNotNull null
        if (!name.matches(Regex("""[\p{L}\p{N}._ ()-]{1,100}"""))) return@mapNotNull null
        val traits = listOf("persona", "gender", "accent").mapNotNull { obj?.get(it).text() }.joinToString(" · ")
        val style = obj?.get("style").text() ?: builtInVoices.find { it.name == name }?.style
            ?: traits.ifBlank { null } ?: obj?.get("description").text()
            ?: if (name.startsWith("voice_")) "Your voice" else "Voice"
        LiveVoice(name, style.take(80), (obj?.get("display_name").text() ?: obj?.get("displayName").text() ?: name).take(60))
    }.distinctBy { it.name }
}
