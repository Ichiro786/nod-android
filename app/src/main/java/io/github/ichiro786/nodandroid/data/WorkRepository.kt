package io.github.ichiro786.nodandroid.data

import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class WorkRepository(
    private val client: NodApi,
    private val onChanged: () -> Unit,
    private val onRunStarted: (String) -> Unit,
) {
    private val runRequests = mutableMapOf<String, String>()
    private val takeoverRequests = mutableMapOf<String, String>()

    suspend fun task(id: String) = client.get<TaskRecord>("tasks/${id.pathId()}")
    suspend fun browser() = client.get<BrowserNow>("browser").currentBrowser
    suspend fun browserScreen() = client.browserScreen()
    suspend fun browserLook() = client.browserLook()
    suspend fun requestBrowserTakeover(browser: ValidBrowserControlV1): TakeoverOutcome {
        val key = "${browser.browserId}:${browser.turnId}:${browser.revision}"
        val requestId = takeoverRequests.getOrPut(key) { UUID.randomUUID().toString() }
        val body = buildTakeoverRequest(requestId, browser.browserId, browser.revision, browser.turnId)
        val response = try {
            client.requestResponse("browser/takeover-request", body, "POST", allowStatuses = setOf(409, 423))
        } catch (e: HttpFailure) {
            if (e.code !in setOf(502, 503, 504)) takeoverRequests.remove(key)
            throw e
        }
        val outcome = parseTakeoverResponse(response.code, response.body, requestId)
        if (outcome !is TakeoverOutcome.Pending) takeoverRequests.remove(key)
        onChanged()
        return outcome
    }
    suspend fun controlBrowser(browser: ValidBrowserControlV1, action: BrowserControlAction): BrowserControlOutcome {
        val body = buildControlRequest(browser.turnId, browser.revision, action)
        val response = client.requestResponse("browser/control", body, "POST", allowStatuses = setOf(409, 423))
        val outcome = parseControlResponse(response.code, response.body, action)
        if (outcome is BrowserControlOutcome.Updated && (outcome.revision ?: -1L) <= browser.revision) {
            onChanged()
            return BrowserControlOutcome.Conflict("The host did not advance the browser revision.")
        }
        onChanged()
        return outcome
    }
    suspend fun costs() = client.get<WorkUsage>("usage/work")
    suspend fun commands(id: String) = client.get<TaskCommands>("tasks/${id.pathId()}/commands")
    suspend fun renameTask(id: String, title: String) = change("tasks/${id.pathId()}", "PATCH", buildJsonObject {
        put("title", taskRename(title))
    })
    suspend fun stopTask(id: String) = change("tasks/${id.pathId()}/stop", "POST", buildJsonObject {})
    suspend fun taskModel(id: String, model: ModelSelection?) = change("tasks/${id.pathId()}/model", "PUT", buildJsonObject {
        put("model", model?.payload() ?: JsonNull)
    })

    suspend fun draft(id: String) = client.get<ScheduleDraft>("tasks/${id.pathId()}/schedule-draft")
    suspend fun deleteSchedule(id: String) {
        try { client.request("schedules/${id.pathId()}", method = "DELETE") }
        finally { onChanged() }
    }
    suspend fun scheduleModel(id: String, model: ModelSelection?) =
        change("schedules/${id.pathId()}/model", "PUT", buildJsonObject { put("model", model?.payload() ?: JsonNull) })

    suspend fun ideas() = client.get<ScheduleIdeas>("schedules/ideas")
    suspend fun history(id: String, cursor: String? = null) = client.get<Runs>(query("schedule-runs",
        "scheduleId" to id.pathId(), "cursor" to cursor))
    suspend fun allRuns(limit: Int = 40, cursor: String? = null) = client.get<Runs>(query("schedule-runs",
        "limit" to limit.coerceIn(1, 100).toString(), "cursor" to cursor))
    suspend fun preview(id: String, timing: JsonObject) = wire.decodeFromString<SchedulePreview>(
        client.request("schedules/${id.pathId()}/preview", JsonObject(timing - "kind")))
    suspend fun saveSchedule(id: String?, body: JsonObject) = change(
        if (id == null) "schedules" else "schedules/${id.pathId()}",
        if (id == null) "POST" else "PATCH", body,
    )
    suspend fun setScheduleEnabled(id: String, revision: Int, enabled: Boolean) = change(
        "schedules/${id.pathId()}", "PATCH", buildJsonObject {
            put("enabled", enabled)
            put("expectedRevision", revision)
        },
    )
    suspend fun runNow(id: String, revision: Int) {
        val key = runRequests.getOrPut(id) { UUID.randomUUID().toString() }
        val body = buildJsonObject {
            put("requestId", key)
            put("expectedRevision", revision)
        }
        try {
            client.request("schedules/${id.pathId()}/run", body)
            onRunStarted(id)
            runRequests.remove(id)
        } finally {
            onChanged()
        }
    }
    suspend fun stopRun(id: String, turn: String) = change("schedules/${id.pathId()}/runs/${turn.pathId()}/stop", "POST", buildJsonObject {})

    suspend fun trust() = client.get<TrustView>("trust")
    suspend fun statements(cursor: LedgerCursor? = null, session: String? = null) =
        client.get<LedgerPage>(ledgerQuery("trust/entries", cursor,
            "session" to session?.trim()?.takeIf { it.isNotEmpty() }?.strictId()))
    suspend fun steps(id: String, offset: Int = 0) = client.get<LedgerSteps>(query("trust/entries/${id.pathId()}/steps",
        "offset" to offset.coerceAtLeast(0).toString()))
    suspend fun statementCommand(id: String) = client.get<LedgerCommand>("trust/commands/${id.pathId()}")
    suspend fun vault(cursor: LedgerCursor? = null, origin: String? = null, item: String? = null) =
        client.get<VaultPage>(ledgerQuery("vault/activity", cursor,
            "origin" to origin?.trim()?.takeIf { it.isNotEmpty() },
            "item" to item?.trim()?.takeIf { it.isNotEmpty() }?.strictId()))
    suspend fun limits(body: JsonObject) = change("trust/limit", "PUT", body)
    suspend fun export(file: File, from: String? = null, to: String? = null, session: String? = null) {
        val parsedFrom = from?.trim()?.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }
        val parsedTo = to?.trim()?.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }
        if (parsedFrom != null && parsedTo != null) require(parsedFrom <= parsedTo) { "Start date must be on or before end date." }
        val sessionId = session?.trim()?.takeIf { it.isNotEmpty() }?.strictId()
        client.exportActivity(query("trust/export",
            "from" to parsedFrom?.toString(), "to" to parsedTo?.toString(), "session" to sessionId), file)
    }

    private suspend fun change(path: String, method: String, body: JsonObject) {
        // Check the decoded strings before serialization can escape them.
        require(body.values.none { it is JsonPrimitive && it.isString &&
            (it.content.contains(client.pair.token) || it.content.contains("nodpair:", ignoreCase = true)) })
        try {
            client.request(path, body, method)
        } finally {
            onChanged()
        }
    }
}

private fun String.pathId() = UUID.fromString(this).toString()

/** The host accepts a trimmed task name of 1 to 160 characters and nothing else. */
internal fun taskRename(raw: String): String {
    val title = raw.trim()
    require(title.length in 1..160)
    return title
}

private fun String.strictId(): String {
    require(wireUuid.matches(this)) { "Enter a valid UUID." }
    return lowercase()
}

private fun ledgerQuery(path: String, cursor: LedgerCursor?, vararg extra: Pair<String, String?>) =
    query(path, "at" to cursor?.at, "id" to cursor?.id?.pathId(), *extra)

private fun query(path: String, vararg parameters: Pair<String, String?>): String =
    "https://localhost/".toHttpUrl().newBuilder().addPathSegments(path).apply {
        parameters.forEach { (name, value) -> value?.let { addQueryParameter(name, it) } }
    }.build().let { it.encodedPath.removePrefix("/") + (it.encodedQuery?.let { query -> "?$query" } ?: "") }
