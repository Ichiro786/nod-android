package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments

private enum class SkillGroup(val title: String) { Learned("Learned"), Added("Added"), Archive("Let go") }

@Composable
internal fun SkillsScreen(trust: TrustRepository, padding: PaddingValues, online: Boolean) {
    val read = workRead(trust, online, keep = "memory") { trust.memory() }
    var group by rememberSaveable { mutableStateOf(SkillGroup.Learned) }
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var learned by remember { mutableStateOf<LearnedSkill?>(null) }
    var added by remember { mutableStateOf<AddedSkill?>(null) }
    var archived by remember { mutableStateOf<ArchivedSkill?>(null) }
    val updated: (MemoryView) -> Unit = { read.value = it }

    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TrustHeading("Skills") }
        item {
            Text("Skills guide how Nod does a task. Existing approval rules still apply.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { NodSegments(SkillGroup.entries.map { it.title }, group.ordinal) { group = SkillGroup.entries[it] } }
        item { TrustReadStatus(read, "Couldn’t load skills.") }
        read.value?.let { view ->
            item { TrustSearch(query, { query = it }, "Search skills") }
            item {
                WorkActions {
                    Button({ creating = true }, enabled = online) { Text("Write a skill") }
                    OutlinedButton({ importing = true }, enabled = online) { Text("Import skill") }
                }
            }
            when (group) {
                SkillGroup.Learned -> {
                    val rows = view.skills.filter { skillMatches(it.name, it.description, query) }
                    if (rows.isEmpty()) item { EmptyPanel(if (query.isBlank()) "No learned skills yet" else "No matching learned skills") }
                    itemsIndexed(rows, key = { _, item -> item.name }) { index, skill ->
                        TrustCard(skill.name.skillTitle(), if (skill.stale) "Needs review · ${skill.description}" else skill.description,
                            Icons.Default.Edit, "Edit skill", groupShape(index, rows.size)) { learned = skill }
                    }
                }
                SkillGroup.Added -> {
                    val rows = view.addedSkills.filter { skillMatches(it.name, it.description, query) }
                    if (rows.isEmpty()) item { EmptyPanel(if (query.isBlank()) "No added skills yet" else "No matching added skills") }
                    itemsIndexed(rows, key = { _, item -> item.name }) { index, skill ->
                        TrustCard(skill.name.skillTitle(), if (skill.inUse) skill.description else "Needs confirmation · ${skill.description}",
                            Icons.Default.Info, "Review skill", groupShape(index, rows.size)) { added = skill }
                    }
                }
                SkillGroup.Archive -> {
                    val rows = view.skillArchive.filter { skillMatches(it.name, it.description, query) }
                    if (rows.isEmpty()) item { EmptyPanel(if (query.isBlank()) "Nothing let go" else "No matching archived skills") }
                    itemsIndexed(rows, key = { _, item -> "${item.name}/${item.archived}" }) { index, skill ->
                        TrustCard(skill.name.skillTitle(), "Let go · ${local(skill.archived)}", Icons.Default.Info,
                            "Review archived skill", groupShape(index, rows.size)) { archived = skill }
                    }
                }
            }
            item { FilledTonalButton({ read.retry++ }, enabled = online) { Text("Refresh skills") } }
        }
    }
    if (creating) LearnedSkillSheet(trust, online, null, { creating = false }) {
        updated(it)
        group = SkillGroup.Learned
        query = ""
    }
    if (importing) SkillImportSheet(trust, online, { importing = false }) {
        updated(it)
        group = SkillGroup.Added
        query = ""
    }
    learned?.let { LearnedSkillSheet(trust, online, it, { learned = null }, updated) }
    added?.let { AddedSkillSheet(trust, online, it, { added = null }, updated) }
    archived?.let { ArchivedSkillSheet(trust, online, it, { archived = null }, updated) }
}

private fun String.skillTitle() = replace('-', ' ').replaceFirstChar { it.uppercase() }
private fun skillMatches(name: String, description: String, query: String) =
    name.skillTitle().contains(query.trim(), ignoreCase = true) || description.contains(query.trim(), ignoreCase = true)

