package io.github.ichiro786.nodandroid.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import io.github.ichiro786.nodandroid.data.ProfilePreferences
import io.github.ichiro786.nodandroid.data.profileScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal data class LocalProfile(
    val machine: String,
    val name: String? = null,
    val photo: ImageBitmap? = null,
    val alias: String? = null,
)

@Composable
internal fun rememberLocalProfile(origin: String?): LocalProfile {
    val app = LocalContext.current.applicationContext
    val scope = remember(origin) { profileScope(origin) }
    val initial = remember(origin) { LocalProfile(serverName(origin) ?: "Nod") }
    if (scope == null) return initial
    return key(scope) {
        remember(app, scope, initial) {
            ProfilePreferences(app, scope).records.map { record ->
                val image = record.photo?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                LocalProfile(record.alias ?: initial.machine, record.name, image, record.alias)
            }.catch { if (it !is IOException) throw it }.flowOn(Dispatchers.IO)
        }.collectAsState(initial).value
    }
}

@Composable
internal fun ProfileAvatar(profile: LocalProfile, modifier: Modifier = Modifier, fallback: String = "You") {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(CircleShape).background(colors.secondaryContainer), contentAlignment = Alignment.Center) {
        if (profile.photo != null) {
            Image(profile.photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(initialOf(profile.name ?: fallback), style = MaterialTheme.typography.titleMedium,
                color = colors.onSecondaryContainer)
        }
    }
}
