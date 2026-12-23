package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val artifactTypes = linkedMapOf(
    "docs" to "Documents", "slides" to "Slides", "data" to "Data", "images" to "Images", "files" to "Files",
)
private val artifactSorts = listOf("newest", "oldest", "title")

@Composable
internal fun ArtifactsScreen(
    library: LibraryRepository, padding: PaddingValues, chatName: String, attach: (Attachment) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val filters = Triple(search, type, sort)
    LaunchedEffect(query) {
        delay(250)
        search = query.trim()
    }
    val page = workRead(Triple(library, filters, refresh), Unit) { library.artifacts(search, type, artifactSorts[sort]) }
    val initial = remember(library, filters, refresh) {
        if (type == null && search.isEmpty() && sort == 0) library.recentArtifacts() else null
    }
    val visible = page.value ?: initial
    val online = LocalConnection.current == Connection.Connected
    val paging = key(filters, refresh) { rememberWorkAction() }
    val action = rememberWorkAction()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf<ArtifactEntry?>(null) }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Artifacts", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                WorkField(query, { if (library.safeInput(it)) query = it.take(200) }, "Search artifacts")
                NodSegments(listOf("Newest", "Oldest", "Title"), sort) { sort = it }
                OutlinedButton({ filter = true }) { Text(type?.let { artifactTypes[it] } ?: "All file types") }
                WorkError(if (page.error) "Couldn’t load artifacts." else null) { page.retry++ }
                WorkError(paging.error)
                if (visible == null && !page.error) WorkLoading()
                if (visible?.artifacts?.isEmpty() == true) {
                    if (search.isEmpty() && type == null) EmptyPanel("No artifacts yet", "Files Nod creates will appear here.")
                    else EmptyPanel("No matching artifacts")
                }
            }
        }
        itemsIndexed(visible?.artifacts.orEmpty(), key = { _, entry -> entry.id }) { index, entry ->
            Surface(onClick = { selected = entry.id }, enabled = online && page.value != null, color = MaterialTheme.colorScheme.surfaceContainer,
                shape = groupShape(index, visible?.artifacts.orEmpty().size)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val file = entry.artifact
                    val preview = if (entry.type == "images" && file.size in 1L..2_097_152L)
                        workRead(library to file.id, Unit) { library.thumbnail(file) }.value else null
                    if (preview != null) Image(preview.asImageBitmap(), null,
                        Modifier.size(52.dp).clip(MaterialTheme.shapes.medium), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else ConnectionMark(if (entry.type == "images") "▧" else "▤", accent = entry.type == "images")
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${artifactTypes[entry.type] ?: "File"} · Version ${entry.version}", style = MaterialTheme.typography.labelMedium)
                        Text(local(entry.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton({ delete = entry }, enabled = online && page.value != null) { Icon(Icons.Default.Delete, "Delete ${entry.title}") }
                }
            }
        }
        page.value?.next?.let { cursor ->
            item {
                OutlinedButton({
                    paging.perform("Couldn’t load more artifacts.") {
                        val next = library.artifacts(search, type, artifactSorts[sort], cursor)
                        page.value = next.copy(artifacts = (page.value?.artifacts.orEmpty() + next.artifacts).distinctBy { it.id })
                    }
                }, Modifier.fillMaxWidth(), enabled = !paging.busy) {
                    Text(if (paging.busy) "Loading…" else "Load more")
                }
            }
        }
    }
    page.value?.artifacts?.find { it.id == selected }?.let { item ->
        ArtifactDetail(library, item, chatName, { selected = null }, attach) { latest ->
            page.value = page.value?.let { current ->
                current.copy(artifacts = current.artifacts.map {
                    if (it.id != item.id) it else it.copy(version = latest.version, createdAt = latest.createdAt, artifact = latest.artifact)
                })
            }
        }
    }
    delete?.let { item ->
        ConnectionForm("Delete artifact?", { if (!action.busy) delete = null }) {
            Text("Delete ${item.title} and all its versions from Nod.")
            WorkError(action.error)
            Button({
                action.perform("Couldn’t delete this artifact.") {
                    library.deleteArtifact(item.id)
                    delete = null
                    refresh++
                }
            }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text("Delete all versions") }
            FilledTonalButton({ delete = null }, enabled = !action.busy) { Text("Keep artifact") }
        }
    }
    if (filter) ConnectionForm("File type", { filter = false }) {
        FilledTonalButton({ type = null; filter = false }) { Text("All file types") }
        artifactTypes.forEach { (id, label) ->
            FilledTonalButton({ type = id; filter = false }) { Text(label) }
        }
    }
}

