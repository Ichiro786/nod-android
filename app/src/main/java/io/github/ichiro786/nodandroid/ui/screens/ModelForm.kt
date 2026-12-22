@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.flow.drop

@Composable
internal fun ModelForm(
    provider: ModelProvider,
    repository: ModelsRepository,
    state: ModelsState,
    openLink: (String) -> Boolean,
    onSaved: () -> Unit,
) {
    val key = remember(provider.id) { TextFieldState() }
    var fields by remember(provider.id) { mutableStateOf(emptyMap<String, String>()) }
    var workspaces by remember(provider.id) { mutableStateOf(emptyList<ModelNamedItem>()) }
    var formError by remember(provider.id) { mutableStateOf<String?>(null) }
    var saved by remember(provider.id) { mutableStateOf(false) }
    var submitted by remember(provider.id) { mutableStateOf(false) }
    fun edit(field: String, value: String) {
        fields = fields + (field to value)
        formError = null
        repository.clearError()
    }
    val enabled = !state.busy
    val colors = MaterialTheme.colorScheme
    val title = when (provider.id) {
        "amazon-bedrock" -> "Bedrock bearer token"
        "cloudflare-workers-ai", "cloudflare-ai-gateway" -> "API token"
        else -> if (provider.endpoint) "API key (optional)" else "API key"
    }

    LaunchedEffect(provider.id) {
        if (provider.id == "azure" && state.azure.isEmpty()) repository.loadAzure()
    }
    LaunchedEffect(key) {
        snapshotFlow { key.text }.drop(1).collect {
            if (provider.id == "anthropic" && submitted) fields = fields - "workspaceId"
            if (it.isNotEmpty()) saved = false
            formError = null
            submitted = false
            workspaces = emptyList()
        }
    }

    when (provider.id) {
        "openai" -> ModelMenu("API region", fields["region"] ?: "global",
            openAiRegions.map { ModelNamedItem(it.key, it.value) }, enabled) { edit("region", it) }
        "anthropic" -> {
            if (workspaces.isNotEmpty()) {
                ModelMenu("Claude workspace", fields["workspaceId"], workspaces, enabled) { edit("workspaceId", it) }
            }
            ModelInput("Workspace ID (optional)", fields["workspaceId"].orEmpty(), enabled) { edit("workspaceId", it) }
            if (workspaces.isEmpty()) ModelHint("Leave the workspace blank to let Nod find it.")
        }
        "amazon-bedrock" -> ModelInput("AWS region", fields["region"].orEmpty(), enabled, "us-east-1") { edit("region", it) }
        "azure" -> {
            if (state.busy) WorkLoading()
            ModelInput("Azure endpoint", fields["url"].orEmpty(), enabled, "https://your-resource.openai.azure.com", KeyboardType.Uri) { edit("url", it) }
            ModelInput("Deployment name", fields["deployment"].orEmpty(), enabled) { edit("deployment", it) }
            if (state.azure.isNotEmpty()) {
                ModelMenu("Azure model", fields["model"], state.azure, enabled) { edit("model", it) }
            } else if (enabled) {
                OutlinedButton(repository::loadAzure) { Text("Retry loading Azure models") }
            }
        }
        "cloudflare-workers-ai", "cloudflare-ai-gateway" -> {
            ModelInput("Cloudflare account ID", fields["accountId"].orEmpty(), enabled) { edit("accountId", it) }
            if (provider.id == "cloudflare-ai-gateway") {
                ModelInput("Gateway ID", fields["gatewayId"].orEmpty(), enabled) { edit("gatewayId", it) }
            }
        }
        "compatible", "bifrost" -> {
            ModelInput("Server address", fields["url"].orEmpty(), enabled, "http://localhost:11434/v1", KeyboardType.Uri) { edit("url", it) }
            ModelHint("Use an address Nod can reach from its server. Localhost means the Nod server. Choose a model with tool support.")
        }
    }

    OutlinedSecureTextField(
        state = key,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        textObfuscationMode = TextObfuscationMode.Hidden,
        label = { Text(title) },
        shape = RoundedCornerShape(12.dp),
        colors = modelFieldColors(),
        textStyle = NodMono,
    )
    ModelHint("Sent over HTTPS to your paired Nod server.")
    if (provider.bundled) {
        Text("This provider uses a bundled catalog. Nod checks access after you select a model.",
            style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
    }
    if (provider.id == "google") {
        ModelHint("Use a Gemini API key from Google AI Studio. Argon requires paid access. Flash has a limited free tier.")
    }
    if (provider.id == "anthropic") ModelHint("Claude plan sign-in is available in the Nod desktop app.")
    provider.keyUrl?.let { url ->
        FilledTonalButton({ if (!openLink(url)) formError = "Couldn’t open a browser." }, enabled = enabled) {
            Text("Get a key from ${provider.name}")
        }
    }
    formError?.let { ModelError(it) }
    if (saved) ModelHint("Provider connected. Choose a chat model if Nod asks for one.")
    val action = when {
        state.busy -> "Connecting…"
        provider.bundled -> "Save key"
        else -> "Connect"
    }
    ModelPrimary(action, enabled) {
        val secret = key.text.toString()
        formError = validateModelKeyForm(provider, secret, fields)
        if (formError == null) {
            submitted = true
            repository.add(provider, secret, fields, onWorkspaces = {
                workspaces = it
                formError = "Choose the workspace Nod should use, then connect again."
            }, onSaved = {
                key.edit { delete(0, length) }
                saved = true
                onSaved()
            })
        }
    }
}

@Composable
internal fun ModelSearch(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        placeholder = { Text(label) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        shape = CircleShape, singleLine = true, colors = modelFieldColors(),
    )
}

@Composable
internal fun ModelInput(
    label: String,
    value: String,
    enabled: Boolean,
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Ascii,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        label = { Text(label) }, placeholder = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        shape = RoundedCornerShape(12.dp), colors = modelFieldColors(),
    )
}

