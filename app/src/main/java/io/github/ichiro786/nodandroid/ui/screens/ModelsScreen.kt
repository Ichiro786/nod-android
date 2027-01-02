@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.SettingsHeader
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.JsonObject
import java.text.NumberFormat
import java.util.Locale

private sealed interface ModelPage {
    data object Overview : ModelPage
    data object Catalog : ModelPage
    data class Connect(val provider: ModelProvider) : ModelPage
    data class Manage(val id: String) : ModelPage
    data class Pick(val target: ModelTarget) : ModelPage
}

internal sealed interface ModelTarget {
    data object Chat : ModelTarget
    data object Schedule : ModelTarget
    data class Backup(val index: Int) : ModelTarget
}

@Composable
internal fun ModelsScreen(
    repository: ModelsRepository,
    state: ModelsState,
    onboarding: Boolean,
    onExit: () -> Unit,
    onFinish: () -> Unit = onExit,
    health: ModelHealth = ModelHealth(),
    limits: WorkRepository? = null,
) {
    var page by remember { mutableStateOf<ModelPage>(ModelPage.Overview) }
    var parents by remember { mutableStateOf(emptyList<ModelPage>()) }
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalActivity.current?.window
    val haze = rememberHazeState()
    val snapshot = state.snapshot
    val signIn = state.signIn
    val enabled = !state.busy

    fun navigate(next: ModelPage) {
        repository.clearError()
        parents = parents + page
        page = next
    }
    fun popPage() {
        page = parents.lastOrNull() ?: ModelPage.Overview
        parents = parents.dropLast(1)
    }
    fun overview() {
        page = ModelPage.Overview
        parents = emptyList()
    }
    fun back() {
        if (!enabled && state.setup != ModelSetup.Checking) return
        when {
            signIn != null -> onExit()
            page == ModelPage.Overview -> onExit()
            else -> {
                repository.clearError()
                popPage()
            }
        }
    }

    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val wasSecure = (window?.attributes?.flags ?: 0) and flag != 0
        window?.addFlags(flag)
        onDispose { if (!wasSecure) window?.clearFlags(flag) }
    }

    LaunchedEffect(repository, onboarding) {
        if (!onboarding) repository.load()
    }
    LaunchedEffect(signIn, lifecycle) {
        if (signIn != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                repository.pollSignIn(signIn)
                delay(2000)
            }
        }
    }
    BackHandler { back() }

    val title = when {
        onboarding -> "Step 2 of 2"
        signIn != null -> "Sign in"
        page is ModelPage.Catalog -> "Providers"
        page is ModelPage.Connect -> "Connect a provider"
        page is ModelPage.Manage -> "Connection"
        page is ModelPage.Pick -> "Choose a model"
        else -> "Models"
    }

    val source = if (Build.VERSION.SDK_INT >= 31) Modifier.hazeSource(haze) else Modifier
    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Box {
            Box(Modifier.fillMaxSize().then(source), contentAlignment = Alignment.TopCenter,
            ) {
                val body = Modifier.widthIn(max = 608.dp).fillMaxSize()
                val bars = WindowInsets.safeDrawing.asPaddingValues()
                val direction = LocalLayoutDirection.current
                val pad = PaddingValues(
                    start = bars.calculateStartPadding(direction) + 16.dp, end = bars.calculateEndPadding(direction) + 16.dp,
                    top = bars.calculateTopPadding() + if (onboarding) 88.dp else 80.dp, bottom = bars.calculateBottomPadding() + 24.dp,
                )
                val current = page
                when {
                    signIn != null -> ModelScroll(body, pad) {
                        SignInForm(signIn, state, repository) { openModelLink(context, it) }
                    }
                    current is ModelPage.Catalog -> ProviderCatalog(snapshot, body, pad) {
                        navigate(ModelPage.Connect(it))
                    }
                    current is ModelPage.Pick && snapshot != null -> ModelPicker(
                        snapshot, current.target, body, state.error, enabled,
                        onSelect = { choice ->
                            when (val target = current.target) {
                                ModelTarget.Chat -> repository.select(choice, ::popPage)
                                ModelTarget.Schedule -> repository.scheduleRoute(choice.payload(), ::popPage)
                                is ModelTarget.Backup -> repository.backup(target.index, choice, ::popPage)
                            }
                        },
                        onDefault = { useLight ->
                            when (val target = current.target) {
                                ModelTarget.Schedule -> repository.scheduleRoute(
                                    if (useLight) JsonPrimitive("light") else JsonNull, ::popPage,
                                )
                                is ModelTarget.Backup -> repository.backup(target.index, null, ::popPage)
                                ModelTarget.Chat -> Unit
                            }
                        },
                        padding = pad, health = health,
                    )
                    else -> key(current) {
                        ModelScroll(body, pad, if (onboarding && current == ModelPage.Overview) snapshot?.selection else null) {
                            when (current) {
                                ModelPage.Overview -> if (onboarding) {
                                    ModelOnboarding(
                                        state, repository, { openModelLink(context, it) },
                                        openCatalog = { navigate(ModelPage.Catalog) },
                                        chooseModel = { navigate(ModelPage.Pick(ModelTarget.Chat)) },
                                        onExit = onExit, onFinish = onFinish, limits = limits,
                                    )
                                } else {
                                    ModelOverview(
                                        state, repository, openCatalog = { navigate(ModelPage.Catalog) },
                                        manage = { navigate(ModelPage.Manage(it.id)) },
                                        pick = { navigate(ModelPage.Pick(it)) }, health = health,
                                    )
                                }
                                is ModelPage.Connect -> {
                                    val provider = current.provider
                                    ModelHeading(provider.name, large = true)
                                    if (provider.id == "anthropic") ModelHint(
                                        "Claude plan sign-in requires Claude Code on the computer. You can connect an Anthropic API key here."
                                    )
                                    if (provider.id == "openai" || provider.id == "openrouter") {
                                        val name = if (provider.id == "openai") "ChatGPT" else "OpenRouter"
                                        ModelRow("Sign in with $name", if (provider.id == "openai")
                                            "Use your ChatGPT plan" else "Connect your OpenRouter account",
                                            Icons.Default.Lock, enabled) {
                                            repository.beginSignIn(provider.id) {
                                                openModelLink(context, it).also { opened -> if (opened) overview() }
                                            }
                                        }
                                    }
                                    ModelCard(highlight = true) {
                                        ModelHeading(if (provider.endpoint) "Connect to a server" else "Use an API key")
                                        ModelForm(provider, repository, state, { openModelLink(context, it) }, ::overview)
                                        state.error?.let { ModelError(it) }
                                    }
                                }
                                is ModelPage.Manage -> {
                                    val connection = snapshot?.connections?.firstOrNull { it.id == current.id }
                                    if (connection == null) ModelHint("This connection is no longer available.")
                                    else ConnectionDetails(connection, state, repository, health, ::popPage) { openModelLink(context, it) }
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            }
            SettingsHeader(
                haze, onBack = ::back, title = title, step = if (onboarding) 2 else null,
                backEnabled = enabled || state.setup == ModelSetup.Checking,
                backLabel = if (onboarding && signIn == null && page == ModelPage.Overview) "Skip model setup" else "Back",
            )
        }
    }
}

@Composable
private fun ModelScroll(
    modifier: Modifier,
    padding: PaddingValues,
    selectedModel: ModelSelection? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(selectedModel) { if (selectedModel != null) scroll.scrollTo(0) }
    Column(
        modifier.verticalScroll(scroll).padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun ModelOverview(
    state: ModelsState,
    repository: ModelsRepository,
    openCatalog: () -> Unit,
    manage: (ModelConnection) -> Unit,
    pick: (ModelTarget) -> Unit,
    health: ModelHealth,
) {
    val snapshot = state.snapshot
    val enabled = !state.busy
    ModelHeading("Your models", large = true)
    state.error?.let { ModelError(it) }
    if (snapshot == null) {
        if (state.busy) ModelHint("Loading models…")
        else OutlinedButton(repository::load) { Text("Retry loading models") }
        return
    }

    ModelCard(highlight = true) {
        ModelHeading("Chat model")
        Text(snapshot.describe(snapshot.selection) ?: "Choose a model for Chat", style = MaterialTheme.typography.bodyLarge)
        snapshot.connections.find { it.id == snapshot.selection?.connectionId }?.let { health.of(it, snapshot.selection!!.modelId) }
            ?.let { HealthLine(it) }
        if (snapshot.selectionChecking) ModelHint("Nod is checking model access.")
        if (snapshot.selectionIssue) ModelHint("Nod found an issue with the selected model. Check its provider or choose another.")
        if (snapshot.connections.any { it.pickable(false).isNotEmpty() }) {
            ModelPrimary("Choose chat model", enabled) { pick(ModelTarget.Chat) }
        }
    }
    ModelHeading("Connections")
    if (snapshot.connections.isEmpty()) EmptyPanel("No model connected", "Add a provider to get started.")
    snapshot.connections.forEach { connection ->
        val record = health.of(connection)
        ModelRow(connection.name, listOfNotNull(connection.detail, record?.summary()).joinToString("\n"), Icons.Default.Lock, enabled,
            connected = connection.status == "connected" && record?.failing() != true, provider = connection.provider) { manage(connection) }
    }
    ModelRow("Add a provider", "Search the provider catalog", Icons.Default.Add, enabled, onClick = openCatalog)

    ModelHeading("Routing")
    ModelRow(
        "Schedules and preparation", when (snapshot.scheduleRoute) {
            JsonPrimitive("light") -> "Light model · ${snapshot.describe(snapshot.light) ?: "follows chat if unavailable"}"
            else -> snapshot.describe(snapshot.scheduledSelection) ?: "Same as chat"
        }, NodIcons.Clock, enabled,
    ) { pick(ModelTarget.Schedule) }

    ModelHeading("Backups")
    snapshot.backups.forEachIndexed { index, backup ->
        ModelRow("Backup ${index + 1}", snapshot.describe(backup).orEmpty(), NodIcons.Spark, enabled,
            provider = snapshot.connections.find { it.id == backup.connectionId }?.provider) {
            pick(ModelTarget.Backup(index))
        }
    }
    if (snapshot.backups.size < 3 && snapshot.connections.any { it.pickable(true).isNotEmpty() }) {
        ModelRow("Add a backup model", "Nod tries backups in order", Icons.Default.Add, enabled) {
            pick(ModelTarget.Backup(snapshot.backups.size))
        }
    }
    OutlinedButton(repository::load, Modifier.fillMaxWidth(), enabled = enabled) { Text("Refresh settings") }
}

@Composable
private fun ConnectionDetails(
    connection: ModelConnection,
    state: ModelsState,
    repository: ModelsRepository,
    health: ModelHealth,
    onRemoved: () -> Unit,
    openLink: (String) -> Boolean,
) {
    var confirm by remember { mutableStateOf(false) }
    ModelHeading(connection.name, large = true)
    ModelCard {
        Text(connection.detail, style = MaterialTheme.typography.titleMedium)
        ModelHint("${connection.models.size} models available on this connection.")
        val known = connection.models.mapNotNull { model -> health.of(connection, model.id)?.let { model to it } }
        if (known.isEmpty()) ModelHint("Not used in a chat on this phone yet, so there is no health to show.")
        known.forEach { (model, record) ->
            Text(model.name, style = MaterialTheme.typography.labelLarge)
            HealthLine(record)
        }
        if (connection.managed) {
            ModelHint("Manage this connection in your Nod server settings.")
        } else if (connection.status == "reconnect") {
            when {
                connection.provider == "openai" && connection.method == "subscription" ||
                    connection.provider == "openrouter" && connection.method == "oauth" ->
                    ModelPrimary("Reconnect account", !state.busy) {
                        repository.beginSignIn(connection.provider, connection, openLink)
                    }
                connection.provider == "anthropic" && connection.method == "subscription" ->
                    ModelHint("Reconnect the Claude plan in the Nod desktop app.")
                else -> ModelHint("Add a new connection with a valid key or address, then remove this connection if it is no longer needed.")
            }
        } else {
            ModelPrimary(if (state.busy) "Updating…" else "Reload models", !state.busy) {
                repository.refresh(connection)
            }
        }
    }
    state.error?.let { ModelError(it) }
    if (connection.provider == "compatible" && connection.status == "connected" && connection.models.isNotEmpty()) {
        var id by remember(connection.id) { mutableStateOf(connection.models.first().id) }
        val model = connection.models.firstOrNull { it.id == id } ?: connection.models.first()
        var values by remember(model) { mutableStateOf(rateFields.map { key ->
            ((model.pricing as? JsonObject)?.get(key) as? JsonPrimitive)?.doubleOrNull?.toString() ?: "0"
        }) }
        ModelCard {
            ModelHeading("Pricing in USD per million tokens")
            ModelMenu("Model", model.id, connection.models.map { ModelNamedItem(it.id, it.name) }, !state.busy) { id = it }
            listOf("Input", "Output", "Cache read", "Cache write").forEachIndexed { index, label ->
                ModelInput(label, values[index], !state.busy, keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal) { text ->
                    values = values.toMutableList().apply { set(index, text) }
                }
            }
            val rates = modelRates(values)
            ModelPrimary("Save rates", !state.busy && rates != null) {
                rates?.let { repository.price(connection, model, it) }
            }
            TextButton({ repository.price(connection, model, JsonPrimitive("free")) }, enabled = !state.busy) { Text("Free or included") }
            TextButton({ repository.price(connection, model, JsonNull) }, enabled = !state.busy) { Text("Clear custom pricing") }
        }
    }
    if (!connection.managed) {
        FilledTonalButton(onClick = { confirm = true }, enabled = !state.busy) {
            Text("Remove connection", color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Remove ${connection.name}?") },
        text = { Text("Nod will clear any chat, schedule or backup model that uses this connection.") },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        confirmButton = { TextButton({
            confirm = false
            repository.remove(connection, onRemoved)
        }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep connection") } },
    )
}

@Composable
private fun ProviderCatalog(
    snapshot: ModelsSnapshot?,
    modifier: Modifier,
    padding: PaddingValues,
    onPick: (ModelProvider) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var connectedOnly by remember { mutableStateOf(false) }
    val providers = modelProviders.filter { provider ->
        provider.matches(query) && (!connectedOnly || snapshot?.connections?.any { it.provider == provider.id } == true)
    }
    val featured = providers.filter { it.featured && query.isBlank() && !connectedOnly }
    LazyColumn(
        modifier, contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { ModelHeading("Connect a provider", large = true) }
        item { ModelSearch(query, "Search ${modelProviders.size} providers") { query = it } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderChip("All providers", !connectedOnly) { connectedOnly = false }
                ProviderChip("Connections", connectedOnly) { connectedOnly = true }
            }
        }
        if (featured.isNotEmpty()) {
            item { ModelHeading("Featured") }
            items(featured, key = { "featured-${it.id}" }) { provider ->
                ProviderRow(provider, snapshot) { onPick(provider) }
            }
            item { ModelHeading("More providers") }
        }
        items((providers - featured.toSet()).sortedBy { it.name }, key = { it.id }) { provider ->
            ProviderRow(provider, snapshot) { onPick(provider) }
        }
        if (providers.isEmpty()) item {
            ModelHint(if (query.isBlank()) "No providers connected yet." else "No providers match your search.")
        }
    }
}

@Composable
private fun ProviderRow(provider: ModelProvider, snapshot: ModelsSnapshot?, onPick: () -> Unit) {
    val connections = snapshot?.connections.orEmpty().filter { it.provider == provider.id }
    val connected = connections.count { it.status == "connected" }
    val detail = when {
        connected > 0 -> "$connected connected"
        connections.isNotEmpty() -> "Connection needs attention"
        provider.endpoint -> "Server address"
        provider.id in listOf("openai", "openrouter") -> "Sign-in or API key"
        else -> "API key"
    }
    ModelRow(provider.name, detail, Icons.Default.Lock, connected = connected > 0, provider = provider.id, onClick = onPick)
}

@Composable
private fun SignInForm(
    attempt: ModelSignIn,
    state: ModelsState,
    repository: ModelsRepository,
    openLink: (String) -> Boolean,
) {
    val code = remember(attempt) { TextFieldState() }
    var launchError by remember(attempt) { mutableStateOf(false) }
    val enabled = !state.busy
    val isChatGpt = attempt.provider == "openai"
    ModelHeading(if (isChatGpt) "Sign in with ChatGPT" else "Sign in with OpenRouter", large = true)
    ModelCard(highlight = true) {
        ModelHint(if (isChatGpt) {
            "Sign in with your ChatGPT plan in the browser. When the final page can’t open, copy its full address and paste it below."
        } else {
            "Sign in with OpenRouter in the browser and return here. If Nod doesn’t detect the connection, paste the full callback address."
        })
        OutlinedButton(onClick = { launchError = !openLink(attempt.url) }, enabled = enabled) {
            Text("Open sign-in page")
        }
        if (launchError) ModelError("Couldn’t open a browser.")
        OutlinedSecureTextField(
            state = code,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text("Callback address") },
            textObfuscationMode = TextObfuscationMode.Hidden,
            shape = RoundedCornerShape(12.dp),
            colors = modelFieldColors(),
            textStyle = NodMono,
        )
        ModelPrimary(if (state.busy) "Working…" else "Complete sign-in", enabled && code.text.isNotBlank()) {
            val callback = code.text.toString()
            code.edit { delete(0, length) }
            repository.completeSignIn(callback)
        }
        state.error?.let { ModelError(it) }
    }
    ModelHint("Go back to resume later in Models. Cancel ends this sign-in on your server.")
    FilledTonalButton(repository::cancelSignIn, enabled = enabled) { Text("Cancel sign-in") }
}

@Composable
private fun ModelOnboarding(
    state: ModelsState,
    repository: ModelsRepository,
    openLink: (String) -> Boolean,
    openCatalog: () -> Unit,
    chooseModel: () -> Unit,
    onExit: () -> Unit,
    onFinish: () -> Unit = onExit,
    limits: WorkRepository? = null,
) {
    var mode by remember { mutableStateOf("key") }
    var provider by remember { mutableStateOf(modelProviders.first()) }
    var endpoint by remember { mutableStateOf(modelProviders.first { it.id == "compatible" }) }
    val enabled = !state.busy
    val snapshot = state.snapshot
    val configured = snapshot != null && snapshot.chatConfigured && !snapshot.selectionIssue
    ModelHeading("Bring your own model", large = true)
    if (state.setup == ModelSetup.Checking) {
        if (state.busy) ModelHint("Checking whether your Nod server already has a model.")
        state.error?.let {
            ModelError(it)
            OutlinedButton(repository::load) { Text("Retry") }
        }
    } else {
        if (!configured && snapshot?.connections.orEmpty().any { it.pickable(false).isNotEmpty() }) {
            ModelRow("Choose your chat model", "Use a model from a connected provider", Icons.Default.Check, enabled, onClick = chooseModel)
        }
        if (snapshot != null && (snapshot.selectionChecking || snapshot.selectionIssue)) {
            ModelHint(if (snapshot.selectionChecking) "Nod is checking model access." else
                "Nod found an issue with the selected model. Check access or choose another.")
            OutlinedButton(repository::load, enabled = enabled) { Text("Refresh model status") }
        }
        if (configured) {
            ModelRow("Chat model selected", snapshot?.let { it.describe(it.selection) }.orEmpty(), Icons.Default.Check, enabled, true, onClick = chooseModel)
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SetupOption("Sign in with ChatGPT", "Uses your plan. Usage shows plan limits, not task costs.", "chatgpt", mode, enabled, {
                repository.clearError()
                mode = it
            }) {
                ModelPrimary("Sign in with ChatGPT", enabled) { repository.beginSignIn("openai", onOpen = openLink) }
                state.error?.let { ModelError(it) }
            }
            SetupOption("Use an API key", "Pay per task. Every task gets a receipt.", "key", mode, enabled, {
                repository.clearError()
                mode = it
            }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    modelProviders.take(4).forEach { choice ->
                        ProviderChip(if (choice.id == "google") "Google" else choice.name, choice == provider, enabled) {
                            repository.clearError()
                            provider = choice
                        }
                    }
                }
                key(provider) {
                    ModelForm(provider, repository, state, openLink, onSaved = {})
                }
                if (provider.id == "openrouter") {
                    OutlinedButton({ repository.beginSignIn("openrouter", onOpen = openLink) }, enabled = enabled) {
                        Text("Sign in with OpenRouter")
                    }
                }
                state.error?.let { ModelError(it) }
                FilledTonalButton(openCatalog, enabled = enabled) { Text("Browse all providers") }
            }
            SetupOption("Run a local model", "Ollama or LM Studio on your computer. Free, slower.", "local", mode, enabled, {
                repository.clearError()
                mode = it
            }) {
                ModelMenu("Endpoint type", endpoint.id, modelProviders.filter { it.endpoint }
                    .map { ModelNamedItem(it.id, it.name) }, enabled) { id ->
                    repository.clearError()
                    endpoint = modelProviders.single { it.id == id }
                }
                key(endpoint) {
                    ModelForm(endpoint, repository, state, openLink, onSaved = {})
                }
                state.error?.let { ModelError(it) }
            }
        }
    }
    if (state.setup != ModelSetup.Checking) limits?.let { SetupLimit(it) }
    if (configured) ModelPrimary("Finish setup", enabled, onFinish)
    if (!configured) {
        ModelHint("You can finish setup in Settings. Nod needs a chat model before it can reply.")
        FilledTonalButton(onExit, Modifier.fillMaxWidth(), enabled = enabled || state.setup == ModelSetup.Checking) {
            Text("Set up later")
        }
    }
}

@Composable
private fun SetupOption(
    title: String,
    detail: String,
    id: String,
    selected: String,
    enabled: Boolean,
    onSelected: (String) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val active = id == selected
    val colors = MaterialTheme.colorScheme
    ModelCard(highlight = active) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .selectable(active, enabled = enabled, role = Role.RadioButton) { onSelected(id) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).background(colors.surfaceContainerLowest, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(when (id) { "local" -> NodIcons.Computer; "key" -> NodIcons.Key; else -> Icons.Default.Person }, null, tint = colors.primary) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                ModelHint(detail)
            }
            RadioButton(selected = active, onClick = null, enabled = enabled)
        }
        if (active) content()
    }
}

@Composable
private fun ProviderChip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected, onClick, { Text(label) }, enabled = enabled,
        shape = if (selected) RoundedCornerShape(24.dp) else RoundedCornerShape(8.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerLowest,
            selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary,
        ),
    )
}

@Composable
internal fun ModelPicker(
    snapshot: ModelsSnapshot,
    target: ModelTarget,
    modifier: Modifier,
    error: String?,
    enabled: Boolean,
    onSelect: (ModelSelection) -> Unit,
    onDefault: (Boolean) -> Unit,
    botChoice: ModelSelection? = null,
    taskPicker: Boolean = false,
    padding: PaddingValues = PaddingValues(bottom = 24.dp),
    health: ModelHealth = ModelHealth(),
    suggested: ModelSelection? = null,
    heading: Boolean = true,
) {
    var query by remember { mutableStateOf("") }
    val saved = when (target) {
        ModelTarget.Chat -> if (taskPicker) botChoice else botChoice ?: snapshot.selection
        ModelTarget.Schedule -> snapshot.scheduledSelection
        is ModelTarget.Backup -> snapshot.backups.getOrNull(target.index)
    }
    val title = when (target) {
        ModelTarget.Chat -> if (taskPicker) "Connected models" else "Chat model"
        ModelTarget.Schedule -> "Schedules and preparation"
        is ModelTarget.Backup -> "Backup model ${target.index + 1}"
    }
    var selected by remember { mutableStateOf(suggested ?: saved) }
    val prefs = LocalContext.current.getSharedPreferences("model_favourites", android.content.Context.MODE_PRIVATE)
    var favourites by remember { mutableStateOf(prefs.getStringSet("ids", emptySet()).orEmpty().toSet()) }
    val rows = snapshot.connections.mapNotNull { connection ->
        val choices = connection.pickable(taskPicker || target != ModelTarget.Chat).filter { model ->
            (target !is ModelTarget.Backup || snapshot.backups.withIndex().none { (index, other) ->
                index != target.index && other.connectionId == connection.id && other.modelId == model.id
            }) && (model.name.contains(query.trim(), true) || model.id.contains(query.trim(), true) ||
                connection.name.contains(query.trim(), true) || connection.label.contains(query.trim(), true))
        }
        if (choices.isEmpty()) null else connection to choices.sortedByDescending { "${connection.id}/${it.id}" in favourites }
    }
    LazyColumn(
        modifier, contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (heading) item { ModelHeading(title, large = true) }
        if (error != null) item { ModelError(error) }
        if (target == ModelTarget.Schedule) {
            item {
                ModelRow("Same as chat", snapshot.describe(snapshot.selection).orEmpty(),
                    NodIcons.Spark, enabled, current = snapshot.scheduleRoute in listOf(null, JsonNull)) {
                    onDefault(false)
                }
            }
            if (snapshot.light != null) item {
                ModelRow("Use the light model", snapshot.describe(snapshot.light).orEmpty(),
                    NodIcons.Spark, enabled, current = snapshot.scheduleRoute == JsonPrimitive("light")) {
                    onDefault(true)
                }
            }
        }
        if (target is ModelTarget.Backup && saved != null) item {
            OutlinedButton({ onDefault(false) }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Remove this backup") }
        }
        item { ModelSearch(query, "Search connected models") { query = it } }
        rows.sortedWith(compareByDescending<Pair<ModelConnection, List<ModelChoice>>> { (account, _) -> account.id == suggested?.connectionId }
            .thenByDescending { (account, choices) -> "${account.id}/${choices.first().id}" in favourites }).forEach { (connection, choices) ->
            item(key = "account-${connection.id}") {
                ModelHeading(listOf(connection.name, connection.label).filter(String::isNotBlank).distinct().joinToString(" · "))
            }
            items(choices, key = { "${connection.id}/${it.id}" }) { model ->
                val active = selected?.connectionId == connection.id && selected?.modelId == model.id
                if (active) {
                    ModelCard(highlight = true) {
                        val key = "${connection.id}/${model.id}"
                        val favourite = key in favourites
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            providerLogo(connection.provider)?.let { Icon(androidx.compose.ui.res.painterResource(it), null, Modifier.size(28.dp)) }
                            Column(Modifier.weight(1f)) {
                                if (suggested?.connectionId == connection.id && suggested.modelId == model.id)
                                    Text("Suggested", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                                ModelHeading(model.name)
                                ModelHint(model.id)
                            }
                            IconToggleButton(favourite, {
                                favourites = if (favourite) favourites - key else favourites + key
                                prefs.edit().putStringSet("ids", favourites).apply()
                            }) { Icon(if (favourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                if (favourite) "Remove from favourites" else "Add to favourites") }
                        }
                        health.of(connection, model.id)?.let { HealthLine(it) }
                        model.textModelName?.let { ModelHint("Uses $it for text work") }
                        priceLabel(connection, model)?.let { Text(it, style = NodMono) }
                        EffortControl(model.efforts, selected?.effort, enabled) { effort ->
                            selected = ModelSelection(connection.id, model.id, effort)
                        }
                        val choice = selected
                        ModelPrimary("Use this model", enabled && choice != null && choice.effort in model.efforts) {
                            choice?.let(onSelect)
                        }
                    }
                } else {
                    ModelRow(model.name, listOfNotNull("Favourite".takeIf { "${connection.id}/${model.id}" in favourites },
                        health.of(connection, model.id)?.takeIf { it.failing() }?.summary() ?: priceLabel(connection, model) ?: model.id).joinToString(" · "),
                        NodIcons.Spark, enabled, provider = connection.provider,
                        current = saved?.modelId == model.id && saved.connectionId == connection.id) { selected = ModelSelection(connection.id, model.id, model.defaultEffort) }
                }
            }
        }
        if (rows.isEmpty()) item {
            ModelRow("No models available", "Connect or refresh a provider, or try another search.", Icons.Default.Info)
        }
    }
}

/** A dot and one line: teal when the model last answered, red when it last failed. */
@Composable
internal fun HealthLine(record: ModelRecord) {
    val summary = record.summary() ?: return
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).background(if (record.failing()) colors.error else if (record.broken) colors.outline else colors.tertiary, androidx.compose.foundation.shape.CircleShape))
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = if (record.failing()) colors.error else colors.onSurfaceVariant)
    }
}

private fun priceLabel(connection: ModelConnection, model: ModelChoice): String? {
    if (connection.provider == "elevenlabs") return null
    if (model.pricing == JsonPrimitive("variable")) return "Variable pricing"
    val pricing = model.pricing as? JsonObject ?: return null
    val input = (pricing["input"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val output = (pricing["output"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val usd = NumberFormat.getCurrencyInstance(Locale.US).apply { maximumFractionDigits = 6 }
    return "${usd.format(input)} in · ${usd.format(output)} out / 1M tokens"
}
