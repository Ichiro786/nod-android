package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.content.ContentResolver
import android.graphics.BitmapFactory
import java.io.File
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.BufferedSink
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.io.OutputStream
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

private val Context.pairingStore by preferencesDataStore("pairing")
internal val appSignInKey = stringPreferencesKey("appSignIn")
private val signInKey = stringPreferencesKey("modelSignIn")
private val summaryKey = stringPreferencesKey("workSummary")
private val liveKey = stringPreferencesKey("liveLines")
internal val proactiveKey = stringPreferencesKey("proactivePaused")
private val chatKey = stringPreferencesKey("chatCache")
private val retriesKey = stringPreferencesKey("retryRoots")
private val unsentKey = stringPreferencesKey("unsent")
private val drawerKey = stringPreferencesKey("drawer")
private val healthKey = stringPreferencesKey("modelHealth")
private val encrypted = stringPreferencesKey("sealed")
private val setupKey = stringPreferencesKey("phoneSetup")
private const val alias = "nod.pairing"

internal class PairingStore(internal val context: Context) {
    private val store = context.pairingStore
    val connectivity get() = context.getSystemService(android.net.ConnectivityManager::class.java)

    private fun key(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keys.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    suspend fun load(): Pair<Pairing, PhoneSetup>? = withContext(Dispatchers.IO) {
        val preferences = store.data.first()
        val saved = preferences[encrypted] ?: return@withContext null
        val bytes = Base64.decode(saved, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
        Pairing.create(plain.substringBefore('\n'), plain.substringAfter('\n'))
            ?.let { it to PhoneSetup.restore(preferences[setupKey]) }
    }

    suspend fun save(pair: Pairing?, newPairing: Boolean) = withContext(Dispatchers.IO) {
        val delivery = PhoneAlerts(context)
        val app = context.applicationContext as? NodApplication
        if (app != null && delivery.remoteDevice != null) delivery.stopDelivery(app.repository) else delivery.clear()
        if (pair == null) {
            store.edit { it.clear() }
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            check(cipher.iv.size == 12)
            val ciphertext = cipher.iv + cipher.doFinal((pair.origin + "\n" + pair.token).encodeToByteArray())
            store.edit {
                it.remove(summaryKey)
                it.remove(chatKey)
                it.remove(proactiveKey)
                it.remove(liveKey)
                it.remove(unsentKey)
                it.remove(retriesKey)
                it.remove(drawerKey)
                it.remove(healthKey)
                it.remove(signInKey)
                it.remove(appSignInKey)
                it[encrypted] = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
                if (newPairing) it[setupKey] = PhoneSetup.Model.name
            }
        }
    }

    suspend fun summary(): WorkSummary? = withContext(Dispatchers.IO) {
        val preferences = store.data.first()
        val pairing = preferences[encrypted] ?: return@withContext null
        val saved = preferences[summaryKey] ?: return@withContext null
        val bytes = Base64.decode(saved, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("workSummary:$pairing".encodeToByteArray())
        wire.decodeFromString<WorkSummary>(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
    }

    suspend fun saveSummary(summary: WorkSummary) = withContext(Dispatchers.IO) {
        val pairing = store.data.first()[encrypted] ?: return@withContext
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        check(cipher.iv.size == 12)
        cipher.updateAAD("workSummary:$pairing".encodeToByteArray())
        val bytes = cipher.iv + cipher.doFinal(wire.encodeToString(WorkSummary.serializer(), summary).encodeToByteArray())
        store.edit { if (it[encrypted] == pairing) it[summaryKey] = Base64.encodeToString(bytes, Base64.NO_WRAP) }
    }

    // Same envelope as every other saved value: Keystore AES-GCM, bound to this pairing.
    suspend fun liveLines() = signIn(liveKey)?.let { wire.decodeFromString<List<LiveLine>>(it) }.orEmpty()

    suspend fun saveLive(lines: List<LiveLine>) = saveSignIn(
        wire.encodeToString(kotlinx.serialization.builtins.ListSerializer(LiveLine.serializer()), lines), liveKey)

    suspend fun chat(): ChatCache? = signIn(chatKey)?.let { wire.decodeFromString<ChatCache>(it) }

    suspend fun saveChat(chat: ChatCache) = saveSignIn(wire.encodeToString(ChatCache.serializer(), chat), chatKey)

    suspend fun retryRoots() = signIn(retriesKey)?.let { wire.decodeFromString<Map<String, String>>(it) }.orEmpty()

    suspend fun saveRetryRoots(roots: Map<String, String>) =
        saveSignIn(JsonObject(roots.mapValues { JsonPrimitive(it.value) }).toString(), retriesKey)

    suspend fun unsent(): List<Unsent> = signIn(unsentKey)?.let { wire.decodeFromString<List<Unsent>>(it) }.orEmpty()

    suspend fun saveUnsent(messages: List<Unsent>) =
        saveSignIn(wire.encodeToString(kotlinx.serialization.builtins.ListSerializer(Unsent.serializer()), messages), unsentKey)

    suspend fun drawer(): DrawerMemory? = signIn(drawerKey)?.let { wire.decodeFromString<DrawerMemory>(it) }

    suspend fun saveDrawer(memory: DrawerMemory) = saveSignIn(wire.encodeToString(DrawerMemory.serializer(), memory), drawerKey)

    val resolver: ContentResolver get() = context.contentResolver

    suspend fun health(): ModelHealth? = signIn(healthKey)?.let { wire.decodeFromString<ModelHealth>(it) }

    suspend fun saveHealth(health: ModelHealth) = saveSignIn(wire.encodeToString(ModelHealth.serializer(), health), healthKey)

    suspend fun saveSignIn(value: String?, field: Preferences.Key<String> = signInKey) = withContext(Dispatchers.IO) {
        val pairing = store.data.first()[encrypted] ?: return@withContext
        val encoded = value?.let {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            check(cipher.iv.size == 12)
            cipher.updateAAD("${field.name}:$pairing".encodeToByteArray())
            Base64.encodeToString(cipher.iv + cipher.doFinal(it.encodeToByteArray()), Base64.NO_WRAP)
        }
        store.edit {
            if (it[encrypted] == pairing) {
                if (encoded == null) it.remove(field) else it[field] = encoded
            }
        }
        Unit
    }

    suspend fun signIn(field: Preferences.Key<String> = signInKey): String? = withContext(Dispatchers.IO) {
        val prefs = store.data.first()
        val pairing = prefs[encrypted] ?: return@withContext null
        val bytes = Base64.decode(prefs[field] ?: return@withContext null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("${field.name}:$pairing".encodeToByteArray())
        cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    suspend fun saveSetup(stage: PhoneSetup) {
        store.edit { it[setupKey] = stage.name }
    }
}

/**
 * A non-2xx reply. [message] is the server's own explanation (already redacted and trimmed) and
 * [field] the request field it names, such as `name`, when the server reported one.
 */
internal class HttpFailure(
    val code: Int,
    override val message: String? = null,
    val field: String? = null,
) : IOException(message)

private const val maxServerMessage = 300

/**
 * Reads Nod's error bodies: `{"error":"…"}`, zod issue lists (`issues` at the top level, under `error`
 * or `details`), and zod's flattened `fieldErrors`. The first field issue wins over a generic `error`.
 * [secrets] are removed from the text so a token or API key echoed back by the server is never shown.
 */
internal fun httpFailure(code: Int, body: String?, secrets: Collection<String> = emptyList()): HttpFailure {
    val json = body?.let { runCatching { wire.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        ?: return HttpFailure(code)
    val nested = listOfNotNull(json, json["error"] as? JsonObject, json["details"] as? JsonObject)
    val issue = nested.firstNotNullOfOrNull { it.zodIssue() }
    val text = issue?.second
        ?: nested.firstNotNullOfOrNull { it.text("error") ?: it.text("message") }
    fun clean(value: String) = secrets.filter { it.length >= 4 }
        .fold(value) { acc, secret -> acc.replace(secret, "[redacted]") }
        .replace(Regex("\\s+"), " ").trim().take(maxServerMessage).takeIf { it.isNotEmpty() }
    return HttpFailure(code, text?.let(::clean), issue?.first?.let(::clean))
}

/** The first (field, message) from a zod issue list or flattened field errors. Field is null for form-level issues. */
private fun JsonObject.zodIssue(): Pair<String?, String>? {
    val issues = (this["issues"] ?: this["errors"]) as? JsonArray
    issues?.forEach { element ->
        val issue = element as? JsonObject ?: return@forEach
        val message = issue.text("message") ?: return@forEach
        val path = (issue["path"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        return path?.joinToString(".")?.takeIf { it.isNotEmpty() } to message
    }
    val fieldErrors = this["fieldErrors"] as? JsonObject
    fieldErrors?.forEach { (field, messages) ->
        val message = (messages as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            ?: (messages as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (message != null) return field to message
    }
    return (this["formErrors"] as? JsonArray)?.firstNotNullOfOrNull {
        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
    }?.let { null to it }
}

/** `botName` or `schedule.timeZone` → `Time zone`: the last path segment as a label. */
internal fun fieldLabel(field: String): String {
    val leaf = field.substringAfterLast('.')
    val words = leaf.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replace('_', ' ').replace('-', ' ').trim().lowercase()
    return words.replaceFirstChar { it.uppercase() }
}

/**
 * The server's message for a rejected request, prefixed with the field when known ("Name: Required").
 * Null when there is no server message, or for auth failures, which keep the app's own guidance.
 */
internal fun Throwable.serverMessage(): String? {
    val failure = this as? HttpFailure ?: return null
    if (failure.code == 401 || failure.code == 403) return null
    val message = failure.message ?: return null
    val label = failure.field?.let(::fieldLabel)?.takeIf { it.isNotEmpty() } ?: return message
    return if (message.startsWith(label, ignoreCase = true)) message else "$label: $message"
}

/**
 * What stands between the owner and a connection, in the host's own words where it gave any: it writes its 4xx
 * messages for people ("This sign-in changed. Use the newest window or try again."). Null when nothing specific is known.
 */
internal fun connectBlocker(e: Exception): String? {
    val failure = e as? HttpFailure
    return serverMessageFor(failure) ?: when (failure?.code) {
        null -> if (e is IOException) "Can’t reach your computer. Nothing was connected." else null
        404, 405 -> "The Nod on your computer can’t do this yet. Update Nod there, then try again."
        429 -> "Too many tries in a row. Wait a minute, then try again."
        501, 503 -> "This isn’t set up on your computer yet. Open Nod there, then Settings, Apps, to finish it."
        in 502..504 -> "Can’t reach your computer. Nothing was connected."
        in 500..599 -> "Nod couldn’t finish this on your computer. Its log there has the reason."
        else -> null
    }
}

/** 5xx texts are the host's generic apology, so only 4xx ones are worth repeating. */
private fun serverMessageFor(failure: HttpFailure?) = failure?.takeIf { it.code in 400..499 }?.serverMessage()

/** Secret-looking string values in a request body (keys, tokens, passwords) to scrub from error text. */
internal fun secretValues(body: JsonObject?): List<String> = body?.entries.orEmpty().mapNotNull { (name, value) ->
    val lower = name.lowercase()
    (value as? JsonPrimitive)?.takeIf { it.isString && listOf("key", "token", "secret", "password").any(lower::contains) }?.content
}

internal fun Exception.explanation() = when ((this as? HttpFailure)?.code) {
    401 -> "That token didn’t work. Disconnect and pair again with the current token."
    403 -> "Host not permitted. Check the public URL and the proxy’s Host header."
    413 -> "That file is too large. Choose a smaller file."
    409 -> "This conversation or request changed. Refresh and try again."
    400 -> "Nod couldn’t accept this answer. Check it and try again."
    503 -> "Check that Nod has a model configured on your computer."
    404 -> "Your computer couldn’t find this. It may have been removed. Refresh and try again."
    429 -> "Nod is getting too many requests. Wait a moment, then try again."
    in 500..599 -> "Nod had a problem on your computer. Check the chat before trying again."
    else -> "Can’t reach your computer. Check the address and connection."
}

private const val UploadLimit = 90L * 1024 * 1024

/** [transport] answers requests in place of the network. Only tests pass one. */
internal class NodApi(val pair: Pairing, transport: Interceptor? = null) {
    internal fun handoffCall(path: String) = client.newCall(Request.Builder().url(pair.origin + "/api/browser-handoff/stream?" + path).build())

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .removeHeader("Origin")
                .header("Authorization", "Bearer ${pair.token}").build()
            chain.proceed(request)
        }.apply { transport?.let(::addInterceptor) }.build()

    // Only idempotent sync reads may recover a stale pooled connection. Never replay a send.
    private val sync = client.newBuilder()
        .retryOnConnectionFailure(true)
        .connectTimeout(6, TimeUnit.SECONDS)
        // Large snapshots can take minutes. Bound idle reads, not the whole transfer.
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    // SSE comments every 15s count as socket reads, not EventSourceListener callbacks.
    // Give two beats plus slack. HTTP/2 pings catch a dead route even on multiplexed links.
    private val events = EventSources.createFactory(client.newBuilder()
        .connectionPool(okhttp3.ConnectionPool())
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(36, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build())

    private fun artifactRequest(id: String): Request.Builder {
        require(wireUuid.matches(id))
        return Request.Builder().url(pair.origin + "/api/artifacts/" + id)
    }

    suspend fun artifactBytes(id: String, range: Boolean): ByteArray = withContext(Dispatchers.IO) {
        val maxBytes = if (range) 64L * 1024 else 12L * 1024 * 1024
        val request = artifactRequest(id)
        if (range) request.header("Range", "bytes=0-${maxBytes - 1}")
        boundedBytes(request.build(), maxBytes)
    }

    suspend fun speechPreview(body: JsonObject): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(pair.origin + "/api/speech/preview")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        boundedBytes(request, 12L * 1024 * 1024, audioOnly = true)
    }

    private fun boundedBytes(request: Request, maxBytes: Long, audioOnly: Boolean = false): ByteArray =
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code)
            val body = response.body ?: throw IOException()
            if (audioOnly && body.contentType()?.type != "audio") throw IOException()
            val source = body.source()
            if (source.request(maxBytes + 1)) throw HttpFailure(413)
            source.readByteArray()
        }

    /** What the browser shows right now, or null when there is nothing to show or the host is keeping it private. */
    suspend fun browserScreen(): android.graphics.Bitmap? = (browserLook() as? BrowserLook.Page)?.image

    /** src/server/app.ts readBrowserScreen: a picture with its state in headers, or the reason there is none. */
    suspend fun browserLook(): BrowserLook = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(pair.origin + "/api/browser/screen").build()
        client.newCall(request).execute().use { response ->
            val source = response.body?.source() ?: throw IOException()
            when (response.code) {
                404 -> return@use BrowserLook.Empty
                423 -> return@use BrowserLook.Private
                409 -> {
                    source.request(16_384)
                    return@use BrowserLook.Unavailable(httpFailure(409, source.buffer.snapshot().utf8(), listOf(pair.token)).message)
                }
            }
            if (!response.isSuccessful) throw HttpFailure(response.code)
            if (response.header("X-Screen-Privacy")?.equals("private", ignoreCase = true) == true) {
                return@use BrowserLook.Private
            }
            if (response.body?.contentType()?.subtype == "json") {
                source.request(16_384)
                val obj = runCatching { wire.parseToJsonElement(source.buffer.snapshot().utf8()) as? JsonObject }.getOrNull()
                return@use if (obj?.text("privacy") == "private") BrowserLook.Private
                else BrowserLook.Unavailable(null)
            }
            val limit = 8L * 1024 * 1024
            if (source.request(limit + 1)) throw HttpFailure(413)
            val bytes = source.readByteArray()
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            if (size.outWidth <= 0 || size.outHeight <= 0 || size.outWidth.toLong() * size.outHeight > 8_388_608) return@use BrowserLook.Unavailable(null)
            val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use BrowserLook.Unavailable(null)
            val live = (response.header("X-Screen-State") ?: "live") == "live"
            val capturedAt = response.header("X-Screen-Captured-At")
            val origin = strictOrigin(response.header("X-Screen-Origin"))
            val revision = response.header("X-Screen-Revision")?.toLongOrNull()?.takeIf { it >= 0L }
            val cursor = parseCursorHeaders(
                response.header("X-Screen-Cursor-X"),
                response.header("X-Screen-Cursor-Y"),
                response.header("X-Screen-Cursor-Visible"),
            )
            BrowserLook.Page(image, live, capturedAt, origin, revision, cursor)
        }
    }

    suspend fun saveArtifact(id: String, open: () -> OutputStream?) = withContext(Dispatchers.IO) {
        client.newCall(artifactRequest(id).build()).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code)
            val source = response.body?.source() ?: throw IOException()
            (open() ?: throw IOException()).use { output ->
                val buffer = ByteArray(32768)
                while (true) {
                    ensureActive()
                    val count = source.read(buffer)
                    if (count == -1) break
                    output.write(buffer, 0, count)
                }
            }
        }
    }

    fun events(listener: EventSourceListener) = events.newEventSource(
        Request.Builder().url(pair.origin + "/api/events")
            .header("Cache-Control", "no-cache").header("Accept-Encoding", "identity").build(), listener,
    )

    internal data class ApiResponse(val code: Int, val body: String)

    suspend fun request(
        path: String,
        body: JsonObject? = null,
        method: String = if (body == null) "GET" else "POST",
    ): String = requestResponse(path, body, method).body

    internal suspend fun requestResponse(
        path: String,
        body: JsonObject? = null,
        method: String = if (body == null) "GET" else "POST",
        allowStatuses: Set<Int> = emptySet(),
    ): ApiResponse = withContext(Dispatchers.IO) {
        val requestBody = body?.toString()?.toRequestBody("application/json".toMediaType())
            ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody() else null
        val request = Request.Builder().url(pair.origin + "/api/" + path).method(method, requestBody)
        val transport = when {
            path == "speech/prepare" -> client.newBuilder().readTimeout(5, TimeUnit.MINUTES).build()
            method == "GET" && (path == "state" || path == "tasks" || path == "schedules" ||
                path.startsWith("schedule-runs?") || path.startsWith("bots/") && path.endsWith("/messages")) -> sync
            else -> client
        }
        transport.newCall(request.build()).execute().use { response ->
            val json = response.body?.takeIf { it.contentType()?.subtype == "json" }
            if (response.code in allowStatuses) {
                val raw = if (json != null) runCatching { response.peekBody(16L * 1024).string() }.getOrNull() else null
                val secrets = listOf(pair.token) + secretValues(body)
                val allowedBody = raw?.let { text ->
                    secrets.filter { it.length >= 4 }.fold(text) { acc, secret -> acc.replace(secret, "[redacted]") }
                } ?: "{}"
                return@use ApiResponse(response.code, allowedBody)
            }
            // Any 2xx is success: 201 Created and 204 No Content included.
            if (!response.isSuccessful) {
                // Peek (bounded) so the special cases below can still read the body.
                val privateWrite = path == "vault" || path.startsWith("vault/") || path == "browser-handoff"
                val errorBody = if (!privateWrite && json != null) runCatching { response.peekBody(16L * 1024).string() }.getOrNull() else null
                if (path == "models/keys" && response.code == 400 && json != null &&
                    body?.get("provider") == JsonPrimitive("anthropic")
                ) {
                    val key = (body?.get("key") as? JsonPrimitive)?.content.orEmpty()
                    val raw = json.string().replace(pair.token, "[redacted]")
                    val workspaces = parseModelWorkspaces(if (key.isEmpty()) raw else raw.replace(key, "[redacted]"))
                    if (workspaces.isNotEmpty()) throw ModelWorkspaceRequired(workspaces)
                }
                if (path == "memory/added-skills/preview" && response.code == 409 && json != null) {
                    val error = runCatching { wire.decodeFromString<JsonObject>(json.string()) }.getOrNull()
                    if (error?.get("error") == JsonPrimitive("This skill is up to date.")) throw SkillAlreadyCurrent()
                }
                throw httpFailure(response.code, errorBody, listOf(pair.token) + secretValues(body))
            }
            val okBody = json?.string()?.replace(pair.token, "[redacted]")
                ?: if (response.code == 204 || response.body?.contentLength() == 0L) "{}" else throw IOException()
            ApiResponse(response.code, okBody)
        }
    }

    internal fun multipart(path: String, form: MultipartBody.Builder, method: String = "POST"): String {
        val request = Request.Builder().url(pair.origin + "/api/" + path)
            .method(method, form.setType(MultipartBody.FORM).build()).build()
        return client.newBuilder().readTimeout(130, TimeUnit.SECONDS).build()
            .newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.takeIf { it.contentType()?.subtype == "json" }
                        ?.let { runCatching { response.peekBody(16L * 1024).string() }.getOrNull() }
                    throw httpFailure(response.code, errorBody, listOf(pair.token))
                }
                response.body?.takeIf { it.contentType()?.subtype == "json" }
                    ?.string()?.replace(pair.token, "[redacted]") ?: throw IOException()
            }
    }

    suspend fun upload(resolver: ContentResolver, item: MediaItem, smaller: Boolean = false, progress: (Float) -> Unit = {}): Attachment = withContext(Dispatchers.IO) {
        require(item.uri.scheme == ContentResolver.SCHEME_CONTENT)
        val shrunk = if (smaller && item.picture) runCatching { resolver.shrink(item) }.getOrNull() else null
        val name = item.name.substringAfterLast('/').take(200).takeIf { it.isNotBlank() && !it.contains(pair.token) }
            ?.let { if (shrunk != null) it.substringBeforeLast('.') + ".jpg" else it } ?: "attachment"
        val mime = (if (shrunk != null) "image/jpeg" else item.mime).toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val length = shrunk?.size?.toLong() ?: item.size
        if (length > UploadLimit) throw HttpFailure(413)
        val file = object : RequestBody() {
            override fun contentType() = mime
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                val input = shrunk?.inputStream() ?: resolver.openInputStream(item.uri) ?: throw java.io.FileNotFoundException()
                input.use {
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val count = it.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > UploadLimit) throw HttpFailure(413)
                        sink.write(buffer, 0, count)
                        // The last stretch is the host saving the file, so the bar never claims to be finished early.
                        if (length > 0) progress((total.toFloat() / length).coerceAtMost(1f) * .95f)
                    }
                }
            }
        }
        wire.decodeFromString<Attachment>(multipart("uploads",
            MultipartBody.Builder().addFormDataPart("file", name, file)))
    }

    suspend fun voice(file: File, message: JsonObject) = withContext(Dispatchers.IO) {
        if (file.length() !in 1L..25L * 1024 * 1024) throw HttpFailure(413)
        wire.decodeFromString<JsonObject>(multipart("messages/audio", MultipartBody.Builder()
            .addFormDataPart("message", message.toString())
            .addFormDataPart("file", "voice.wav", file.asRequestBody("audio/wav".toMediaType()))))
    }

    suspend fun appIcon(path: String): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        require(isSafeAppIconPath(path))
        val request = Request.Builder().url(pair.origin + "/api/" + path).build()
        client.newCall(request).execute().use { response ->
            if (response.code >= 500 || response.code == 408) throw IOException("Icon temporarily unavailable")
            if (response.code != 200) return@use null
            val body = response.body ?: return@use null
            val mime = body.contentType()?.takeIf { it.type == "image" && it.subtype != "svg+xml" } ?: return@use null
            val limit = 256L * 1024
            val source = body.source()
            if (source.request(limit + 1)) return@use null
            rasterLogo(source.readByteArray(), mime.subtype)
        }
    }

