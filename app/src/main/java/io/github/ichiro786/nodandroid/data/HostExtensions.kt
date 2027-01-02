package io.github.ichiro786.nodandroid.data

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Opt-in contracts. A host version, an HTTP 200, or a link in a message is never an advertisement. */
internal enum class Extension(val key: String, val title: String) {
    Messages("message-revisions-v1", "Edit, delete and regenerate"),
    Grants("bot-grants-v1", "MCP access by bot"),
    Private("thread-memory-v1", "Private thread memory"),
    Files("file-exclusions-v1", "Exclude a folder"),
    Apps("desktop-exclusions-v1", "Exclude a desktop app"),
    Issues("proactive-v1", "Check-ins and snooze"),
    Push("push-refresh-v1", "Remote wake-ups"),
}

internal fun JsonObject.offers(feature: Extension) = (get("androidCapabilities") as? JsonArray)?.contains(JsonPrimitive(feature.key)) == true
internal fun Home.offers(feature: Extension) = online && wireUuid.matches(thread) && context.configuration.offers(feature)

/** Owner authentication is distinct from Google app connections. No supported Android exchange yet. */
internal enum class GoogleOwnerAccess { Offline, NotOffered, RequiresClientUpdate }

internal fun Home.googleOwnerAccess(): GoogleOwnerAccess {
    if (!online) return GoogleOwnerAccess.Offline
    val capabilities = context.configuration["androidCapabilities"] as? JsonArray
    return if (capabilities?.contains(JsonPrimitive("owner-google-oauth-v1")) == true)
        GoogleOwnerAccess.RequiresClientUpdate else GoogleOwnerAccess.NotOffered
}

internal enum class RevisionAction(val title: String) { Edit("Edit"), Delete("Delete"), Regenerate("Regenerate") }
internal fun Home.canRevise(message: Message, action: RevisionAction): Boolean {
    if (!offers(Extension.Messages) || message.botId != botId || message.id in hidden || message.id in submitting ||
        message.revision == null || message.revision < 0 || !wireUuid.matches(message.id) || verification.isNotEmpty() ||
        message.unsupported || message.pending || message.approval != null || message.cardChoice || message.cardAnswer ||
        message.choiceAnswer != null || message.interaction != null || message.presentation != null || message.answerChoices != null ||
        messages.none { it == message } || working || sending) return false
    return when (action) {
        RevisionAction.Regenerate -> message.role == "assistant" && message.turnId?.let(wireUuid::matches) == true
        RevisionAction.Edit -> message.role == "user" && message.attachments.isEmpty() && message.mentions.isNullOrEmpty()
        RevisionAction.Delete -> message.role == "user"
    }
}

@Serializable internal data class GrantSet(val botId: String, val revision: Long, val services: List<String>, val available: List<String>)
@Serializable internal data class PrivateNotes(val threadId: String, val revision: Long, val notes: List<String>, val scope: String)
@Serializable internal data class ProactiveIssue(val id: String, val title: String, val actions: List<String>)
@Serializable private data class IssueList(val issues: List<ProactiveIssue>)

/** Fixed paths only. Never accept a server-supplied URL or silently fall back to global memory. */
internal class HostExtensions(private val api: NodApi, private val current: () -> Home) {
    private val thread = current().thread
    private fun requireFeature(feature: Extension): Home = current().also {
        check(it.thread == thread && it.offers(feature) && it.origin == api.pair.origin)
    }

    private suspend fun write(feature: Extension, path: String, body: JsonObject, method: String = "POST") {
        requireFeature(feature)
        require(api.pair.safeInput(body.toString()))
        val result = wire.decodeFromString<JsonObject>(api.request(path, body, method))
        requireFeature(feature)
        check(result["ok"] == JsonPrimitive(true))
    }

