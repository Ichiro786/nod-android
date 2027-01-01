package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-local, excluded from cloud and device transfer. No key in saved instance state. */
internal class VoiceSettings(context: Context) {
    private val prefs = context.getSharedPreferences("nod_voice", Context.MODE_PRIVATE)
    val catalog get() = LiveCatalog.cached(prefs.getString("catalog", null))
    val selectedModel get() = prefs.getString("choice", null)
    val model get() = if (!prefs.contains("sealed")) null else prefs.getString("model", null).let {
        if (it.isNullOrBlank() || it.contains("transcribe", true)) catalog.models.first() else it
    }
    val voice get() = prefs.getString("voice", null) ?: "Kore"
    /** What a person reads. A replicated voice is stored as an opaque ID. */
    val voiceLabel get() = voice.let { id -> if (!id.startsWith("voice_")) id else catalog.voices.find { it.name == id }?.label ?: "Your voice" }
    val suffix get() = prefs.getString("suffix", null)
    var consent: Boolean
        get() = prefs.getBoolean("consentDirect", false)
        set(value) = prefs.edit().putBoolean("consentDirect", value).apply()

    private fun secret(): SecretKey {
        val alias = "nod.voice.google"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    suspend fun read(): String = withContext(Dispatchers.IO) {
        val bytes = Base64.decode(requireNotNull(prefs.getString("sealed", null)), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    suspend fun save(key: String, model: String?, remove: Boolean = false,
        choices: LiveCatalog = catalog, voice: String = this.voice) = withContext(Dispatchers.IO) {
        val edit = prefs.edit().remove("consentDirect")
        if (remove) edit.clear() else {
            if (key.isNotBlank()) {
                require(key.length > 8)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, secret())
                check(cipher.iv.size == 12)
                val sealed = cipher.iv + cipher.doFinal(key.encodeToByteArray())
                edit.putString("sealed", Base64.encodeToString(sealed, Base64.NO_WRAP)).putString("suffix", key.takeLast(4))
            }
            if (model != null) {
                liveSetup(model, voice)
                edit.putString("choice", model).putString("voice", voice).putString("catalog", choices.encode())
            }
            edit.putString("model", model)
        }
        check(edit.commit())
    }
}
