package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Notes an area shows before "View all". */
private const val AreaPreview = 4

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MemoryScreen(
    trust: TrustRepository, online: Boolean, padding: PaddingValues,
    segment: TrustSegment, choose: ((TrustSegment) -> Unit)?, openSkills: () -> Unit, openActivity: () -> Unit,
) {
    val read = workRead(trust, online, keep = "memory") { trust.memory() }
    val action = rememberWorkAction()
    var query by remember { mutableStateOf("") }
    var area by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<MemoryNote?>(null) }
    var archived by remember { mutableStateOf<ArchivedNote?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var later by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var forgetting by remember { mutableStateOf<MemoryNote?>(null) }
    forgetting?.let { note ->
        TrustConfirm("Forget this note?", "“${note.text.take(120)}” is removed from Nod’s memory for good.", "Forget", { forgetting = null }) {
            forgetting = null
            action.perform("Couldn’t forget this note.") { read.value = trust.forgetNote(note) }
        }
    }
    val colors = MaterialTheme.colorScheme
    val resolver = LocalContext.current.contentResolver
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) action.perform("Couldn’t export your memory.") {
            trust.exportNotes { resolver.openOutputStream(uri, "wt") }
            notice = "Memory exported"
        }
    }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        trustHeading(segment, choose)
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Tell it once.", style = MaterialTheme.typography.headlineMedium)
                    Text("Notes come from your own words. Edit one, or swipe it left to forget.", color = colors.onSurfaceVariant)
                }
                Box(Modifier.size(64.dp).background(colors.secondaryContainer, MaterialShapes.Sunny.toShape()), contentAlignment = Alignment.Center) {
                    Icon(io.github.ichiro786.nodandroid.ui.components.NodIcons.Memory, null, tint = colors.onSecondaryContainer)
                }
            }
        }
        item { TrustReadStatus(read, "Memory is unavailable. Check the server’s Memory settings and try again.") }
        read.value?.let { view ->
            val queue = view.toReview(later)
            if (queue.isNotEmpty() && query.isBlank()) item(key = "review") {
                val note = queue.first()
                ReviewCard(note, queue.size, online && !action.busy, later = { later = later + note.path }, edit = { editing = note }) {
                    action.perform("Couldn’t save this note.") { read.value = trust.editNote(note, note.text, note.expires, true) }
                }
            }
            item {
                TrustSearch(query, { query = it }, "Search ${counted(view.notes.size, "note")}") {
                    IconButton({ filters = !filters; if (!filters) { stage = null; area = null } }) {
                        Icon(if (filters) Icons.Default.Close else NodIcons.Tune, if (filters) "Clear filters" else "Filter notes")
                    }
                }
            }
            if (filters) item(key = "filters") {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrustPicker(memoryStages[stage] ?: "All stages", listOf(null to "All stages") + memoryStages.toList()) { stage = it }
                    TrustPicker(memoryAreas[area] ?: "All areas", listOf(null to "All areas") + memoryAreas.toList()) { area = it }
                }
            }
            val notes = view.matchingNotes(query, area, stage)
            val archive = if (stage == "archive") view.archive.filter {
                (area == null || it.area == area) && it.text.contains(query.trim(), ignoreCase = true)
            } else emptyList()
            if (notes.isEmpty() && archive.isEmpty()) item {
                if (query.isBlank() && stage == null && area == null) {
                    EmptyPanel("No notes yet", "Add a note or import one to give Nod context for future chats.")
                } else EmptyPanel("No matching notes") { query = ""; stage = null; area = null; filters = false }
            }
            memoryAreas.forEach { (key, title) ->
                val active = notes.filter { it.area == key }
                val inactive = archive.filter { it.area == key }
                if (active.isNotEmpty() || inactive.isNotEmpty()) item {
                    Text(title, Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                }
                // A long area shows its latest few until asked for the rest; a search always shows every match.
                val whole = query.isNotBlank() || key in opened || active.size <= AreaPreview + 1
                itemsIndexed(if (whole) active else active.take(AreaPreview), key = { _, item -> item.path }) { _, note ->
                    val source = when {
                        note.learnedFrom == "email" -> "Learned from sent messages"
                        note.sources.firstOrNull()?.channel == "telegram" -> "From Telegram"
                        note.sources.firstOrNull()?.channel == "whatsapp" -> "From WhatsApp"
                        note.sources.isNotEmpty() -> "From your message"
                        else -> memoryStages[note.status] ?: "Memory note"
                    }
                    SwipeReveal("Forget", online && !action.busy, { forgetting = note }, Modifier.animateItem()) {
                        TrustCard(note.text, "$source · ${moment(note.updated)}", Icons.Default.Edit, "Edit note", MaterialTheme.shapes.extraLarge) { editing = note }
                    }
                }
                if (!whole) item(key = "more:$key") { TextButton({ opened = opened + key }) { Text("View all (${active.size})") } }
                itemsIndexed(inactive, key = { _, item -> "${item.path}/${item.archived}" }) { index, note ->
                    TrustCard(note.text, "Let go · ${moment(note.archived)}", Icons.Default.Info, "Review note", groupShape(index, inactive.size)) { archived = note }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ sheet = "Add note" }, enabled = online && !action.busy) { Text("Add note") }
                    OutlinedButton({ sheet = "Import notes" }, enabled = online && !action.busy) { Text("Import") }
                    OutlinedButton({ export.launch("nod-memory.md") }, enabled = online && !action.busy) { Text("Export") }
                }
                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                WorkError(action.error)
            }
            item {
                Panel {
                    Text("Memory settings", style = MaterialTheme.typography.titleMedium)
                    MemorySwitch("Save new notes", view.saving, online && !action.busy) { enabled ->
                        action.perform("Couldn’t change note saving.") { read.value = trust.memorySettings("saving", enabled) }
                    }
                    MemorySwitch("Remember sensitive topics", view.sensitive, online && !action.busy) { enabled ->
                        action.perform("Couldn’t change sensitive memory settings.") {
                            read.value = trust.memorySettings("sensitive", enabled)
                        }
                    }
                    Text("With sensitive topics off, Nod remembers them when you ask.", style = MaterialTheme.typography.bodySmall)
                    FilledTonalButton({ read.retry++ }, enabled = online && !action.busy) { Text("Refresh memory") }
                }
            }
        }
        item {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                SettingsRow("Skills", "Learned procedures and skills you added", io.github.ichiro786.nodandroid.ui.components.NodIcons.Spark, openSkills)
            }
        }
        usageLink(openActivity)
    }
    when (sheet) {
        "Add note" -> NoteEditor(trust, online, null, { sheet = null }) { read.value = it }
        "Import notes" -> NoteImport(trust, online, { sheet = null }) {
            read.value = it
            query = ""
            area = null
            stage = null
            notice = it.imported?.let { result ->
                "${result.added} added · ${result.existing} already saved · ${result.skipped} skipped"
            }
        }
    }
    editing?.let { note -> NoteEditor(trust, online, note, { editing = null }) { read.value = it } }
    archived?.let { note -> ArchivedNoteSheet(trust, online, note, { archived = null }) { read.value = it } }
}