@Composable
private fun ArtifactDetail(
    library: LibraryRepository, entry: ArtifactEntry, chatName: String, close: () -> Unit, attach: (Attachment) -> Unit,
    updated: (ArtifactVersion) -> Unit,
) {
    val versions = workRead(library to entry.id, Unit) { library.versions(entry.id) }
    LaunchedEffect(versions.value) { versions.value?.firstOrNull()?.let(updated) }
    val context = LocalContext.current
    val save = rememberArtifactSave(library)
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedVersion = versions.value?.let { values -> values.find { it.artifact.id == selection } ?: values.firstOrNull() }
    val file = selectedVersion?.artifact ?: entry.artifact
    ConnectionForm(entry.title, { if (!save.busy) close() }) {
        WorkError(if (versions.error) "Couldn’t load versions. Showing the version from the library." else null) { versions.retry++ }
        WorkError(save.error)
        if (versions.value == null && !versions.error) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (versions.value.orEmpty().size > 1) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton({ expanded = true }) { Text("Version ${selectedVersion?.version ?: entry.version} ▾") }
                DropdownMenu(expanded, { expanded = false }) {
                    versions.value.orEmpty().forEach { version ->
                        DropdownMenuItem(
                            text = { Text("Version ${version.version} · ${local(version.createdAt)}") },
                            onClick = { selection = version.artifact.id; expanded = false },
                        )
                    }
                }
            }
        }
        Text(file.name, style = MaterialTheme.typography.titleMedium)
        Text("${local(selectedVersion?.createdAt ?: entry.createdAt)} · ${android.text.format.Formatter.formatFileSize(context, file.size)}",
            style = NodMono)
        key(file.id) {
            ArtifactPreview(library, file, versions.value?.firstOrNull()?.artifact?.id == file.id) {
                selection = null
                versions.retry++
            }
        }
        Button({ attach(file.attachment()) }, Modifier.fillMaxWidth(), enabled = !save.busy) {
            Text("Attach to $chatName", maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        SaveCopyButton(save, file)
    }
}

/** A chat attachment opened from its chip: the same preview and Save a copy as the Artifacts library. */
@Composable
internal fun AttachmentSheet(library: LibraryRepository, attachment: Attachment, close: () -> Unit) {
    val save = rememberArtifactSave(library)
    var currentId by rememberSaveable(attachment.id) { mutableStateOf(attachment.id) }
    val metadata = workRead(library to currentId, Unit) { library.artifactMetadata(currentId) }
    val file = metadata.value ?: attachment.file()
    ConnectionForm(file.name.ifBlank { "Attachment" }, { if (!save.busy) close() }) {
        WorkError(save.error)
        WorkError(if (metadata.error) "Couldn’t load file details." else null) { metadata.retry++ }
        if (metadata.value == null && !metadata.error) {
            WorkLoading()
            return@ConnectionForm
        }
        if (file.size >= 0) {
            Text(listOfNotNull(file.version?.let { "Version ${it.version}" }, file.mime,
                android.text.format.Formatter.formatFileSize(LocalContext.current, file.size)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
        }
        key(file.id) {
            ArtifactPreview(library, file, metadata.value != null) { currentId = it.id }
        }
        SaveCopyButton(save, file)
        TextButton(close, Modifier.fillMaxWidth(), enabled = !save.busy) { Text("Close") }
    }
}

@Composable
private fun SaveCopyButton(save: ArtifactSave, file: ArtifactFile) {
    OutlinedButton({ save.launch(file) }, Modifier.fillMaxWidth(), enabled = !save.busy) {
        Text(if (save.saving) "Saving…" else "Save a copy")
    }
    save.saved?.let { Text("Saved $it", color = MaterialTheme.colorScheme.tertiary) }
}

/** Save a copy through the system document picker. [busy] covers both the picker and the download. */
private class ArtifactSave(
    val saving: Boolean, val busy: Boolean, val error: String?, val saved: String?, val launch: (ArtifactFile) -> Unit,
)

@Composable
private fun rememberArtifactSave(library: LibraryRepository): ArtifactSave {
    val context = LocalContext.current
    val save = rememberWorkAction()
    var pickFile by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var pickerError by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val target = result.data?.data
        val exporting = pickFile?.let { ArtifactFile(it[0], it[1], it[2], it[3].toLong()) }
        pickFile = null
        if (target != null && target.scheme == "content" && exporting != null) {
            save.perform("Couldn’t save this file. Check your connection and storage.") {
                try {
                    library.saveArtifact(exporting) { context.contentResolver.openOutputStream(target, "w") }
                    saved = exporting.name
                } catch (e: Exception) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
                    }
                    throw e
                }
            }
        }
    }
    return ArtifactSave(save.busy, save.busy || pickFile != null,
        save.error ?: if (pickerError) "No file picker available." else null, saved) { file ->
        pickerError = false
        saved = null
        pickFile = arrayListOf(file.id, file.name, file.mimeType, file.size.toString())
        try {
            picker.launch(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(android.content.Intent.CATEGORY_OPENABLE)
                .setType(file.mimeType.takeIf { it.matches(Regex("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+")) }
                    ?: "application/octet-stream")
                .putExtra(android.content.Intent.EXTRA_TITLE, file.name.substringAfterLast('/').take(200)))
        } catch (_: android.content.ActivityNotFoundException) {
            pickFile = null
            pickerError = true
        }
    }
}

