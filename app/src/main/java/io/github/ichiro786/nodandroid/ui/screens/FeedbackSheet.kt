package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.util.UUID
import kotlinx.serialization.json.JsonObject

@Composable
internal fun FeedbackSheet(repository: CompanionRepository, close: () -> Unit) {
    val context = workRead(repository, Unit) { repository.feedback() }
    val action = rememberWorkAction()
    var category by remember { mutableStateOf("bug") }
    var message by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<FeedbackReport?>(null) }
    var preview by remember { mutableStateOf(false) }
    var payload by remember { mutableStateOf<JsonObject?>(null) }
    var receipt by remember { mutableStateOf<String?>(null) }
    val id = remember { UUID.randomUUID().toString() }
    val settings = context.value
    val editable = payload == null && !action.busy
    val status = when (receipt) {
        "submitted" -> "Feedback sent."
        "partial" -> "Feedback sent. Nod couldn’t deliver everything included."
        "rejected" -> "Nod rejected this submission."
        "unknown" -> "Nod is still confirming delivery."
        else -> null
    }
    WorkSheet("Send feedback", { if (!action.busy) close() }, secure = true) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkError(action.error)
            WorkError("Couldn’t check feedback availability.".takeIf { context.error }) { context.retry++ }
            if (settings == null && !context.error) WorkLoading()
            if (settings?.enabled == false) Text("Feedback delivery is unavailable on this server.")
            if (settings?.enabled == true) {
                settings.recipient?.let { Text("Send to $it", style = MaterialTheme.typography.bodyMedium) }
                if (status == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("bug" to "Bug", "feature" to "Idea", "other" to "Other").forEach { (value, label) ->
                            FilterChip(category == value, { category = value }, { Text(label) },
                                enabled = editable, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    WorkField(message, { if (repository.safeInput(it)) message = it.take(12_000) },
                        "What happened?", enabled = editable, singleLine = false)
                    if (report == null) {
                        OutlinedButton({
                            action.perform("Couldn’t build a diagnostic report.") { report = repository.report(); preview = true }
                        }, enabled = editable) { Text("Preview server diagnostics") }
                    } else {
                        FilledTonalButton({ preview = !preview }, enabled = !action.busy) {
                            Text(if (preview) "Hide diagnostics" else "Review included diagnostics")
                        }
                        if (preview) SelectionReport(report?.content.orEmpty())
                        OutlinedButton({ report = null; preview = false }, enabled = editable) { Text("Remove diagnostics") }
                    }
                    if (payload == null) Button({
                        val submitted = settings.submission(id, category, message, report?.id)
                        payload = submitted
                        action.perform("Delivery is unconfirmed. Check status before sending another report.") {
                            receipt = repository.sendFeedback(submitted).status
                        }
                    }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = editable && message.isNotBlank()) { Text("Send feedback") }
                }
                status?.let { Text(it) }
                if (payload != null && (receipt == null || receipt == "unknown")) {
                    OutlinedButton({
                        action.perform("Couldn’t check delivery. Try again shortly.") {
                            receipt = repository.feedbackStatus(id).status
                        }
                    }, enabled = !action.busy) { Text("Check delivery status") }
                }
            }
            FilledTonalButton(close, enabled = !action.busy) { Text("Close") }
        }
    }
}

@Composable
private fun SelectionReport(content: String) {
    Panel {
        Text(content, style = MaterialTheme.typography.bodySmall)
    }
}
