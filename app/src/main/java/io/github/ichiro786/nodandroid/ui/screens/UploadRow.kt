@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.picker.LocalPhoneMedia

/** The files above the composer: a picture of each, how far it has got, and what to do about one that failed. */
@Composable
internal fun UploadRow(files: List<Upload>, waiting: Boolean, retry: (String) -> Unit, remove: (String) -> Unit, hold: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val media = LocalPhoneMedia.current ?: remember { DeviceMedia(context.applicationContext) }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files, key = { it.id }) { file ->
                Surface(Modifier.animateItem().widthIn(max = if (file.error != null) 340.dp else 260.dp), shape = RoundedCornerShape(20.dp),
                    color = if (file.error != null) colors.errorContainer else colors.surfaceContainerHigh,
                    contentColor = if (file.error != null) colors.onErrorContainer else colors.onSurface) {
                    Row(Modifier.heightIn(min = 64.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(colors.secondaryContainer), contentAlignment = Alignment.Center) {
                            val image = file.item?.takeIf { it.picture || it.video }?.let { item ->
                                produceState<ImageBitmap?>(null, item.uri) { value = media.thumbnail(item)?.asImageBitmap() }.value
                            }
                            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(NodIcons.Document, null, tint = colors.onSecondaryContainer)
                            if (file.running) {
                                val part by animateFloatAsState(file.progress, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Upload")
                                Box(Modifier.fillMaxSize().background(colors.scrim.copy(alpha = .45f)), contentAlignment = Alignment.Center) {
                                    CircularWavyProgressIndicator({ part }, Modifier.size(36.dp), color = colors.primaryContainer, trackColor = colors.surface.copy(alpha = .35f))
                                }
                            }
                        }
                        Column(Modifier.weight(1f, fill = false).padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            Text(file.error ?: if (file.running) "${(file.progress * 100).toInt()}%" else "Ready", Modifier.semantics { if (file.error != null) liveRegion = LiveRegionMode.Polite },
                                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                        if (file.error != null && file.item != null) IconButton({ retry(file.id) }) { Icon(Icons.Default.Refresh, "Retry ${file.name}") }
                        IconButton({ remove(file.id) }) { Icon(Icons.Default.Close, "Remove ${file.name}") }
                    }
                }
            }
        }
        if (waiting) Row(verticalAlignment = Alignment.CenterVertically) {
            val failed = files.count { it.error != null }
            Text(if (failed > 0) "Not sent yet. Retry or remove what failed." else "Sends when the upload finishes", Modifier.weight(1f).padding(start = 4.dp),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            TextButton(hold) { Text("Don’t send") }
        }
    }
}