@Composable
internal fun ModelMenu(
    label: String,
    value: String?,
    items: List<ModelNamedItem>,
    enabled: Boolean,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = items.firstOrNull { it.id == value }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { open = true }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(selected?.let { "$label · ${it.name}" } ?: label, Modifier.weight(1f))
            Icon(Icons.Default.KeyboardArrowDown, null)
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 300.dp),
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            items.forEach {
                DropdownMenuItem(text = { Text(it.name) }, onClick = { onPick(it.id); open = false })
            }
        }
    }
}

@Composable
internal fun ModelCard(highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = groupShape(0, 1),
        color = if (highlight) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (highlight) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun ModelRow(
    title: String,
    detail: String,
    icon: ImageVector,
    enabled: Boolean = true,
    connected: Boolean = false,
    provider: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = groupShape(0, 1)
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).background(
                    if (connected) colors.tertiaryContainer else colors.secondaryContainer,
                    MaterialShapes.Clover4Leaf.toShape(),
                ),
                contentAlignment = Alignment.Center,
            ) {
                val logo = provider?.let(::providerLogo)
                val tint = if (connected) colors.onTertiaryContainer else colors.onSecondaryContainer
                if (logo != null) Icon(androidx.compose.ui.res.painterResource(logo), null, Modifier.size(24.dp), tint)
                else Icon(icon, null, Modifier.size(20.dp), tint)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail.isNotBlank()) ModelHint(detail)
            }
            if (onClick != null) Icon(Icons.Default.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
    if (onClick == null) Surface(shape = shape, color = colors.surfaceContainer, content = content)
    else Surface(onClick = onClick, enabled = enabled, shape = shape, color = colors.surfaceContainer, content = content)
}

@Composable
internal fun ModelHeading(text: String, large: Boolean = false) {
    Text(text, Modifier.semantics { heading() },
        style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleMedium)
}

@Composable
internal fun ModelHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ModelError(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp), color = colors.errorContainer, contentColor = colors.onErrorContainer,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ModelPrimary(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled, shape = CircleShape) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun modelFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
)

internal fun openModelLink(context: Context, url: String): Boolean = try {
    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url))
    true
} catch (_: ActivityNotFoundException) {
    false
}
