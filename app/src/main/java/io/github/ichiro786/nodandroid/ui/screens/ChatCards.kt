package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.nodShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import androidx.compose.ui.unit.IntSize
import io.github.ichiro786.nodandroid.ui.morphThrough

private fun localTime(raw: String) = runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()) }.getOrNull()
internal fun Message.dateLabel() = localTime(createdAt)?.toLocalDate()?.let { date ->
    when (date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatMark(label: String = "") {
    if (label.isBlank()) return io.github.ichiro786.nodandroid.ui.components.NodAvatar(io.github.ichiro786.nodandroid.data.NodState.Idle, Modifier.size(32.dp), animated = false)
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(40.dp).background(colors.primaryContainer, nodShape()),
        contentAlignment = Alignment.Center) {
        Text(label, color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun Brief(time: String?, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChatMark()
                val stamp = time?.let(::localTime)?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                Text(listOfNotNull("Morning brief", stamp).joinToString(" · "),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
            }
            content()
        }
    }
}

internal enum class ReceiptKind { Approved, Skipped, Expired, Answered, Computer }

/** What became of an approval, for its receipt row. */
internal data class ApprovalReceipt(val label: String, val kind: ReceiptKind)

/**
 * The receipt for an approval in [state], or null while it still waits for a nod here. [answered] is the answer
 * this phone already sent for a pending one. Any state this app doesn't know is finished on the computer.
 */
internal fun approvalReceipt(state: String, answered: String?, failure: String? = null): ApprovalReceipt? = when (state) {
    "working" -> ApprovalReceipt("Approved · Working", ReceiptKind.Approved)
    "done" -> ApprovalReceipt("Approved · Done", ReceiptKind.Approved)
    "declined" -> ApprovalReceipt("Skipped", ReceiptKind.Skipped)
    "expired", "uncertain" -> {
        val reason = failure?.takeIf { it.length <= 240 && safeApprovalText(it) && it.none { ch -> ch in "<>{}" } }
        val status = when {
            state == "uncertain" -> "May have run. Check the app before trying again."
            failure != null -> "Didn’t run. Check the app for details."
            else -> "Expired"
        }
        ApprovalReceipt(listOfNotNull(status, reason).joinToString("\n"), ReceiptKind.Expired)
    }
    "pending" -> answered?.let { ApprovalReceipt("Answered · $it", ReceiptKind.Answered) }
    else -> ApprovalReceipt(desktop, ReceiptKind.Computer)
}

@Composable
internal fun ApprovalReceiptRow(title: String, receipt: ApprovalReceipt) {
    val colors = MaterialTheme.colorScheme
    val approved = receipt.kind == ReceiptKind.Approved
    val icon = when (receipt.kind) {
        ReceiptKind.Approved, ReceiptKind.Answered -> Icons.Default.Check
        ReceiptKind.Skipped -> Icons.Default.Close
        ReceiptKind.Computer, ReceiptKind.Expired -> Icons.Default.Info
    }
    Surface(Modifier.fillMaxWidth().semantics {
        liveRegion = LiveRegionMode.Polite
    }, shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = if (approved) colors.tertiary else colors.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(title.ifBlank { "Approval" }, style = MaterialTheme.typography.titleMedium)
                Text(receipt.label, color = if (approved) colors.tertiary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ApprovalCard(message: Message, home: Home, repository: NodRepository) {
    val approval = message.approval ?: return
    val speaker = message.speakerName?.takeIf { it.isNotBlank() }
        ?: message.speakerBotId?.let { id -> home.bots.find { it.id == id }?.name ?: "Helper" }
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    AnimatedContent(
        targetState = approvalReceipt(approval.state, home.answered[message.id], approval.failure),
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { morphThrough(size) },
        contentKey = { it != null },
        label = "Approval receipt",
    ) { receipt ->
        if (receipt != null) ApprovalReceiptRow(listOfNotNull(speaker, approval.title).joinToString(" · "), receipt)
        else ApprovalPrompt(message, approval, speaker, home, repository)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApprovalPrompt(message: Message, approval: Approval, speaker: String?, home: Home, repository: NodRepository) {
    val id = message.id
    val colors = MaterialTheme.colorScheme
    val enabled = approval.state == "pending" && home.canAnswer(message)
    val task = message.work?.takeIf { work ->
        work.kind == "task" && home.tasks.any { it.id == work.id && it.botId == home.botId }
    }
    val verb = approval.label(true).lowercase()
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, shadowElevation = 0.dp,
        color = colors.surfaceContainerHigh, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChatMark(if (approval.slug == "slack") "#" else approval.app.take(1))
                Text(listOfNotNull(speaker, approval.app).joinToString(" · "),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Surface(shape = MaterialTheme.shapes.extraSmall, color = colors.secondaryContainer) {
                    Text("Needs your nod", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(approval.cardQuestion ?: approval.title.trimEnd('?') + "?", style = MaterialTheme.typography.headlineMedium)
            if (approval.cardQuestion != null) Text(approval.title)
            approval.fields?.forEach { field ->
                Row {
                    Text(field.label, Modifier.widthIn(min = 68.dp), color = colors.onSurfaceVariant)
                    Text(field.value)
                }
            }
            approval.askedBecause()?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
            approval.body?.let {
                Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                    Text(it, Modifier.fillMaxWidth().padding(16.dp))
                }
            }
            message.text.takeIf { it.isNotBlank() && it != approval.body && it != approval.cardQuestion }?.let { Text(it) }
            message.work?.title?.takeIf { it.isNotBlank() }?.let { Text("From $it", style = NodMono) }
            Button({ repository.approve(id, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = enabled, shapes = pressMorph()) {
                Icon(Icons.Default.Check, null)
                Text("Yes, $verb", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(ConnectedGap)) {
                val count = if (task == null) 1 else 2
                FilledTonalButton({ repository.approve(id, false) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), enabled = enabled,
                    shapes = connectedShapes(0, count), contentPadding = PaddingValues(8.dp)) {
                    Text(approval.label(false, task != null))
                }
                if (task != null) FilledTonalButton({ repository.stopTask(id) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), enabled = enabled,
                    shapes = connectedShapes(1, count), contentPadding = PaddingValues(8.dp)) {
                    Text("Stop the task")
                }
            }
            Text("Nothing happens until you nod.",
                Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.bodySmall)
            ProgressOrError(home, id)
        }
    }
}

internal fun Message.plainBubble() = !computerOnly && !unsupported && !pending && approval == null &&
    answerChoices == null && suggestions == null && presentation == null && attachments.isEmpty() &&
    replyTo == null && replyToMessageId == null && reaction == null && reactions.isEmpty() && text.isNotBlank()

internal fun Message.joinsBubble(older: Message): Boolean {
    if (role != older.role || botId != older.botId || speakerBotId != older.speakerBotId || speakerName != older.speakerName) return false
    val start = localTime(older.createdAt) ?: return false
    val end = localTime(createdAt) ?: return false
    return start.toLocalDate() == end.toLocalDate() && !end.isBefore(start) && !end.isAfter(start.plusSeconds(120))
}

/** A time goes under a message only where the conversation pauses, so quick exchanges stay clean. */
internal fun showsTime(message: Message, newer: Message?): Boolean {
    if (newer == null) return true
    val at = localTime(message.createdAt) ?: return false
    val next = localTime(newer.createdAt) ?: return true
    return next.isAfter(at.plusMinutes(10))
}

/**
 * A message's own time, shown on long-press: the time alone today, "Yesterday" and the time, otherwise the date
 * and the time. Null when the server sent no readable time (a reply still streaming).
 */
internal fun messageTime(
    createdAt: String, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone),
    locale: Locale = Locale.getDefault(),
): String? {
    val at = runCatching { Instant.parse(createdAt).atZone(zone) }.getOrNull() ?: return null
    val time = at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    return when (at.toLocalDate()) {
        today -> time
        today.minusDays(1) -> "Yesterday, $time"
        else -> "${at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))}, $time"
    }
}
