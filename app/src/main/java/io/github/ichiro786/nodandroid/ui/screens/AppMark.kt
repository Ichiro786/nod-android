package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.R
import io.github.ichiro786.nodandroid.data.LibraryRepository
import kotlinx.coroutines.delay

private fun appBrand(slug: String) = slug.trim().lowercase().removeSuffix("_mcp").removeSuffix("-mcp")
    .replace("-", "").replace("_", "").replace(" ", "")

// Trusted raster copies cover all v0.11.4 direct app SVGs without interpreting host XML.
internal fun bundledAppIcon(slug: String): Int? = when (appBrand(slug)) {
    // Rasterized at 160px from https://logos.composio.dev/api/{slug} with resvg 2.6.2.
    // Keep complex masks, gradients and stroke artwork intact even offline.
    "asana" -> R.drawable.app_asana
    "clickup" -> R.drawable.app_clickup
    "github" -> R.drawable.app_github
    "jira" -> R.drawable.app_jira
    "supabase" -> R.drawable.app_supabase
    "trello" -> R.drawable.app_trello
    "zoom" -> R.drawable.app_zoom
    "composio" -> R.drawable.app_composio
    "discord" -> R.drawable.app_discord
    "qontext" -> R.drawable.app_qontext
    "server" -> R.drawable.app_server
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

@Composable
internal fun AppMark(
    slug: String,
    fallback: String,
    accent: Boolean = false,
    channel: Boolean = false,
    iconPaths: List<String> = emptyList(),
    library: LibraryRepository? = null,
) {
    val brand = appBrand(slug)
    val icon = bundledAppIcon(slug)
    if (brand == "phone") {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Phone, null, Modifier.size(40.dp).padding(4.dp),
            tint = MaterialTheme.colorScheme.onSurface)
        return
    }
    if (icon != null) {
        val monochrome = channel || brand == "github" || brand == "composio" || brand == "server"
        Image(painterResource(icon), null, Modifier.size(40.dp),
            colorFilter = if (monochrome) ColorFilter.tint(MaterialTheme.colorScheme.onSurface) else null)
        return
    }
    var bitmap by remember(library, iconPaths) { mutableStateOf<Bitmap?>(library?.cachedIcon(iconPaths)) }
    LaunchedEffect(library, iconPaths) {
        if (library == null || iconPaths.isEmpty()) return@LaunchedEffect
        bitmap = library.icon(iconPaths)
        if (bitmap == null) {
            delay(library.iconRetryDelayMs(iconPaths))
            bitmap = library.icon(iconPaths)
        }
    }
    val loaded = bitmap
    when {
        loaded != null -> Image(
            loaded.asImageBitmap(), null,
            Modifier.size(40.dp).clip(MaterialTheme.shapes.small).then(
                if (MaterialTheme.colorScheme.surface.luminance() < .2f && remember(loaded) { needsLightPlate(loaded) })
                    Modifier.background(Color.White).padding(3.dp) else Modifier
            ),
        )
        accent || slug.endsWith("_mcp") -> Image(painterResource(R.drawable.app_server), null,
            Modifier.size(40.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface))
        else -> ConnectionMark(appInitial(fallback, slug), channel, accent)
    }
}

internal fun appInitial(label: String, slug: String): String =
    (label.firstOrNull { it.isLetterOrDigit() } ?: slug.firstOrNull { it.isLetterOrDigit() } ?: '?')
        .uppercaseChar().toString()

// Sample a small fixed grid once per bitmap. Preserve brand colors instead of tinting multicolor art.
internal fun needsLightPlate(bitmap: Bitmap): Boolean {
    var dark = 0
    var visible = 0
    for (y in 0 until 12) for (x in 0 until 12) {
        val color = Color(bitmap.getPixel(x * bitmap.width / 12, y * bitmap.height / 12))
        if (color.alpha < .5f) continue
        visible++
        if (color.luminance() < .15f) dark++
    }
    return visible > 0 && dark * 2 > visible
}
