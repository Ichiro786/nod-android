package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal const val desktop = "Finish this on your computer"
internal const val unsupportedMessage = "Open this on your computer"

/** A chat notice's words: a short [title] saying what to do, and the [reason] it's shown, if known. */
internal data class NoticeText(val title: String, val reason: String? = null)

internal val paymentNotice = NoticeText("This payment needs your computer", "Enter the card security code there.")
internal fun approvalNotice(title: String, block: io.github.ichiro786.nodandroid.data.ReviewBlock? = null) =
    NoticeText(title.ifBlank { "Review this approval on your computer" },
        listOfNotNull(block?.reason, "Review the full action on your computer.").joinToString(" "))
internal val unsupportedNotice = NoticeText(unsupportedMessage, "This message can’t be shown on your phone.")
@Composable
internal fun ChatNotice(
    text: NoticeText, error: Boolean = false, action: (() -> Unit)? = null, actionEnabled: Boolean = true,
    actionLabel: String = "Try again",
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
                if (action != null) TextButton(action, enabled = actionEnabled) { Text(actionLabel) }
            }
        }
    }
}