    suspend fun picture(id: String) = withContext(Dispatchers.IO) {
        require(artifactId.matches(id))
        val request = Request.Builder().url(pair.origin + "/api/artifacts/" + id).build()
        client.newCall(request).execute().use { response ->
            val body = response.body ?: throw IOException()
            require(response.code == 200 && body.contentType()?.type == "image")
            val limit = 8L * 1024 * 1024
            require(!body.source().request(limit + 1))
            val bytes = body.source().readByteArray()
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            val edge = maxOf(options.outWidth, options.outHeight)
            require(edge in 1..32768)
            options.inJustDecodeBounds = false
            while (edge / options.inSampleSize.coerceAtLeast(1) > 1536) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    }

    suspend fun exportActivity(path: String, file: File) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(pair.origin + "/api/" + path).build()
        client.newCall(request).execute().use { response ->
            if (response.code != 200) throw HttpFailure(response.code)
            val body = response.body?.takeIf { it.contentType()?.subtype == "csv" } ?: throw IOException()
            val limit = 16L * 1024 * 1024
            if (body.source().request(limit + 1)) throw HttpFailure(413)
            file.writeText(body.source().readUtf8().replace(pair.token, "[redacted]"), Charsets.UTF_8)
        }
    }

    suspend fun exportMemory(open: () -> OutputStream?) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(pair.origin + "/api/memory/export").build()
        client.newCall(request).execute().use { response ->
            if (response.code != 200) throw HttpFailure(response.code)
            val body = response.body?.takeIf { it.contentType()?.subtype == "markdown" } ?: throw IOException()
            if (body.source().request(16L * 1024 * 1024 + 1)) throw HttpFailure(413)
            val markdown = body.source().readUtf8().replace(pair.token, "[redacted]")
            ensureActive()
            (open() ?: throw IOException()).use { it.write(markdown.toByteArray()) }
        }
    }

    suspend inline fun <reified T> get(path: String): T = wire.decodeFromString(request(path))
}
