package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

/** Sheets opened from the navigation drawer. The chat list itself lives in the drawer. */
internal sealed interface ChatSheet {
    data object Search : ChatSheet
    /** Edit [bot]; an empty id creates a new bot. */
    data class Edit(val bot: Bot) : ChatSheet
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatPanel(
    sheet: ChatSheet, home: Home, repository: NodRepository, models: ModelsSnapshot?, close: () -> Unit,
) {
    var editing by remember(sheet) { mutableStateOf((sheet as? ChatSheet.Edit)?.bot) }
    var picking by remember { mutableStateOf(false) }
    var selected by remember(sheet) { mutableStateOf((sheet as? ChatSheet.Edit)?.bot?.model.selection()) }
    var confirm by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val bot = editing
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(sheet) {
        if (sheet is ChatSheet.Edit && models == null) repository.models?.load()
    }
    fun save(value: Bot, remove: Boolean = false) {
        saving = true
        error = null
        scope.launch {
            try {
                repository.saveBot(value, selected, remove)
                close()
            } catch (e: Exception) {
                ensureActive()
                // e.g. "Name: Required" when the server names the field.
                error = e.serverMessage() ?: when ((e as? HttpFailure)?.code) {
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
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = colors.surface,
    ) {
        when {
            sheet is ChatSheet.Search || bot == null -> SearchChat(home, repository) { id ->
                repository.jumpTo(id)
                close()
            }
            picking && models != null -> {
                TextButton({ picking = false }) { Text("Back to bot") }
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
                field("Name", bot.name, 24) { error = null; bot.copy(name = it) }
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
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (confirm) {
                    Text("Remove this bot and its schedules? Its workspace will be retired.")
                    Button({ save(bot, true) }, enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.error)) { Text("Remove bot") }
                } else {
                    // Tappable with a blank name so the reason is shown instead of a silently disabled button.
                    Button({
                        if (bot.name.isBlank()) error = "${fieldLabel("name")}: Enter a name for this bot." else save(bot)
                    }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        enabled = !saving) { Text(if (creating) "Create bot" else "Save changes") }
                    if (!creating) TextButton({ confirm = true }, enabled = !saving) { Text("Remove bot", color = colors.error) }
                }
                TextButton({ if (confirm) confirm = false else close() }, enabled = !saving) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun SearchChat(home: Home, repository: NodRepository, open: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<Message>()) }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        hits = emptyList()
        status = ""
        if (query.isBlank()) return@LaunchedEffect
        status = "Searching…"
        delay(350)
        try {
            hits = repository.search(query.trim(), home.botId)
            status = if (hits.isEmpty()) "No matching messages" else ""
        } catch (e: Exception) {
            ensureActive()
            status = e.explanation()
        }
    }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Search chat", style = MaterialTheme.typography.headlineLarge)
        OutlinedTextField(query, { if (it.length <= 200 && repository.safeInput(it)) query = it },
            Modifier.fillMaxWidth(), placeholder = { Text("Search ${home.bot?.name ?: "Nod"}") },
            shape = MaterialTheme.shapes.extraLarge, singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) })
        if (status.isNotBlank()) Text(status)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(hits, key = { it.id }) { message ->
                // Opens the chat at this message, loading the messages around it when it isn't on the phone yet.
                Surface(onClick = { open(message.id) }, enabled = home.online, shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(message.dateLabel().orEmpty(), style = MaterialTheme.typography.labelMedium)
                        Text(message.snippet?.ifBlank { message.text } ?: message.text)
                    }
                }
            }
        }
    }
}
