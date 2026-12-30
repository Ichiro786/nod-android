package io.github.ichiro786.nodandroid.ui.picker

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.CancellationException

/** Reuse existing grants only. A profile photo doesn't need library-wide permissions. */
@Composable
internal fun ProfilePhotoPicker(browse: () -> Unit, cancel: () -> Unit, select: (Uri) -> Unit) {
    val app = LocalContext.current.applicationContext
    val media = LocalPhoneMedia.current ?: remember(app) { DeviceMedia(app) }
    val library = remember(media) { PickerLibrary(media) }
    val shelf = library.shelf(false)
    val scope = rememberCoroutineScope()
    library.Load(false)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = browse) { Text("Browse files") }
        TextButton(onClick = cancel) { Text("Cancel") }
    }
    val photos = remember(shelf.items) { shelf.items.filter { it.picture && it.uri.scheme == "content" } }
    when {
        library.access(false) == MediaAccess.None -> Text("Choose one image from Files without sharing your library.")
        shelf.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        photos.isEmpty() -> Text("No photos available here. Try Files.")
        else -> LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.fillMaxWidth().heightIn(max = 400.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(photos, key = { it.uri.toString() }) { item ->
                if (item == photos.last()) LaunchedEffect(item) { library.more(false, scope) }
                val image by produceState<ImageBitmap?>(null, item.uri) {
                    value = try { media.thumbnail(item)?.asImageBitmap() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
                Surface(onClick = { select(item.uri) }, modifier = Modifier.aspectRatio(1f),
                    shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    val bitmap = image
                    if (bitmap == null) Text(item.name, Modifier.padding(8.dp), maxLines = 2)
                    else Image(bitmap, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
    }
}
