package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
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
private val encrypted = stringPreferencesKey("sealed")
private const val alias = "nod.pairing"

internal class PairingStore(context: Context) {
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

    suspend fun load(): Pairing? = withContext(Dispatchers.IO) {
        val saved = store.data.first()[encrypted] ?: return@withContext null
        val bytes = Base64.decode(saved, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
        Pairing.create(plain.substringBefore('\n'), plain.substringAfter('\n'))
    }

    suspend fun save(pair: Pairing?) = withContext(Dispatchers.IO) {
        if (pair == null) {
            store.edit { it.clear() }
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            check(cipher.iv.size == 12)
            val ciphertext = cipher.iv + cipher.doFinal((pair.origin + "\n" + pair.token).encodeToByteArray())
            store.edit { it[encrypted] = Base64.encodeToString(ciphertext, Base64.NO_WRAP) }
        }
    }
}

internal class HttpFailure(val code: Int) : IOException()

internal fun Exception.explanation() = when ((this as? HttpFailure)?.code) {
    401 -> "That token didn’t work. Disconnect and pair again with the current token."
    403 -> "Host not permitted. Check the public URL and the proxy’s Host header."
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
                throw HttpFailure(response.code)
            }
            json?.string()?.replace(pair.token, "[redacted]") ?: throw IOException()
        }
    }

    suspend inline fun <reified T> get(path: String): T = wire.decodeFromString(request(path))
}