    suspend fun revise(message: Message, action: RevisionAction, text: String = "") {
        val home = requireFeature(Extension.Messages)
        require(home.canRevise(message, action))
        val body = buildJsonObject {
            put("expectedRevision", checkNotNull(message.revision))
            if (action == RevisionAction.Edit) {
                require(text.isNotBlank() && text.length <= MessageTextLimit && !text.clearsChat())
                put("text", text)
            }
        }
        when (action) {
            RevisionAction.Regenerate -> write(Extension.Messages, "turns/${message.turnId}/regenerate", body)
            RevisionAction.Edit -> write(Extension.Messages, "messages/${message.id}", body, "PATCH")
            RevisionAction.Delete -> write(Extension.Messages, "messages/${message.id}", body, "DELETE")
        }
    }

    private fun grantsPath(bot: String): String {
        require(wireUuid.matches(bot) && requireFeature(Extension.Grants).bots.any { it.id == bot })
        return "bots/$bot/grants"
    }
    suspend fun grants(bot: String) = api.get<GrantSet>(grantsPath(bot)).also {
        grantsPath(bot)
        require(it.botId == bot && it.revision >= 0 && it.available.distinct() == it.available && it.available.containsAll(it.services))
    }
    suspend fun saveGrants(grants: GrantSet, ids: Set<String>) {
        require(grants.revision >= 0 && grants.available.containsAll(ids))
        write(Extension.Grants, grantsPath(grants.botId), buildJsonObject {
            put("expectedRevision", grants.revision)
            putJsonArray("services") { ids.sorted().forEach { add(it) } }
        }, "PUT")
    }

    private fun checkScope(value: PrivateNotes) {
        requireFeature(Extension.Private)
        require(value.scope == "thread" && value.threadId == thread && value.revision >= 0)
    }
    suspend fun notes(): PrivateNotes {
        requireFeature(Extension.Private)
        return api.get<PrivateNotes>("memory?scope=thread&threadId=$thread").also(::checkScope)
    }
    suspend fun saveNotes(snapshot: PrivateNotes, notes: List<String>) {
        checkScope(snapshot)
        require(notes.size <= 100 && notes.all { it.isNotBlank() && it.length <= 4000 })
        write(Extension.Private, "memory", buildJsonObject {
            put("scope", "thread"); put("threadId", thread); put("expectedRevision", snapshot.revision)
            putJsonArray("notes") { notes.forEach { add(it) } }
        }, "PATCH")
    }

    suspend fun exclude(feature: Extension, value: String) {
        require(value.isNotBlank() && value == value.trim() && value.length <= 4096 && value.none(Char::isISOControl))
        when (feature) {
            Extension.Files -> {
                require(value.startsWith('/') && value.length > 1 && value.split('/').none { it == ".." || it == "." })
                write(feature, "local-files/keep-out", keepOutPayload(value))
            }
            Extension.Apps -> {
                require(Regex("[A-Za-z0-9-]+(?:[.][A-Za-z0-9-]+)+").matches(value))
                write(feature, "computer-use/keep-out", buildJsonObject { put("bundle", value) })
            }
            else -> error("Not an exclusion")
        }
    }

    suspend fun issues(): List<ProactiveIssue> {
        requireFeature(Extension.Issues)
        val result = api.get<IssueList>("proactive").issues
        requireFeature(Extension.Issues)
        return result.filter { wireUuid.matches(it.id) }.distinctBy { it.id }
    }
    suspend fun feedback(issue: ProactiveIssue, action: String, until: Instant? = null) {
        require(wireUuid.matches(issue.id) && action in issue.actions)
        require(when (action) {
            "snooze" -> until != null && until.isAfter(Instant.now())
            "dismiss", "useful", "not_useful" -> until == null
            else -> false
        })
        write(Extension.Issues, "prepared/${issue.id}/feedback", buildJsonObject {
            put("action", action)
            until?.let { put("until", it.toString()) }
        })
    }

    suspend fun bind(device: String, token: String?) {
        require(wireUuid.matches(device))
        if (token == null) write(Extension.Push, "devices/$device", buildJsonObject {}, "DELETE")
        else {
            require(token.isNotBlank() && token.length <= 4096)
            write(Extension.Push, "devices", buildJsonObject {
                put("deviceId", device); put("provider", "fcm"); put("token", token); put("wake", "refresh")
            })
        }
    }
}
