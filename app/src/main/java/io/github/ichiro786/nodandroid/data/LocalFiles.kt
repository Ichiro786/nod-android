package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// nod-v0.11.4 src/server/local-files.ts registerRoutes (lines 857-873) and preferences.ts (lines 22, 80).
@Serializable
internal data class LocalKeepOut(val available: Boolean, val paths: List<String> = emptyList())

@Serializable
internal data class LocalFilesSetting(val localFilesEnabled: Boolean = false)

internal fun keepOutPayload(path: String) = buildJsonObject { put("path", path) }

internal fun localFilesEnabledPayload(enabled: Boolean) = buildJsonObject { put("localFilesEnabled", enabled) }

internal class LocalFilesRepository(private val api: NodApi) {
    suspend fun keepOut() = api.get<LocalKeepOut>("local-files/keep-out")

    /** A Nod without local file access answers 404: report it as unavailable rather than a failure. */
    suspend fun keepOutOrMissing(): LocalKeepOut = try {
        keepOut()
    } catch (e: HttpFailure) {
        if (e.code == 404) LocalKeepOut(available = false) else throw e
    }

    suspend fun preference() = api.get<LocalFilesSetting>("preferences")

    suspend fun letIn(path: String): LocalKeepOut {
        require(api.pair.safeInput(path))
        return wire.decodeFromString(api.request("local-files/keep-out", keepOutPayload(path), "DELETE"))
    }

    suspend fun setEnabled(enabled: Boolean): LocalFilesSetting {
        val body = localFilesEnabledPayload(enabled)
        require(api.pair.safeInput(body.toString()))
        return wire.decodeFromString(api.request("preferences", body, "PATCH"))
    }
}
