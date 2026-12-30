package io.github.ichiro786.nodandroid.data

import java.io.IOException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

internal class SkillAlreadyCurrent : IOException()

internal class TrustRepository(private val api: NodApi) {
    private val iconClient = vaultIconClient(api.pair)
    private val iconCache = object : LinkedHashMap<String, ByteArray?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray?>?) = size > 64
    }

    internal fun paymentApi(): NodApi = api

    suspend fun memory() = api.get<MemoryView>("memory")
    suspend fun saveLogin(body: JsonObject) {
        require(body.safeValues() && "password" in body)
        api.request("vault", body)
    }

    suspend fun importLogins(body: JsonObject): VaultImportResult {
        require(body.safeValues() && "logins" in body)
        return wire.decodeFromString(api.request("vault/import", body))
    }

    suspend fun saveCard(body: JsonObject) {
        require(body.safeValues() && body.text("kind") == "card" && "cardNumber" in body)
        api.request("vault", body)
    }

    suspend fun vaultDetails(id: String) = wire.decodeFromString<VaultDetails>(api.request("vault/${id.vaultId()}/details", buildJsonObject {}))

    /** Revealing is recorded on the host, which is why it is a request and never part of a list. */
    suspend fun password(id: String) = reveal("vault/${id.vaultId()}/password", "password")
    suspend fun cardNumber(id: String) = reveal("vault/${id.vaultId()}/card-number", "cardNumber")
    private suspend fun reveal(path: String, field: String) =
        VaultSecret(requireNotNull(wire.decodeFromString<JsonObject>(api.request(path, buildJsonObject {})).text(field)))

    suspend fun updateVault(id: String, body: JsonObject) {
        require(body.safeValues())
        api.request("vault/${id.vaultId()}", body, "PATCH")
    }

    suspend fun removeVault(id: String) { api.request("vault/${id.vaultId()}", method = "DELETE") }

    suspend fun vault() = api.get<List<VaultStatus>>("vault").filter { it.kind == "login" || it.kind == "card" }
    suspend fun vaultActivity(cursor: LedgerCursor? = null, origin: String? = null, item: String? = null) =
        api.get<VaultActivityPage>(vaultActivityPath(cursor, origin, item))

    suspend fun vaultIcon(id: String): ByteArray? {
        if (!wireUuid.matches(id)) return null
        synchronized(iconCache) {
            if (iconCache.containsKey(id)) return iconCache[id]
        }
        val bytes = fetchVaultIconBytes(iconClient, api.pair, id)
        synchronized(iconCache) {
            iconCache[id] = bytes
        }
        return bytes
    }

    suspend fun preferences() = api.get<TrustPreferences>("preferences")
    suspend fun saveRules(rules: String) = send<TrustPreferences>("preferences", rulesPatch(rules), "PATCH")

    suspend fun memorySettings(setting: String, enabled: Boolean) =
        change("", buildJsonObject { put(setting, enabled) }, "PATCH")

    suspend fun addNote(area: String, text: String, expires: String?) = change("/notes", buildJsonObject {
        put("area", area)
        put("text", text.trim())
        expires?.let { put("expires", it) }
    })

    suspend fun editNote(note: MemoryNote, text: String, expires: String?, confirm: Boolean) =
        change("/notes/${note.path.notePath()}", buildJsonObject {
            if (text.trim() != note.text) put("text", text.trim())
            if (expires != note.expires) put("expires", expires?.let(::JsonPrimitive) ?: JsonNull)
            if (confirm) put("confirm", true)
        }, "PATCH")

    suspend fun archiveNote(note: MemoryNote) = change("/notes/${note.path.notePath()}/archive")
    suspend fun forgetNote(note: MemoryNote) = change("/notes/${note.path.notePath()}", method = "DELETE")
    suspend fun archivedNote(note: ArchivedNote, restore: Boolean) =
        change(if (restore) "/archive/restore" else "/archive/forget", buildJsonObject {
            put("path", note.path.notePath())
            put("archived", note.archived)
        })

    suspend fun importNotes(notes: List<ImportedNote>) = change("/import", noteImportPayload(notes))

    suspend fun exportNotes(open: () -> java.io.OutputStream?) = api.exportMemory(open)

    suspend fun createSkill(title: String, description: String, body: String) =
        change("/skills", skillContent(description, body, title))

    suspend fun editSkill(name: String, description: String, body: String) =
        change("/skills/${name.slug()}", skillContent(description, body), "PATCH")

    suspend fun removeSkill(name: String) = change("/skills/${name.slug()}", method = "DELETE")
    suspend fun skillHistory(name: String) = api.get<SkillHistory>("memory/skills/${name.slug()}/history")
    suspend fun restoreVersion(name: String, version: Int) =
        change("/skills/${name.slug()}/restore", buildJsonObject { put("version", version) })

    suspend fun archivedSkill(skill: ArchivedSkill, restore: Boolean) =
        change(if (restore) "/skill-archive/restore" else "/skill-archive/forget", buildJsonObject {
            put("name", skill.name.slug())
            put("archived", skill.archived)
        })

    suspend fun localSkills() = api.get<List<LocalSkill>>("memory/added-skills/local")
    suspend fun preview(source: SkillSource) = send<AddedSkillPreview>("memory/added-skills/preview", source.payload())
    suspend fun addSkill(source: SkillSource, preview: AddedSkillPreview) =
        change("/added-skills", source.payload(preview.hash))

    suspend fun confirmSkill(skill: AddedSkill) = change("/added-skills/${skill.name.slug()}/confirm",
        buildJsonObject { put("hash", skill.hash) })

    suspend fun removeAddedSkill(name: String) = change("/added-skills/${name.slug()}", method = "DELETE")

    private suspend fun change(path: String, body: JsonObject? = null, method: String = "POST") =
        send<MemoryView>("memory$path", body, method)

    private suspend inline fun <reified T> send(path: String, body: JsonObject?, method: String = "POST"): T {
        require(body == null || body.safeValues())
        require(body == null || body.fitsTrustRequest())
        return wire.decodeFromString(api.request(path, body, method))
    }

    private fun JsonElement.safeValues(): Boolean = when (this) {
        is JsonObject -> values.all { it.safeValues() }
        is JsonArray -> all { it.safeValues() }
        is JsonPrimitive -> !isString || api.pair.safeInput(content)
    }
}

private val trustSlug = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
private fun String.vaultId() = java.util.UUID.fromString(this).toString()
private fun String.slug() = also { require(trustSlug.matches(it) && it.length <= 64) }
private fun String.notePath() = also {
    require(it.count { char -> char == '/' } == 1 && it.substringBefore('/') in memoryAreas)
    it.substringAfter('/').slug()
}

private fun skillContent(description: String, body: String, title: String? = null) = buildJsonObject {
    title?.let { put("title", it.trim()) }
    put("description", description.trim())
    put("body", body.trim())
}

internal fun noteImportPayload(notes: List<ImportedNote>) = buildJsonObject {
    put("notes", wire.encodeToJsonElement(notes))
}

internal fun JsonObject.fitsTrustRequest() = wire.encodeToString(this).toByteArray().size <= 256 * 1024
