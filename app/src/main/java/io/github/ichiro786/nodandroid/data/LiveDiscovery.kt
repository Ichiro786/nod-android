package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val catalogHttp by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(10, TimeUnit.SECONDS).build()
}

internal fun catalogRequest(key: String, voices: Boolean, page: String? = null): Request {
    val url = "https://generativelanguage.googleapis.com/v1beta/${if (voices) "voices" else "models"}".toHttpUrl().newBuilder()
        .addQueryParameter(if (voices) "page_size" else "pageSize", "1000")
    if (page != null) url.addQueryParameter("page_token", page)
    return Request.Builder().url(url.build()).header("x-goog-api-key", key).build()
}

private class Fetched(val code: Int, val body: JsonElement)

private fun fetch(key: String, voices: Boolean, page: String? = null): Fetched = try {
    catalogHttp.newCall(catalogRequest(key, voices, page)).execute().use { response ->
        Fetched(response.code, if (response.isSuccessful) response.body?.string()?.let(Json::parseToJsonElement) ?: JsonNull else JsonNull)
    }
} catch (_: Exception) {
    // Never display or log server bodies, headers or exception messages.
    Fetched(0, JsonNull)
}

private fun fetchVoices(key: String): List<LiveVoice> {
    val found = mutableListOf<LiveVoice>()
    var page: String? = null
    repeat(5) {
        val root = fetch(key, true, page).body
        found += parseVoices(root)
        val next = (root as? JsonObject)?.let { it.field("next_page_token") ?: it.field("nextPageToken") }
        if (next.isNullOrBlank() || next == page) return found.distinctBy { it.name }
        page = next
    }
    return found.distinctBy { it.name }
}

internal data class LiveDiscovery(val catalog: LiveCatalog, val status: String, val rejected: Boolean = false)

internal suspend fun discoverLive(key: String, cached: LiveCatalog): LiveDiscovery = withContext(Dispatchers.IO) {
    val voiceRequest = async { fetchVoices(key) }
    val listing = fetch(key, false)
    val models = parseLiveModels(listing.body)
    val voices = voiceRequest.await()
    describe(listing.code, models, voices, cached)
}

/** A refused key is different from an unreachable or unrecognized list, where a call can still be tried. */
internal fun describe(code: Int, models: List<String>, voices: List<LiveVoice>, cached: LiveCatalog): LiveDiscovery {
    if (code in listOf(400, 401, 403)) return LiveDiscovery(cached, "Google refused this key. Nothing was saved.", rejected = true)
    val catalog = LiveCatalog(models.ifEmpty { (cached.models + fallbackModels).distinct() }, voices.ifEmpty { cached.voices })
    val status = if (models.isEmpty()) "Couldn’t check Live models. Using the last known list. Calls will still try to connect."
        else "Key accepted · ${models.size} Live models"
    val source = if (voices.isEmpty()) " (built-in or last known list)" else ""
    return LiveDiscovery(catalog, "$status · ${catalog.voices.size} voices$source")
}
