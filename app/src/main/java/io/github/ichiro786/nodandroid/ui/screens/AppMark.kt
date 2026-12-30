package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.data.LibraryRepository
import kotlinx.coroutines.CancellationException

@Composable
internal fun AppMark(
    slug: String,
    fallback: String,
    accent: Boolean = false,
    channel: Boolean = false,
    iconPaths: List<String> = emptyList(),
    library: LibraryRepository? = null,
) {
    val brand = slug.removeSuffix("_mcp")
    val icon = when (brand) {
        "gmail" -> R.drawable.app_gmail
        "googlecalendar" -> R.drawable.app_googlecalendar
        "googledocs" -> R.drawable.app_googledocs
        "googledrive" -> R.drawable.app_googledrive
        "googlesheets" -> R.drawable.app_googlesheets
        "linear" -> R.drawable.app_linear
        "n8n" -> R.drawable.app_n8n
        "notion" -> R.drawable.app_notion
        "outlook" -> R.drawable.app_outlook
        "slack" -> R.drawable.app_slack
        "telegram" -> R.drawable.app_telegram
        "whatsapp" -> R.drawable.app_whatsapp
        else -> null
    }
    if (slug == "phone") {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Phone, null, Modifier.size(40.dp).padding(4.dp),
            tint = MaterialTheme.colorScheme.onSurface)
        return
    }
    if (channel && icon != null) {
        Image(painterResource(icon), null, Modifier.size(40.dp),
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface))
        return
    }
    val catalogPaths = remember(iconPaths) { iconPaths.filter { it.startsWith("apps/catalog/") } }
    val remotePaths = remember(iconPaths, icon) {
        if (icon != null) catalogPaths else iconPaths
    }
    var bitmap by remember(library, remotePaths) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(library, remotePaths) {
        if (library == null || remotePaths.isEmpty()) return@LaunchedEffect
        bitmap = try {
            library.icon(remotePaths)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    val loaded = bitmap
    when {
        loaded != null -> Image(
            loaded.asImageBitmap(), null,
            Modifier.size(40.dp).clip(MaterialTheme.shapes.small),
        )
        icon != null -> Image(painterResource(icon), null, Modifier.size(40.dp))
        else -> ConnectionMark(fallback, channel, accent)
    }
}