private sealed interface Preview {
    data class Text(val text: String, val shortened: Boolean) : Preview
    data class Image(val bitmap: Bitmap, val pageCount: Int = 1) : Preview
}

private const val maxPreviewSize = 12L * 1024 * 1024

@Composable
private fun ArtifactPreview(library: LibraryRepository, file: ArtifactFile, editable: Boolean, saved: (ArtifactFile) -> Unit) {
    val mime = file.mime
    val workbook = file.extension == "xlsx" || mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    val tsv = file.extension == "tsv" || mime == "text/tab-separated-values"
    val csv = tsv || file.extension == "csv" || mime == "text/csv"
    if (file.size in 1L..1_048_576L && (csv || workbook)) {
        val data = workRead(library to file.id, Unit) {
            withContext(Dispatchers.IO) {
                val bytes = library.artifactPreview(file, false)
                require(bytes.size.toLong() == file.size)
                if (workbook) workbookSheet(bytes) else csvSheet(bytes, tsv)
            }
        }
        if (!data.error) {
            val sheet = data.value
            if (sheet == null) WorkLoading() else SheetGrid(library, file, sheet, editable, saved)
            return
        }
        WorkError("Couldn’t open this sheet safely. Save a copy to use a spreadsheet app.") { data.retry++ }
    }
    val text = csv || file.markdown || mime.startsWith("text/") || mime in setOf("application/json", "application/xml", "application/x-ndjson")
    val pdf = mime == "application/pdf"
    val raster = mime in setOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp", "image/avif")
    if ((!text && !pdf && !raster) || (!text && file.size > maxPreviewSize)) {
        Text("Save a copy to open this file in another app.")
        return
    }
    if (file.size == 0L) {
        Text("This file is empty.")
        return
    }
    val cache = LocalContext.current.cacheDir
    var page by remember { mutableIntStateOf(0) }
    val original = workRead(library to file.id, Unit) { library.artifactPreview(file, text) }
    val bytes = original.value
    WorkError(if (original.error) "Couldn’t load the preview." else null) { original.retry++ }
    if (bytes == null) {
        if (!original.error) WorkLoading()
        return
    }
    val preview = workRead(file.id to page, bytes) {
        withContext(Dispatchers.IO) {
            when {
                text -> Preview.Text(bytes.decodeToString().take(12_000), file.size > bytes.size || bytes.size > 12_000)
                pdf -> renderPdf(bytes, cache, page)
                else -> {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    var sample = 1
                    while (maxOf(options.outWidth, options.outHeight) / sample > 1600) sample *= 2
                    options.inJustDecodeBounds = false
                    options.inSampleSize = sample
                    Preview.Image(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw IOException())
                }
            }
        }
    }
    WorkError(if (preview.error) "Couldn’t display the preview. Try saving a copy." else null) { preview.retry++ }
    when (val result = preview.value) {
        is Preview.Text -> Panel {
            if (file.markdown) {
                val system = LocalUriHandler.current
                val links = remember(system) {
                    object : UriHandler {
                        override fun openUri(uri: String) {
                            if (httpsAddress(uri) != null) runCatching { system.openUri(uri) }
                        }
                    }
                }
                ReplyText(result.text.removePrefix("\uFEFF"), links)
            } else SelectionContainer { Text(result.text, style = NodMono) }
            if (result.shortened) Text("Preview shortened. Save a copy for the full file.")
        }
        is Preview.Image -> {
            var full by remember(result.bitmap) { mutableStateOf(false) }
            if (full) FullImage(result.bitmap) { full = false }
            Surface({ full = true }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Image(result.bitmap.asImageBitmap(), if (pdf) "PDF page ${page + 1}" else "Image preview",
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(8.dp))
            }
            if (result.pageCount > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton({ page-- }, enabled = page > 0) { Text("Previous") }
                Text("${page + 1} of ${result.pageCount}", style = NodMono)
                FilledTonalButton({ page++ }, enabled = page + 1 < result.pageCount) { Text("Next") }
            }
        }
        null -> if (!preview.error) WorkLoading()
    }
}