@Composable
internal fun TrustSearch(query: String, change: (String) -> Unit, hint: String, trailing: (@Composable () -> Unit)? = null) {
    TextField(query, change, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
        placeholder = { Text(hint) }, leadingIcon = { Icon(Icons.Default.Search, null) }, trailingIcon = trailing,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
        ))
}

@Composable
internal fun <T> TrustPicker(label: String, choices: List<Pair<T, String>>, choose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }) { Text(label) }
        DropdownMenu(open, { open = false }) {
            choices.forEach { (value, title) ->
                DropdownMenuItem({ Text(title) }, { open = false; choose(value) })
            }
        }
    }
}

@Composable
internal fun TrustCard(
    title: String, detail: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String, shape: androidx.compose.ui.graphics.Shape = groupShape(0, 1), open: () -> Unit,
) {
    Surface(onClick = open, shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 3)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            WorkBadge(icon, description)
        }
    }
}

@Composable
private fun MemorySwitch(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, change, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label })
    }
}

/** Notes Nod heard once and hasn't had confirmed, minus the ones put off for this visit. */
internal fun MemoryView.toReview(later: Collection<String>) = notes.filter { it.status == "tentative" && it.path !in later }

@Composable
private fun ReviewCard(note: MemoryNote, count: Int, enabled: Boolean, later: () -> Unit, edit: () -> Unit, keep: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = MaterialTheme.shapes.extraLarge,
        color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Nod isn’t sure about this · " + if (count == 1) "1 to check" else "1 of $count to check",
                style = MaterialTheme.typography.labelLarge)
            Text(note.text, style = MaterialTheme.typography.titleMedium)
            Text("You mentioned it once, ${moment(note.sources.firstNotNullOfOrNull { it.at } ?: note.updated)}. Is it right?",
                style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(keep, enabled = enabled) { Text("Yes, keep it") }
                TextButton(edit, enabled = enabled) { Text("Edit or forget", color = colors.onTertiaryContainer) }
                TextButton(later) { Text("Later", color = colors.onTertiaryContainer) }
            }
        }
    }
}

