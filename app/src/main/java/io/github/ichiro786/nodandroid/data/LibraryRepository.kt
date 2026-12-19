package io.github.ichiro786.nodandroid.data

import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class LibraryRepository(private val api: NodApi) {
    val origin get() = api.pair.origin
    fun safeInput(text: String) = api.pair.safeInput(text)
    private val pendingSignIn = MutableStateFlow<AppSignIn?>(null)
    val signIn = pendingSignIn.asStateFlow()

    fun beginSignIn(attempt: AppSignIn) { pendingSignIn.value = attempt }
    fun browserOpened(url: String) {
        pendingSignIn.value?.takeIf { it.url == url }?.let { pendingSignIn.value = it.copy(opened = true) }
    }
    fun clearSignIn() { pendingSignIn.value = null }

    private suspend inline fun <reified T> read(
        path: String, body: JsonObject? = null, method: String = if (body == null) "GET" else "POST",
    ): T {
        require(body == null || safeInput(body.toString()))
        return wire.decodeFromString(api.request(path, body, method))
    }

    suspend fun apps(): List<NodIntegration> = read("apps")
    suspend fun catalog(): List<NodIntegration> = read("apps/catalog")
    private val attempts = mutableMapOf<Triple<String, String?, Boolean>, String>()
    suspend fun connect(slug: String, id: String?, additional: Boolean): AppLaunch {
        val key = Triple(slug, id, additional)
        return read<AppLaunch>("apps/${segment(slug)}/connect",
        buildJsonObject {
            put("returnTo", "window")
            attempts[key]?.let { put("restartAttempt", it) }
            if (id != null) put("connectionId", id)
            if (additional) put("newAccount", true)
        }).also { result ->
            attempts.remove(key)
            result.attempt?.takeIf(::safeInput)?.let { attempts[key] = it }
        }
    }

    suspend fun setupProgress(url: String, hash: String): SetupProgress = read<AppSetup>("apps/setup-status",
        buildJsonObject {
            putJsonArray("hashes") { add(hash) }
            put("pairingUrl", url)
        }).progress(hash)

    suspend fun returnToDesktop(url: String, hash: String): SetupProgress {
        require(hash == setupHash(url))
        try {
            api.request("apps/setup-return", buildJsonObject { put("hash", hash); put("returnTo", "desktop") })
        } catch (e: HttpFailure) {
            if (e.code !in listOf(404, 405, 409)) throw e
        }
        return setupProgress(url, hash)
    }

    suspend fun cancelSetup(hash: String) {
        api.request("apps/setup-cancel", buildJsonObject { put("hash", hash) })
    }

    suspend fun disconnect(slug: String, id: String) {
        api.request("apps/${segment(slug)}/accounts/${segment(id)}/disconnect", method = "POST")
    }

    suspend fun renameMcp(slug: String, name: String) {
        read<JsonObject>("apps/mcp/${segment(slug)}", buildJsonObject { put("name", name) }, "PATCH")
    }

    suspend fun addMcp(name: String, endpoint: String, auth: String, clientIdRequired: Boolean): McpProposal =
        read("apps/mcp", buildJsonObject {
            put("name", name)
            put("endpoint", endpoint)
            put("auth", auth)
            if (clientIdRequired) put("clientIdRequired", true)
        })

    suspend fun discovery(id: String): Discovery = read("apps/discovery/${segment(id)}")
    suspend fun discoveryAction(id: String, action: String, body: JsonObject): AppLaunch =
        read("apps/discovery/${segment(id)}/$action", body)

    suspend fun channelSettings(): ChannelSettings = read("channel-settings")
    suspend fun configureChannel(provider: String, body: JsonObject): ChannelResult =
        read("channel-settings/$provider", body, "PUT")
    suspend fun channelAction(provider: String, action: String): ChannelResult =
        read("channel-settings/$provider/$action", method = "POST")
    suspend fun disconnectChannel(provider: String) {
        api.request("channel-settings/$provider", method = "DELETE")
    }
    suspend fun cancelWhatsApp(id: String) {
        require(safeInput(id))
        api.request("channel-settings/whatsapp/pairing", buildJsonObject { put("pairingId", id) }, "DELETE")
    }
    suspend fun whatsappLink(): ChannelLink = read("channel-settings/whatsapp/pairing")
    suspend fun restartWhatsApp(id: String): ChannelLink = read("channel-settings/whatsapp/pairing",
        buildJsonObject { put("pairingId", id) })

    suspend fun artifacts(query: String, type: String?, sort: String, before: String? = null): ArtifactPage {
        require(safeInput(query))
        val url = "$origin/api/artifacts".toHttpUrl().newBuilder().addQueryParameter("sort", sort)
        if (query.isNotBlank()) url.addQueryParameter("q", query.trim())
        if (type != null) url.addQueryParameter("type", type)
        if (before != null) url.addQueryParameter("before", before)
        return read("artifacts?${url.build().encodedQuery}")
    }

    suspend fun versions(id: String): List<ArtifactVersion> =
        read<ArtifactVersions>("artifacts/${segment(id)}/versions").versions

    suspend fun deleteArtifact(id: String) {
        api.request("artifacts/${segment(id)}", method = "DELETE")
    }

    suspend fun artifactPreview(file: ArtifactFile, range: Boolean): ByteArray = api.artifactBytes(file.id, range)
    suspend fun saveArtifact(file: ArtifactFile, open: () -> OutputStream?) = api.saveArtifact(file.id, open)

    private fun segment(value: String): String {
        require(value.matches(Regex("[A-Za-z0-9_-]+")))
        return value
    }
}
