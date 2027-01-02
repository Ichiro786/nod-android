package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatPanel(
    action: String, home: Home, repository: NodRepository, models: ModelsSnapshot?, searchTerm: String, close: () -> Unit,
) {
    var editing by remember { mutableStateOf<Bot?>(null) }
    var picking by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<ModelSelection?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val bot = editing
    val colors = MaterialTheme.colorScheme
    fun edit(value: Bot?) {
        editing = value
        confirm = false
        error = null
        selected = value?.model.selection()
        if (value != null && models == null) repository.models?.load()
    }
    fun save(value: Bot, remove: Boolean = false) {
        saving = true
        error = null
        scope.launch {
            try {
                repository.saveBot(value, selected, remove)
                edit(null)
            } catch (e: Exception) {
                ensureActive()
                error = when ((e as? HttpFailure)?.code) {
                    409 -> "Check the bot name and make sure a model is connected."
                    400 -> "Check the name, instructions and model."
                    else -> e.explanation()
                }
            } finally {
                saving = false
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = io.github.ichiro786.nodandroid.ui.theme.NodSheetShape,
        containerColor = colors.surface,
    ) {
        when {
            action == "Search chat" -> SearchChat(home, repository, searchTerm, close)
            bot == null -> LazyColumn(
                Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item { Text("Chats", style = MaterialTheme.typography.headlineLarge) }
                itemsIndexed(listOf(Bot(name = "Nod", job = "Main chat")) + home.bots, key = { _, bot -> bot.id }) { index, entry ->
                    val id = entry.id.takeIf { it.isNotEmpty() }
                    val active = home.botId == id
                    Surface(
                        onClick = { repository.selectChat(id); close() },
                        color = if (active) colors.secondaryContainer else colors.surfaceContainer,
                        shape = groupShape(index, home.bots.size + 1),
                    ) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            io.github.ichiro786.nodandroid.ui.components.BotAvatar(id, entry.name.take(1), 40.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                                val summary = when (entry.status) {
                                    "needs_you" -> "Needs your nod"
                                    "working" -> "Working"
                                    else -> entry.job
                                }
                                if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (active) Icon(Icons.Default.Check, "Selected")
                            if (id != null) IconButton({ edit(entry) }, enabled = home.online) {
                                Icon(Icons.Default.Edit, "Edit ${entry.name}")
                            }
                        }
                    }
                }
                item {
                    Button({ edit(Bot()) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = home.online) {
                        Icon(Icons.Default.Add, null)
                        Text("New bot")
                    }
                }
            }
            picking && models != null -> {
                FilledTonalButton({ picking = false }) { Text("Back to bot") }
                ModelPicker(models, ModelTarget.Chat, Modifier.weight(1f), null, true,
                    { selected = it; picking = false }, {}, selected)
            }
            else -> Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val creating = bot.id.isEmpty()
                Text(if (creating) "New bot" else "Edit bot", style = MaterialTheme.typography.headlineLarge)
                @Composable fun field(label: String, value: String, max: Int, update: (String) -> Bot) {
                    OutlinedTextField(value, {
                        if (it.length <= max && repository.safeInput(it)) editing = update(it)
                    }, Modifier.fillMaxWidth(), enabled = !saving, singleLine = max < 100,
                        shape = MaterialTheme.shapes.medium, label = { Text(label) })
                }
                field("Name", bot.name, 24) { bot.copy(name = it) }
                if (creating) {
                    Text("After creating your bot, use Edit to set its job and instructions.")
                } else {
                    field("Job", bot.job, 80) { bot.copy(job = it) }
                    field("Instructions", bot.instructions, 2000) { bot.copy(instructions = it) }
                }
                FilledTonalButton({
                    if (models == null) repository.models?.load() else picking = true
                }, enabled = !saving) {
                    Text(if (models == null) "Load models" else models.describe(selected) ?: "Use Nod’s model")
                }
                error?.let { Text(it, color = colors.error) }
                if (saving) WorkLoading()
                if (confirm) {
                    Text("Remove this bot and its schedules? Its workspace will be retired.")
                    Button({ save(bot, true) }, enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.error)) { Text("Remove bot") }
                } else {
                    Button({ save(bot) }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        enabled = !saving && bot.name.isNotBlank()) { Text(if (creating) "Create bot" else "Save changes") }
                    if (!creating) OutlinedButton({ confirm = true }, enabled = !saving) { Text("Remove bot", color = colors.error) }
                }
                FilledTonalButton({ if (confirm) confirm = false else edit(null) }, enabled = !saving) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun SearchChat(home: Home, repository: NodRepository, searchTerm: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(searchTerm) }
    val term = query.trim()
    val chat = Triple(home.botId, home.thread, home.cleared)
    var attempt by remember(chat, term) { mutableIntStateOf(0) }
    var limit by remember(chat, term) { mutableIntStateOf(SearchPageSize) }
    var remote by remember(chat, term, home.online, attempt) { mutableStateOf<List<Message>?>(null) }
    var failure by remember(chat, term, home.online, attempt) { mutableStateOf<String?>(null) }
    var jumpError by remember(chat, term, home.online, attempt) { mutableStateOf(false) }
    LaunchedEffect(chat, term, home.online, attempt) {
        if (term.isEmpty() || !home.online) return@LaunchedEffect
        delay(350)
        try {
            val result = repository.search(term, home.botId)
            ensureActive()
            remote = result
        } catch (e: Exception) {
            ensureActive()
            failure = e.explanation()
        }
    }
    val hits = remember(chat, term, remote, home.messages, home.hidden, home.verification) {
        home.searchMatches(term, remote.orEmpty())
    }
    val status = when {
        term.isEmpty() -> ""
        !home.online -> "Offline. Searching only messages on this phone."
        failure != null -> "Host search failed: $failure Showing only messages on this phone."
        remote == null -> "Searching host…"
        else -> "Host results and loaded messages"
    }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Search chat", style = MaterialTheme.typography.headlineLarge)
        OutlinedTextField(query, { if (it.length <= 200 && repository.safeInput(it)) query = it },
            Modifier.fillMaxWidth(), placeholder = { Text("Search ${home.bot?.name ?: "Nod"}") },
            shape = MaterialTheme.shapes.extraLarge, singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) })
        if (status.isNotBlank()) Text(status)
        if (term.isNotEmpty() && (!home.online || failure != null)) {
            TextButton({ if (home.online) attempt++ else repository.retry() }) {
                Text(if (home.online) "Retry search" else "Reconnect and retry")
            }
        }
        if (jumpError) Text("Message unavailable", color = MaterialTheme.colorScheme.error)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (term.isNotEmpty() && hits.isEmpty() && (!home.online || failure != null || remote != null)) {
                item { Text(if (remote == null) "No matches on this phone" else "No matching messages found") }
            }
            items(hits.take(limit), key = { it.id }) { message ->
                Surface(onClick = {
                    jumpError = false
                    scope.launch {
                        try { repository.jumpTo(message.id); close() }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { jumpError = true }
                    }
                }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(message.dateLabel().orEmpty(), style = MaterialTheme.typography.labelMedium)
                        Text(message.searchPreview)
                    }
                }
            }
            if (hits.size > limit) item {
                TextButton({ limit += SearchPageSize }) { Text("Show more matches") }
            } else if (term.isNotEmpty() && home.online && home.earlier) item {
                TextButton(repository::history, enabled = !home.paging) {
                    Text(if (home.paging) "Loading older messages…" else "Search older messages")
                }
            }
        }
    }
}