@Composable
private fun NoteEditor(
    trust: TrustRepository, online: Boolean, note: MemoryNote?, close: () -> Unit, updated: (MemoryView) -> Unit,
) {
    val action = rememberWorkAction()
    var area by remember { mutableStateOf(note?.area ?: "about") }
    var text by remember { mutableStateOf(note?.text.orEmpty()) }
    var expiry by remember { mutableStateOf(note?.expires.orEmpty()) }
    var forgetting by remember { mutableStateOf(false) }
    val date = expiry.trim().ifEmpty { null }
    val validDate = date == null || runCatching { LocalDate.parse(date).toString() == date }.getOrDefault(false)
    val enabled = online && !action.busy
    val valid = text.isNotBlank() && text.trim().length <= NoteLimit && validDate
    val changed = note == null || text.trim() != note.text || date != note.expires
    val save: (Boolean) -> Unit = { confirm ->
        action.perform("Couldn’t save this note. Check the text and date.") {
            updated(if (note == null) trust.addNote(area, text, date) else trust.editNote(note, text, date, confirm))
            close()
        }
    }
    TrustSheet(if (note == null) "Add note" else "Edit note", action, close) {
        if (note == null) TrustPicker(memoryAreas.getValue(area), memoryAreas.toList()) { area = it }
        else Text("${memoryAreas[note.area] ?: note.area} · ${memoryStages[note.status] ?: "Memory note"}")
        WorkField(text, { text = it }, "Note", !action.busy, singleLine = false)
        WorkField(expiry, { expiry = it }, "Expires (YYYY-MM-DD, optional)", !action.busy)
        if (!validDate) Text("Enter a valid date such as 2027-01-31.", color = MaterialTheme.colorScheme.error)
        if (text.trim().length > NoteLimit) Text("Use $NoteLimit characters or fewer.", color = MaterialTheme.colorScheme.error)
        Button({ save(false) }, Modifier.fillMaxWidth(), enabled = enabled && valid && changed) { Text("Save note") }
        if (note != null) {
            if (note.status != "stated") {
                OutlinedButton({ save(true) }, Modifier.fillMaxWidth(), enabled = enabled && valid) { Text("Confirm note") }
            }
            OutlinedButton({
                action.perform("Couldn’t archive this note.") { updated(trust.archiveNote(note)); close() }
            }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Let go") }
            OutlinedButton({ forgetting = true }, enabled = enabled) { Text("Forget permanently") }
        }
    }
    if (forgetting && note != null) {
        TrustConfirm("Forget this note?", "This permanently removes the note from Nod’s memory.", "Forget",
            { forgetting = false }) {
            forgetting = false
            action.perform("Couldn’t forget this note.") { updated(trust.forgetNote(note)); close() }
        }
    }
}

@Composable
private fun ArchivedNoteSheet(
    trust: TrustRepository, online: Boolean, note: ArchivedNote, close: () -> Unit, updated: (MemoryView) -> Unit,
) {
    val action = rememberWorkAction()
    var confirming by remember { mutableStateOf<Boolean?>(null) }
    val change: (Boolean) -> Unit = { restore ->
        action.perform(if (restore) "Couldn’t restore this note." else "Couldn’t forget this note.") {
            updated(trust.archivedNote(note, restore))
            close()
        }
    }
    TrustSheet("Let go", action, close) {
        Text("${note.reason.statusLabel()} · ${local(note.archived)}", style = MaterialTheme.typography.labelLarge)
        SelectionContainer { Text(note.text) }
        Button({
            if (note.reason == "superseded") confirming = true else change(true)
        }, Modifier.fillMaxWidth(), enabled = online && !action.busy) { Text("Restore note") }
        FilledTonalButton({ confirming = false }, enabled = online && !action.busy) { Text("Forget permanently") }
    }
    confirming?.let { restore ->
        TrustConfirm(
            if (restore) "Restore this version?" else "Forget this note?",
            if (restore) "Restoring this version can move a newer version to Let go."
            else "This permanently removes the archived note.",
            if (restore) "Restore" else "Forget", { confirming = null },
        ) {
            confirming = null
            change(restore)
        }
    }
}

@Composable
private fun NoteImport(trust: TrustRepository, online: Boolean, close: () -> Unit, imported: (MemoryView) -> Unit) {
    val action = rememberWorkAction()
    var text by remember { mutableStateOf("") }
    var reviewed by remember { mutableStateOf<List<ImportedNote>?>(null) }
    val resolver = LocalContext.current.contentResolver
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) action.perform("Couldn’t read this file. Choose a UTF-8 text file under 240 KB.") {
            text = readTrustDocument(resolver, uri, 240_000)
        }
    }
    TrustSheet("Import notes", action, close) {
        val notes = reviewed
        if (notes == null) {
            Text("Paste or open a text file with one note per line. Use headings such as About you or Preferences to group notes.")
            OutlinedButton({ file.launch(arrayOf("text/*", "application/octet-stream")) }, enabled = !action.busy) {
                Text("Choose file")
            }
            WorkField(text, { text = it }, "Notes to import", !action.busy, singleLine = false)
            Button({
                action.perform("No usable notes found, or the batch is too large. Try fewer notes with one note per line.") {
                    reviewed = withContext(Dispatchers.Default) {
                        require(text.length <= 256 * 1024)
                        parseNoteImport(text).also { notes ->
                            require(notes.isNotEmpty() && noteImportPayload(notes).fitsTrustRequest())
                        }
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = text.isNotBlank() && !action.busy) { Text("Review notes") }
        } else {
            Text("${notes.size} notes to import", style = MaterialTheme.typography.titleMedium)
            Text("Imported notes are confirmed. Dates and source history stay in the export.")
            notes.take(20).forEach { Text("${memoryAreas[it.area]} · ${it.text}") }
            if (notes.size > 20) Text("Showing the first 20 notes.", style = MaterialTheme.typography.bodySmall)
            FilledTonalButton({ reviewed = null }, enabled = !action.busy) { Text("Edit source") }
            Button({
                action.perform("Couldn’t import notes. Check the connection or try a smaller batch.") {
                    imported(trust.importNotes(notes))
                    close()
                }
            }, Modifier.fillMaxWidth(), enabled = online && !action.busy) { Text("Import notes") }
        }
    }
}

internal suspend fun readTrustDocument(resolver: ContentResolver, uri: Uri, limit: Int): String =
    withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        (resolver.openInputStream(uri) ?: throw IOException()).buffered().use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count == -1) break
                require(output.size() + count <= limit)
                output.write(buffer, 0, count)
            }
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
                .removePrefix("\uFEFF")
        }
    }
