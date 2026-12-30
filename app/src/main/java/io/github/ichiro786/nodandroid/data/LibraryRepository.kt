package io.github.ichiro786.nodandroid.data

import android.graphics.Bitmap
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class LibraryRepository(
    private val api: NodApi, private val scope: CoroutineScope, private val store: PairingStore,
) {
    val origin get() = api.pair.origin
    fun safeInput(text: String) = api.pair.safeInput(text)
    private val pendingSignIn = MutableStateFlow<AppSignIn?>(null)
    val signIn = pendingSignIn.asStateFlow()

    private var persistence = scope.launch {
        val saved = runCatching { store.signIn(appSignInKey) }.getOrNull() ?: return@launch
        val restored = runCatching { wire.decodeFromString<AppSignIn>(saved) }.getOrNull()
        if (restored != null && restored.validFor(api.pair)) pendingSignIn.value = restored
        else runCatching { store.saveSignIn(null, appSignInKey) }
    }

    suspend fun beginSignIn(attempt: AppSignIn) {
        persistence.join()
        require(attempt.validFor(api.pair) && pendingSignIn.value == null)
        store.saveSignIn(wire.encodeToString(AppSignIn.serializer(), attempt), appSignInKey)
        pendingSignIn.value = attempt
    }

    private fun updateSignIn(value: AppSignIn?) {
        pendingSignIn.value = value
        val previous = persistence
        persistence = scope.launch {
            previous.join()
            val saved = value?.let { wire.encodeToString(AppSignIn.serializer(), it) }
            runCatching { store.saveSignIn(saved, appSignInKey) }
        }
    }

    fun browserOpened(url: String) {
        pendingSignIn.value?.takeIf { it.url == url && !it.opened }?.let { updateSignIn(it.copy(opened = true)) }
    }

    fun clearSignIn() {
        if (pendingSignIn.value != null) updateSignIn(null)
    }

    private suspend inline fun <reified T> read(
        path: String, body: JsonObject? = null, method: String = if (body == null) "GET" else "POST",
    ): T {
        require(body == null || safeInput(body.toString()))
        return wire.decodeFromString(api.request(path, body, method))
    }

    var cachedApps: List<NodIntegration>? = null
        private set
    var cachedCatalog: List<NodIntegration>? = null
        private set
    suspend fun apps() = read<List<NodIntegration>>("apps").also { cachedApps = it }
    suspend fun catalog() = read<List<NodIntegration>>("apps/catalog").also { cachedCatalog = it }

    suspend fun connect(slug: String, id: String?, additional: Boolean): AppLaunch =
        read("apps/${segment(slug)}/connect", buildJsonObject {
            put("returnTo", "window")
            if (id != null) put("connectionId", id)
            if (additional) put("newAccount", true)
        })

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
            val status = setupProgress(url, hash)
            if (status == SetupProgress.Waiting) throw IllegalStateException("Desktop handoff unavailable")
            return status
        }
        return setupProgress(url, hash)
    }

    suspend fun cancelSetup(hash: String) {
        api.request("apps/setup-cancel", buildJsonObject { put("hash", hash) })
    }

    suspend fun disconnect(slug: String, id: String): AppDisconnect =
        read<AppDisconnect>("apps/${segment(slug)}/accounts/${segment(id)}/disconnect", method = "POST")
            .also { result ->
                check(result.ok)
                cachedApps = cachedApps?.filterNot { it.connectionId == id }
            }

    private data class CachedIcon(val bitmap: Bitmap?, val expiresAt: Long)
    private val iconLock = Mutex()
    private val iconCache = object : LinkedHashMap<String, CachedIcon>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedIcon>) = size > 64
    }

    suspend fun icon(paths: List<String>, now: Long = System.currentTimeMillis()): Bitmap? {
        for (path in paths.distinct()) {
            if (!isSafeAppIconPath(path)) continue
            val key = "$origin/$path"
            val cached = iconLock.withLock { iconCache[key]?.takeIf { it.expiresAt > now } }
            if (cached != null) {
                if (cached.bitmap != null) return cached.bitmap
                continue
            }
            val loaded = runCatching { api.appIcon(path) }.getOrNull()
            iconLock.withLock { iconCache[key] = CachedIcon(loaded, now + 300_000L) }
            if (loaded != null) return loaded
        }
        return null
    }

    suspend fun renameMcp(slug: String, name: String) {
        read<JsonObject>("apps/mcp/${segment(slug)}", buildJsonObject { put("name", name) }, "PATCH")
    }

    suspend fun addMcp(name: String, endpoint: String, auth: String, clientIdRequired: Boolean): McpProposal =
        read("apps/mcp", mcpProposalPayload(name, endpoint, auth, clientIdRequired))

    suspend fun discovery(id: String): Discovery = read("apps/discovery/${segment(id)}")
    suspend fun discoveryAction(id: String, action: String, body: JsonObject): AppLaunch =
        read("apps/discovery/${segment(id)}/$action", body)

    suspend fun channels(): ChannelsStatus = read("channels")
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

    suspend fun artifactMetadata(id: String): ArtifactFile {
        require(wireUuid.matches(id))
        return read<ArtifactFile>("artifacts/$id/metadata").also {
            require(it.id.equals(id, ignoreCase = true) && it.size >= 0)
        }
    }

    suspend fun editArtifact(file: ArtifactFile, edit: (String) -> ByteArray, value: String) = withContext(Dispatchers.IO) {
        require(wireUuid.matches(file.id) && safeInput(value) && safeInput(file.name))
        val bytes = edit(value)
        require(bytes.isNotEmpty())
        val form = MultipartBody.Builder().addFormDataPart("file", file.name, bytes.toRequestBody(file.mime.toMediaTypeOrNull()))
        val saved = wire.decodeFromString<ArtifactFile>(api.multipart("artifacts/${file.id}", form, "PUT"))
        require(wireUuid.matches(saved.id) && saved.size == bytes.size.toLong())
        if (file.version != null) require(saved.version?.id == file.version.id)
        saved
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