private fun renderPdf(bytes: ByteArray, cache: File, number: Int): Preview.Image {
    val file = File.createTempFile("nod-preview-", ".pdf", cache)
    try {
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(number).use { page ->
                    val scale = 1200f / maxOf(page.width, page.height).coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return Preview.Image(bitmap, renderer.pageCount)
                }
            }
        }
    } finally {
        file.delete()
    }
}

@Composable
private fun SheetGrid(
    library: LibraryRepository, file: ArtifactFile, sheet: ArtifactSheet, editable: Boolean, saved: (ArtifactFile) -> Unit,
) {
    val canEdit = remember(sheet, editable) { editable && sheet.rows.any { row -> row.any { it.edit != null } } }
    var selected by remember(sheet) { mutableStateOf<Pair<Int, Int>?>(null) }
    val columns = remember(sheet) { sheet.rows.maxOfOrNull { it.size } ?: 0 }
    Text(if (canEdit) "Tap a cell to save a new version." else "Read only · Open the latest version or save a copy.",
        style = MaterialTheme.typography.bodySmall)
    if (columns == 0) {
        Text("This sheet is empty.")
        return
    }
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        LazyColumn(Modifier.width((columns * 128).dp).heightIn(max = 288.dp)) {
            itemsIndexed(sheet.rows) { r, row ->
                Row {
                    row.forEachIndexed { c, cell ->
                        Surface(onClick = { selected = r to c }, modifier = Modifier.width(128.dp).height(56.dp).padding(2.dp),
                            shape = MaterialTheme.shapes.small, color = if (r == 0) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                                Text(cell.value.ifEmpty { "Empty" }, style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { (r, c) ->
        val cell = sheet.rows[r][c]
        val edit = cell.edit.takeIf { editable }
        var draft by remember(cell) { mutableStateOf(cell.value) }
        val action = rememberWorkAction()
        AlertDialog(
            onDismissRequest = { if (!action.busy) selected = null },
            title = { Text("Row ${r + 1} · Column ${c + 1}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(draft, { if (it.length <= 32767 && library.safeInput(it)) draft = it },
                        readOnly = edit == null || action.busy, maxLines = 5, label = { Text("Cell value") })
                    WorkError(action.error)
                }
            },
            confirmButton = {
                if (edit != null) Button({
                    action.perform("Couldn’t save this value. Check the cell format and connection.") {
                        saved(library.editArtifact(file, edit, draft))
                        selected = null
                    }
                }, enabled = draft != cell.value && !action.busy) {
                    Text(if (action.busy) "Saving…" else "Save version")
                }
            },
            dismissButton = { TextButton({ selected = null }, enabled = !action.busy) { Text("Close") } },
        )
    }
}

@Composable
private fun FullImage(bitmap: Bitmap, close: () -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize()) {
            Image(bitmap.asImageBitmap(), "Full image", Modifier.fillMaxSize()
                .pointerInput(bitmap) {
                    detectTransformGestures { center, delta, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 5f)
                        val middle = Offset(size.width / 2f, size.height / 2f)
                        val focus = center - middle
                        val proposed = focus + (pan - focus) * (next / scale) + delta
                        val bounds = middle * (next - 1f)
                        pan = Offset(proposed.x.coerceIn(-bounds.x, bounds.x), proposed.y.coerceIn(-bounds.y, bounds.y))
                        scale = next
                    }
                }.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = pan.x
                    translationY = pan.y
                })
            FilledTonalButton(close, Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp)) {
                Text("Close")
            }
        }
    }
}