@Composable
private fun LearnedSkillSheet(
    trust: TrustRepository, online: Boolean, skill: LearnedSkill?, close: () -> Unit, updated: (MemoryView) -> Unit,
) {
    val action = rememberWorkAction()
    var title by remember { mutableStateOf(skill?.name?.skillTitle().orEmpty()) }
    var description by remember { mutableStateOf(skill?.description.orEmpty()) }
    var body by remember { mutableStateOf(skill?.body.orEmpty()) }
    var historyOpen by remember { mutableStateOf(false) }
    var reviewed by remember { mutableStateOf<SkillVersion?>(null) }
    var forgetting by remember { mutableStateOf(false) }
    val enabled = online && !action.busy
    TrustSheet(if (skill == null) "Write a skill" else "Edit skill", action, close) {
        val version = reviewed
        when {
            skill != null && version != null -> {
                Text("Version ${version.version} · ${local(version.updated)}", style = MaterialTheme.typography.titleMedium)
                SkillContent(version.description, version.body)
                Button({
                    action.perform("Couldn’t restore this version.") {
                        updated(trust.restoreVersion(skill.name, version.version))
                        close()
                    }
                }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Restore this version") }
                FilledTonalButton({ reviewed = null }, enabled = !action.busy) { Text("Back to history") }
            }
            skill != null && historyOpen -> {
                val history = workRead(trust, skill.name) { trust.skillHistory(skill.name) }
                TrustReadStatus(history, "Couldn’t load skill history.")
                if (history.value?.history?.isEmpty() == true) Text("No older versions")
                history.value?.history?.forEach { entry ->
                    TrustCard("Version ${entry.version}", local(entry.updated), Icons.Default.Info,
                        "Review version") { reviewed = entry }
                }
                FilledTonalButton({ historyOpen = false }) { Text("Back to skill") }
            }
            else -> {
                if (skill == null) WorkField(title, { title = it }, "Title", !action.busy)
                else Text(title, style = MaterialTheme.typography.titleMedium)
                WorkField(description, { description = it }, "Description (up to 200 characters)", !action.busy)
                WorkField(body, { body = it }, "Instructions (up to 6,000 characters)", !action.busy, singleLine = false)
                val changed = skill == null || description.trim() != skill.description || body.trim() != skill.body
                Button({
                    action.perform("Couldn’t save the skill. Check the title, description and instructions.") {
                        updated(if (skill == null) trust.createSkill(title, description, body)
                            else trust.editSkill(skill.name, description, body))
                        close()
                    }
                }, Modifier.fillMaxWidth(), enabled = enabled && changed && title.isNotBlank() &&
                    description.trim().length in 1..200 && body.trim().length in 1..6000) { Text("Save skill") }
                if (skill != null) {
                    OutlinedButton({ historyOpen = true }, enabled = !action.busy) { Text("Version history") }
                    OutlinedButton({ forgetting = true }, enabled = enabled) { Text("Forget skill") }
                }
            }
        }
    }
    if (forgetting && skill != null) TrustConfirm("Forget this skill?", "Nod will remove the skill and its versions.",
        "Forget", { forgetting = false }) {
        forgetting = false
        action.perform("Couldn’t forget this skill.") { updated(trust.removeSkill(skill.name)); close() }
    }
}

@Composable
private fun ArchivedSkillSheet(
    trust: TrustRepository, online: Boolean, skill: ArchivedSkill, close: () -> Unit, updated: (MemoryView) -> Unit,
) {
    val action = rememberWorkAction()
    var forgetting by remember { mutableStateOf(false) }
    val change: (Boolean) -> Unit = { restore ->
        action.perform(if (restore) "Couldn’t restore this skill." else "Couldn’t forget this skill.") {
            updated(trust.archivedSkill(skill, restore))
            close()
        }
    }
    TrustSheet(skill.name.skillTitle(), action, close) {
        Text("Let go · ${local(skill.archived)}", style = MaterialTheme.typography.labelLarge)
        SkillContent(skill.description, skill.body)
        Button({ change(true) }, Modifier.fillMaxWidth(), enabled = online && !action.busy) { Text("Restore skill") }
        OutlinedButton({ forgetting = true }, enabled = online && !action.busy) { Text("Forget permanently") }
    }
    if (forgetting) TrustConfirm("Forget this skill?", "This permanently removes the archived skill.", "Forget",
        { forgetting = false }) { forgetting = false; change(false) }
}

@Composable
private fun AddedSkillSheet(
    trust: TrustRepository, online: Boolean, skill: AddedSkill, close: () -> Unit, updated: (MemoryView) -> Unit,
) {
    val action = rememberWorkAction()
    val source = remember(skill) { SkillSource("name", skill.name) }
    var upToDate by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<AddedSkillPreview?>(null) }
    var forgetting by remember { mutableStateOf(false) }
    val enabled = online && !action.busy
    TrustSheet(skill.name.skillTitle(), action, close) {
        val reviewed = preview
        if (reviewed != null) {
            SkillReview(reviewed)
            Button({
                action.perform("Couldn’t save the reviewed update.") {
                    updated(trust.addSkill(source, reviewed))
                    close()
                }
            }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Save reviewed update") }
            FilledTonalButton({ preview = null }, enabled = !action.busy) { Text("Back to skill") }
        } else {
            Text(if (skill.inUse) "In use" else "Needs confirmation", style = MaterialTheme.typography.labelLarge)
            Text(skill.source, style = MaterialTheme.typography.bodySmall)
            SkillContent(skill.description, skill.body)
            if (!skill.inUse) {
                Button({
                    action.perform("Couldn’t confirm this skill. Refresh skills and review the current version.") {
                        updated(trust.confirmSkill(skill)); close()
                    }
                }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Confirm these instructions") }
            }
            if (skill.source.startsWith("https:") || skill.source.startsWith("~/")) {
                OutlinedButton({
                    action.perform("Couldn’t check for an update.") {
                        upToDate = false
                        try {
                            preview = trust.preview(source)
                        } catch (_: SkillAlreadyCurrent) {
                            upToDate = true
                        }
                    }
                }, enabled = enabled) { Text("Check for update") }
                if (upToDate) Text("This skill is up to date.", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton({ forgetting = true }, enabled = enabled) { Text("Remove skill") }
        }
    }
    if (forgetting) TrustConfirm("Remove this skill?", "Nod will remove the imported skill.", "Remove",
        { forgetting = false }) {
        forgetting = false
        action.perform("Couldn’t remove this skill.") { updated(trust.removeAddedSkill(skill.name)); close() }
    }
}

@Composable
private fun SkillImportSheet(
    trust: TrustRepository, online: Boolean, close: () -> Unit, updated: (MemoryView) -> Unit,
) {
    val action = rememberWorkAction()
    var text by remember { mutableStateOf("") }
    var showLocal by remember { mutableStateOf(false) }
    var reviewed by remember { mutableStateOf<Pair<SkillSource, AddedSkillPreview>?>(null) }
    val resolver = LocalContext.current.contentResolver
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) action.perform("Couldn’t read this file. Choose a UTF-8 SKILL.md under 100 KB.") {
            text = readTrustDocument(resolver, uri, SkillImportLimit)
        }
    }
    fun preview(source: SkillSource) {
        action.perform("Nod couldn’t preview this skill. Check the SKILL.md format or refresh the source.") {
            reviewed = source to trust.preview(source)
        }
    }
    TrustSheet("Import skill", action, close) {
        val review = reviewed
        when {
            review != null -> {
                val (source, skill) = review
                SkillReview(skill)
                Button({
                    action.perform("Couldn’t add the reviewed skill. Review the source again if it changed.") {
                        updated(trust.addSkill(source, skill))
                        close()
                    }
                }, Modifier.fillMaxWidth(), enabled = online && !action.busy) {
                    Text(if (skill.replaces == null) "Add reviewed skill" else "Replace with reviewed skill")
                }
                FilledTonalButton({ reviewed = null }, enabled = !action.busy) { Text("Back to source") }
            }
            showLocal -> {
                val local = workRead(trust, online) { trust.localSkills() }
                TrustReadStatus(local, "Couldn’t find server skill files.")
                local.value?.let { files ->
                    if (files.isEmpty()) Text("No skill files found on the Nod server.")
                    files.forEach { item ->
                        Text(item.name?.skillTitle() ?: item.path, style = MaterialTheme.typography.titleMedium)
                        Text(item.problem ?: if (item.added) "Already added" else item.path,
                            style = MaterialTheme.typography.bodySmall)
                        if (!item.added && item.problem == null) OutlinedButton({
                            preview(SkillSource("path", item.path))
                        }, enabled = online && !action.busy) { Text("Review this skill") }
                    }
                }
                FilledTonalButton({ showLocal = false }, enabled = !action.busy) { Text("Back to import") }
            }
            else -> {
                Text("Paste a SKILL.md or choose a file. Nod shows the instructions it will keep before you add them.")
                OutlinedButton({ file.launch(arrayOf("text/*", "application/octet-stream")) }, enabled = !action.busy) {
                    Text("Choose file")
                }
                WorkField(text, { text = it }, "SKILL.md", !action.busy, singleLine = false)
                Button({ preview(SkillSource("text", text)) }, Modifier.fillMaxWidth(),
                    enabled = online && !action.busy && text.isNotBlank() && text.length <= SkillImportLimit) {
                    Text("Preview skill")
                }
                if (text.length > SkillImportLimit) Text("Use $SkillImportLimit characters or fewer.")
                FilledTonalButton({ showLocal = true }, enabled = online && !action.busy) { Text("Browse server skill files") }
            }
        }
    }
}

@Composable
private fun SkillContent(description: String, body: String) {
    Text(description, style = MaterialTheme.typography.titleMedium)
    Panel { SelectionContainer { Text(body) } }
}

@Composable
private fun SkillReview(preview: AddedSkillPreview) {
    Text(preview.name.skillTitle(), style = MaterialTheme.typography.headlineSmall)
    Text(preview.source, style = MaterialTheme.typography.bodySmall)
    SkillContent(preview.description, preview.body)
    preview.replaces?.let { old ->
        Text("Current version", style = MaterialTheme.typography.titleMedium)
        Text(old.source, style = MaterialTheme.typography.bodySmall)
        SkillContent(old.description, old.body)
    }
    preview.notes.forEach { Text(it) }
    preview.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
    if (preview.leftOut.isNotEmpty()) {
        Text("Left out", style = MaterialTheme.typography.titleMedium)
        preview.leftOut.forEach { Text(it) }
    }
}
