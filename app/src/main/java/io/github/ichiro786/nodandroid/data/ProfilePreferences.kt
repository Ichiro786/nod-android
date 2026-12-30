package io.github.ichiro786.nodandroid.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Only origin components belong in a key, never a pairing URL's credentials, query or path. */
internal fun profileScope(origin: String?): String? {
    val uri = runCatching { URI(origin?.trim() ?: return null) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val defaultPort = when (scheme) {
        "https" -> 443
        "http" -> 80
        else -> return null
    }
    return "$scheme://$host:${uri.port.takeUnless { it == -1 } ?: defaultPort}"
}

internal const val ProfileNameLimit = 64
internal fun profileLabel(value: String): String? = value.trim().takeIf {
    it.isNotEmpty() && it.length <= ProfileNameLimit && it.none(Char::isISOControl)
}

private object Profiles {
    private var store: DataStore<Preferences>? = null

    @Synchronized fun open(context: Context) = store ?: PreferenceDataStoreFactory.create(
        produceFile = { File(context.noBackupFilesDir, "profiles.preferences_pb") },
    ).also { store = it }
}

internal data class ProfileRecord(val name: String?, val alias: String?, val photo: ByteArray?)

internal class ProfilePreferences(context: Context, scope: String) {
    private val app = context.applicationContext
    private val store = Profiles.open(app)
    private val name = stringPreferencesKey("name:$scope")
    private val alias = stringPreferencesKey("alias:$scope")
    private val photo = byteArrayPreferencesKey("photo:$scope")
    val records = store.data.map { ProfileRecord(it[name], it[alias], it[photo]) }

    suspend fun rename(machine: Boolean, value: String) {
        val key = if (machine) alias else name
        store.edit { prefs ->
            if (value.isBlank()) prefs.remove(key) else prefs[key] = requireNotNull(profileLabel(value))
        }
    }

    /** Keep a small, metadata-free crop. No URI grant or original image needed after import. */
    suspend fun changePhoto(uri: Uri?) = withContext(Dispatchers.IO) {
        val bytes = uri?.let {
            require(it.scheme == "content")
            val source = app.contentResolver.decode(it, 768)
            val side = minOf(source.width, source.height)
            val crop = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
            val size = minOf(side, 320)
            ByteArrayOutputStream().use { out ->
                check(Bitmap.createScaledBitmap(crop, size, size, true).compress(Bitmap.CompressFormat.JPEG, 90, out))
                out.toByteArray()
            }
        }
        store.edit { if (bytes == null) it.remove(photo) else it[photo] = bytes }
        Unit
    }
}
