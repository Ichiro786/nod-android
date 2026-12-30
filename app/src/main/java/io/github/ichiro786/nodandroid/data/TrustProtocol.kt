package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val NoteLimit = 4000
internal const val RulesLimit = 4000
internal const val SkillImportLimit = 100_000
internal val memoryAreas = linkedMapOf(
    "about" to "About you", "preferences" to "Preferences", "people" to "People",
    "routines" to "Routines", "lessons" to "Lessons",
)
internal val memoryStages = linkedMapOf(
    "stated" to "Confirmed", "observed" to "Learned", "tentative" to "Mentioned once", "archive" to "Let go",
)

@Serializable
internal data class MemoryView(
    val saving: Boolean, val sensitive: Boolean,
    val notes: List<MemoryNote>, val archive: List<ArchivedNote> = emptyList(),
    val skills: List<LearnedSkill> = emptyList(), val addedSkills: List<AddedSkill> = emptyList(), val skillArchive: List<ArchivedSkill> = emptyList(),
    val imported: ImportResult? = null,
) {
    fun matchingNotes(query: String, area: String?, stage: String?) = notes.filter {
        (area == null || it.area == area) && (stage == null || it.status == stage) &&
            it.text.contains(query.trim(), ignoreCase = true)
    }
}

@Serializable
internal data class MemoryNote(
    val path: String, val area: String, val text: String, val status: String, val updated: String,
    val expires: String? = null, val learnedFrom: String? = null, val sources: List<MemorySource> = emptyList(),
)

@Serializable internal data class MemorySource(val channel: String? = null, val at: String? = null)
@Serializable internal data class ArchivedNote(
    val path: String, val area: String, val text: String, val archived: String, val reason: String,
)
@Serializable internal data class ImportedNote(val area: String, val text: String)
@Serializable internal data class ImportResult(val added: Int, val existing: Int, val skipped: Int)

@Serializable internal data class LearnedSkill(
    val name: String, val description: String, val body: String, val stale: Boolean = false,
)
@Serializable internal data class ArchivedSkill(
    val name: String, val description: String, val body: String, val archived: String,
)
@Serializable internal data class SkillVersion(val version: Int, val description: String, val body: String, val updated: String)
@Serializable internal data class SkillHistory(val history: List<SkillVersion> = emptyList())
@Serializable internal data class AddedSkill(
    val name: String, val description: String, val body: String, val source: String,
    val inUse: Boolean, val hash: String,
)
@Serializable internal data class AddedSkillPreview(
    val name: String, val description: String, val body: String, val source: String, val hash: String,
    val notes: List<String>, val warnings: List<String>, val leftOut: List<String>,
    val replaces: ReplacedSkill? = null,
)
@Serializable internal data class ReplacedSkill(val description: String, val body: String, val source: String)
@Serializable internal data class LocalSkill(
    val path: String, val name: String? = null, val added: Boolean = false, val problem: String? = null,
)

internal data class SkillSource(val field: String, val value: String) {
    fun payload(hash: String? = null) = buildJsonObject {
        put(field, value)
        if (hash != null) put("hash", hash)
    }
}

@Serializable internal data class TrustPreferences(val rules: String)
internal fun rulesPatch(rules: String) = buildJsonObject {
    require(rules.length <= RulesLimit)
    put("rules", rules)
}

@Serializable internal data class VaultStatus(
    val kind: String, val id: String, val label: String, val origin: String? = null,
    val brand: String? = null,
    @kotlinx.serialization.SerialName("last4") private val last4Raw: String? = null,
    val unreadable: Boolean = false,
) {
    val last4: String? get() = last4Raw?.takeIf { it.matches(Regex("[0-9]{4}")) }
    val displayTitle get() = if (kind == "card" && brand?.isNotBlank() == true &&
        last4 != null) "$brand ending $last4" else label
    override fun toString() =
        "VaultStatus(kind=$kind, id=$id, label=$label, origin=$origin, brand=$brand, last4=$last4, unreadable=$unreadable)"
}

private val headingPattern = Regex("^#{1,6}\\s+(.+?)[\\s:#]*$")
private val bulletPattern = Regex("^(?:[-*•]|\\d+[.)])\\s+(.*\\S)")
private val spaces = Regex("\\s+")
private val exportExpiry = Regex(""" \(until [0-9]{4}-[0-9]{2}-[0-9]{2}\)$""")
private val markdownEscape = Regex("""\\([\\`*_\[\]<>|~#])""")

internal fun parseNoteImport(source: String): List<ImportedNote> {
    val exported = source.lineSequence().any { it.trim() == "# What Nod remembers about you" }
    var include = !exported
    var area = "about"
    val rows = source.lineSequence().mapNotNull { row ->
        val heading = headingPattern.matchEntire(row)?.groupValues?.get(1)
        if (heading != null) {
            if (exported && row.startsWith("## ")) {
                include = heading == "Confirmed" || heading == "Learned" || heading == "Mentioned once"
                area = "about"
            } else if (include) {
                area = memoryAreas.entries.firstOrNull {
                    heading.equals(it.key, true) || heading.equals(it.value, true)
                }?.key ?: "about"
            }
            return@mapNotNull null
        }
        if (!include) return@mapNotNull null
        val bullet = bulletPattern.matchEntire(row.trimEnd())
        if (exported && bullet == null) return@mapNotNull null
        val contents = bullet?.groupValues?.get(1) ?: row
        val text = (if (exported) markdownEscape.replace(contents.replace(exportExpiry, ""), "$1") else contents)
            .replace(spaces, " ").trim()
        if (text.isEmpty() || text.startsWith("```") || text.length > NoteLimit) null
        else (bullet != null) to ImportedNote(area, text)
    }.toList()
    val hasBullets = rows.any { it.first }
    return rows.filter { it.first || !hasBullets }.map { it.second }
}
