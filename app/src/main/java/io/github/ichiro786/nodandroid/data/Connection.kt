package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.BufferedSink
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

private val Context.pairingStore by preferencesDataStore("pairing")
private val signInKey = stringPreferencesKey("modelSignIn")
private val summaryKey = stringPreferencesKey("workSummary")
private val encrypted = stringPreferencesKey("sealed")
private val setupKey = stringPreferencesKey("phoneSetup")
private const val alias = "nod.pairing"

internal class PairingStore(private val context: Context) {
    private val store = context.pairingStore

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
        PhoneAlerts(context).clear()
        if (pair == null) {
            store.edit { it.clear() }
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            check(cipher.iv.size == 12)
            val ciphertext = cipher.iv + cipher.doFinal((pair.origin + "\n" + pair.token).encodeToByteArray())
            store.edit {
                it.remove(summaryKey)
                it.remove(signInKey)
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

    suspend fun saveSignIn(value: String?) = withContext(Dispatchers.IO) {
        val pairing = store.data.first()[encrypted] ?: return@withContext
        val encoded = value?.let {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            check(cipher.iv.size == 12)
            cipher.updateAAD("modelSignIn:$pairing".encodeToByteArray())
            Base64.encodeToString(cipher.iv + cipher.doFinal(it.encodeToByteArray()), Base64.NO_WRAP)
        }
        store.edit {
            if (it[encrypted] == pairing) {
                if (encoded == null) it.remove(signInKey) else it[signInKey] = encoded
            }
        }
        Unit
    }

    suspend fun signIn(): String? = withContext(Dispatchers.IO) {
        val prefs = store.data.first()
        val pairing = prefs[encrypted] ?: return@withContext null
        val bytes = Base64.decode(prefs[signInKey] ?: return@withContext null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("modelSignIn:$pairing".encodeToByteArray())
        cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    suspend fun saveSetup(stage: PhoneSetup) {
        store.edit { it[setupKey] = stage.name }
    }
}

internal class HttpFailure(val code: Int) : IOException()

internal fun Exception.explanation() = when ((this as? HttpFailure)?.code) {
    401 -> "That token didn’t work. Disconnect and pair again with the current token."
    403 -> "Host not permitted. Check the public URL and the proxy’s Host header."
    413 -> "That file is too large. Choose a smaller file."
    409 -> "This conversation or request changed. Refresh and try again."
    400 -> "Nod couldn’t accept this answer. Check it and try again."
    503 -> "Check that Nod has a model configured on your computer."
    else -> "Can’t reach your computer. Check the address and connection."
}

internal class NodApi(val pair: Pairing) {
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
        }.build()

    private val events = EventSources.createFactory(client.newBuilder().readTimeout(0, TimeUnit.SECONDS).build())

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
        Request.Builder().url(pair.origin + "/api/events").build(), listener,
    )

    suspend fun request(
        path: String,
        body: JsonObject? = null,
        method: String = if (body == null) "GET" else "POST",
    ): String = withContext(Dispatchers.IO) {
        val requestBody = body?.toString()?.toRequestBody("application/json".toMediaType())
            ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody() else null
        val request = Request.Builder().url(pair.origin + "/api/" + path).method(method, requestBody)
        client.newCall(request.build()).execute().use { response ->
            val json = response.body?.takeIf { it.contentType()?.subtype == "json" }
            if (response.code != 200) {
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
                throw HttpFailure(response.code)
            }
            json?.string()?.replace(pair.token, "[redacted]") ?: throw IOException()
        }
    }

    private fun multipart(path: String, form: MultipartBody.Builder): String {
        val request = Request.Builder().url(pair.origin + "/api/" + path)
            .post(form.setType(MultipartBody.FORM).build()).build()
        return client.newBuilder().readTimeout(130, TimeUnit.SECONDS).build()
            .newCall(request).execute().use { response ->
                if (response.code != 200) throw HttpFailure(response.code)
                response.body?.takeIf { it.contentType()?.subtype == "json" }
                    ?.string()?.replace(pair.token, "[redacted]") ?: throw IOException()
            }
    }

    suspend fun upload(resolver: ContentResolver, uri: Uri): Attachment = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }?.substringAfterLast('/')?.take(200)?.takeIf { it.isNotBlank() && !it.contains(pair.token) } ?: "attachment"
        val mime = resolver.getType(uri)?.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val file = object : RequestBody() {
            override fun contentType() = mime
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                val input = resolver.openInputStream(uri) ?: throw IOException()
                input.use {
                    val buffer = ByteArray(32768)
                    var total = 0
                    while (true) {
                        val count = it.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 90 * 1024 * 1024) throw HttpFailure(413)
                        sink.write(buffer, 0, count)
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
            .addFormDataPart("file", "voice.m4a", file.asRequestBody("audio/mp4".toMediaType()))))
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
