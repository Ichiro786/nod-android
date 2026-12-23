package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import io.github.ichiro786.nodandroid.data.ReplyIssue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal const val desktop = "Finish this on your computer"
internal const val unsupportedMessage = "Open this on your computer"

/** A chat notice's words: a short [title] saying what to do, and the [reason] it's shown, if known. */
internal data class NoticeText(val title: String, val reason: String? = null)

internal val paymentNotice = NoticeText("This payment needs your computer", "Enter the card security code there.")
internal fun approvalNotice(title: String) =
    NoticeText("This approval needs your computer", title.ifBlank { "An action Nod can’t confirm here." })
internal val unsupportedNotice = NoticeText(unsupportedMessage, "This message can’t be shown on your phone.")
@Composable
internal fun RecoveryCard(issue: ReplyIssue, models: () -> Unit, settings: () -> Unit, retry: (() -> Unit)?) {
    var expanded by remember(issue) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Info, null, tint = colors.primary)
                Text(issue.title, style = MaterialTheme.typography.titleMedium)
            }
            androidx.compose.animation.AnimatedVisibility(expanded) {
                Text(issue.detail, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (issue.models) FilledTonalButton(models) { Text("Change model") }
                else if (retry == null) FilledTonalButton(settings) { Text("Settings") }
                if (retry != null) TextButton(retry) { Text("Try again") }
                TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide details" else "Details") }
            }
        }
    }
}

@Composable
internal fun ChatNotice(
    text: NoticeText, error: Boolean = false, action: (() -> Unit)? = null, actionEnabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (error) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (error || text === unsupportedNotice) Icons.Default.Info else Icons.Default.Lock, null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(text.title, style = MaterialTheme.typography.titleMedium)
                    text.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                if (action != null) TextButton(action, enabled = actionEnabled) { Text("Try again") }
            }
        }
    }
}
