package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono

/** Changing this chat's model from a failure: what to suggest, and the request to send again once it changes. */
internal data class ModelSwitch(val suggestion: ModelSelection?, val resend: Message?, val reason: String?)

/**
 * A failed run. The best next move is the filled button; what the host reported is behind Details.
 * [latest] cards offer to change the model. Older ones are history, and keep only Retry and Details.
 */
@Composable
internal fun FailureCard(
    failure: RunFailure, modelName: String?, latest: Boolean, canSwitch: Boolean, modifier: Modifier = Modifier,
    retry: (() -> Unit)?, switchModel: () -> Unit, openModels: () -> Unit, openUsage: () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val kind = failure.kind
    StatusCard(
        icon = when (kind) {
            FailureKind.AccessDenied, FailureKind.SignIn -> Icons.Default.Lock
            FailureKind.UsageLimit, FailureKind.SpendLimit -> NodIcons.Wallet
            FailureKind.RateLimited -> NodIcons.Clock
            FailureKind.Offline -> NodIcons.Globe
            else -> Icons.Default.Warning
        },
        title = failure.title, body = failure.cause(modelName), modifier = modifier, tone = CardTone.Failure,
        extra = {
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(open, enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHighest) {
                    Column(Modifier.padding(start = 12.dp, end = 4.dp, bottom = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Reported by your Nod", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                            IconButton({ clipboard.setText(AnnotatedString(failure.details)) }) {
                                Icon(NodIcons.Copy, "Copy details", Modifier.size(20.dp))
                            }
                        }
                        SelectionContainer(Modifier.padding(end = 8.dp)) { Text(failure.details.ifBlank { "No details were sent." }, style = NodMono) }
                    }
                }
            }
        },
    ) {
        val switches = latest && canSwitch && kind !in listOf(FailureKind.SpendLimit, FailureKind.Offline, FailureKind.HostError)
        val leads = switches && (!kind.retryHelps || retry == null)
        if (kind == FailureKind.SpendLimit) CardAction("Open spending", primary = latest, onClick = openUsage)
        if (switches && leads) CardAction("Switch model", primary = true, onClick = switchModel)
        if (kind == FailureKind.SignIn) CardAction("Check sign-in", primary = !switches && latest, onClick = openModels)
        if (retry != null) CardAction("Retry", primary = latest && kind.retryHelps, onClick = retry)
        if (switches && !leads) CardAction("Switch model", onClick = switchModel)
        TextButton({ open = !open }, Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (open) "Expanded" else "Collapsed" }) {
            Text(if (open) "Hide details" else "Details")
        }
    }
}

/** The model picker, opened from a failure with the suggested model first. Nothing changes until one is chosen. */
@Composable
internal fun SwitchModelSheet(repository: NodRepository, home: Home, switch: ModelSwitch, openModels: () -> Unit, close: () -> Unit) {
    val models = repository.models ?: return
    val state by models.state.collectAsStateWithLifecycle()
    val health by repository.health.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    var resend by rememberSaveable { mutableStateOf(switch.resend != null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(models) { if (snapshot == null) models.load() }
    LaunchedEffect(state.error) { if (state.error != null) busy = false }
    fun choose(choice: ModelSelection) {
        busy = true
        error = null
        repository.switchModel(choice, switch.resend.takeIf { resend }) { failed ->
            busy = false
            if (failed == null) close() else error = failed
        }
    }
    WorkSheet("Switch model", close) {
        Text(home.bot?.let { "For ${it.name}. Other chats keep their model." } ?: "For your main chat. Bots with their own model keep it.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        switch.resend?.let { message ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(resend, enabled = !busy, role = Role.Switch) { resend = it },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Send my message again", style = MaterialTheme.typography.titleMedium)
                    Text("“${(message.displayText ?: message.text).lineSequence().firstOrNull { it.isNotBlank() }?.take(80) ?: "Attachment"}”",
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(resend, null, enabled = !busy)
            }
        }
        when {
            snapshot != null -> ModelPicker(snapshot, ModelTarget.Chat, Modifier.fillMaxWidth().fillMaxHeight(.75f), error ?: state.error,
                !state.busy && !busy, ::choose, {}, botChoice = home.bot?.let { repository.chatModel() }, health = health, suggested = switch.suggestion,
                heading = false)
            state.busy -> WorkLoading()
            else -> {
                ModelError(state.error ?: "Couldn’t load models.")
                CardAction("Retry", onClick = models::load)
            }
        }
        if (snapshot != null && snapshot.connections.none { it.pickable(false).isNotEmpty() }) {
            CardAction("Connect a model", primary = true) { close(); openModels() }
        }
    }
}

/** Shown above the composer before a message is wasted on a model that is known not to answer. */
@Composable
internal fun ModelWarningRow(warning: ModelWarning, busy: Boolean, use: (ModelSelection) -> Unit, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(horizontal = Dock.Side), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text("${warning.model} can’t answer now", style = MaterialTheme.typography.labelLarge)
                Text(warning.record.kind?.short.orEmpty(), style = MaterialTheme.typography.bodySmall)
            }
            val instead = warning.instead
            CardAction(if (instead != null) "Use ${warning.insteadName}" else "Choose a model", primary = true, enabled = !busy) {
                if (instead != null) use(instead) else choose()
            }
        }
    }
}

internal val FailureKind.short get() = when (this) {
    FailureKind.AccessDenied -> "Access refused"
    FailureKind.SignIn -> "Needs a new sign-in"
    FailureKind.UsageLimit -> "Usage limit reached"
    FailureKind.SpendLimit -> "Spending limit reached"
    FailureKind.RateLimited -> "Too many requests"
    FailureKind.ModelUnavailable -> "Didn’t respond"
    FailureKind.TooLong -> "Chat too long"
    FailureKind.Offline -> "Computer was offline"
    FailureKind.HostError, FailureKind.Unknown -> "Failed"
}

/** One line of history for a model or connection, or null when Nod has none yet. */
internal fun ModelRecord.summary(): String? {
    fun time(ms: Long) = moment(java.time.Instant.ofEpochMilli(ms).toString())
    return when {
        failing() -> "${kind?.short ?: "Failed"} · ${time(checkNotNull(failedAt))}"
        broken -> "Last tried ${time(checkNotNull(failedAt))} · ${(kind?.short ?: "Failed").replaceFirstChar(Char::lowercase)}"
        okAt != null -> "Answered · ${time(okAt)}"
        else -> null
    }
}
