package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.springUp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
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
internal fun ChatMark() {
    io.github.ichiro786.nodandroid.ui.components.NodAvatar(io.github.ichiro786.nodandroid.data.NodState.Idle,
        Modifier.size(32.dp), animated = false)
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

internal const val questionDisclosure = "Nod sent no tool details with this question. Approve only if you recognize it."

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
    val short = '\n' !in receipt.label && receipt.label.length <= 28
    Surface(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
        liveRegion = LiveRegionMode.Polite
    }, shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val ink = if (approved) colors.tertiary else colors.onSurfaceVariant
            Icon(icon, null, Modifier.size(20.dp), tint = ink)
            Column(Modifier.weight(1f)) {
                Text(title.ifBlank { "Approval" }, color = colors.onSurfaceVariant)
                if (!short) Text(receipt.label, color = ink, style = MaterialTheme.typography.bodyMedium)
            }
            if (short) Text(receipt.label, color = ink, style = MaterialTheme.typography.labelLarge)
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
    val enabled = approval.state == "pending" && home.currentCard(message)
    val task = message.work?.takeIf { work ->
        work.kind == "task" && home.tasks.any { it.id == work.id && it.botId == home.botId }
    }
    val primary = if (approval.generic) approval.label(true) else "Yes, ${approval.label(true).lowercase()}"
    var editing by remember(id, approval) { mutableStateOf<String?>(null) }
    val original = approval.body.orEmpty()
    Surface(Modifier.fillMaxWidth().springUp(id), shape = MaterialTheme.shapes.extraLarge, shadowElevation = 0.dp,
        color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(colors.primaryContainer, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                    Text(if (approval.slug == "slack") "#" else approval.app.ifBlank { "Nod" }.take(1), color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
                }
                val channel = approval.fields?.firstOrNull { it.label == "Channel" }?.value
                Text(listOfNotNull(speaker, approval.app.ifBlank { "Nod".takeIf { speaker == null } }, channel).joinToString(" · "),
                    Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
                Surface(shape = MaterialTheme.shapes.small, color = colors.secondaryContainer) {
                    Text("Needs your nod", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(approval.cardQuestion ?: approval.title.trimEnd('?') + "?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (approval.cardQuestion != null) FactRow("Action", approval.title)
                approval.fields?.forEach { FactRow(it.label, it.value) }
            }
            val draft = editing
            if (draft == null) approval.body?.let {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                    SelectionContainer { Text(it, Modifier.padding(16.dp)) }
                }
            } else OutlinedTextField(draft, { if (it.length <= 4_000) editing = it }, Modifier.fillMaxWidth(), label = { Text("Your version") }, shape = MaterialTheme.shapes.large)
            message.text.takeIf { it.isNotBlank() && it != approval.body && it != approval.cardQuestion }?.let { Text(it) }
            // The host cites the work an action came from. It sends no row or page numbers, so none are shown.
            listOfNotNull(message.work?.title?.takeIf { it.isNotBlank() }?.let { "From $it" }, approval.askedBecause()).joinToString(" · ")
                .ifEmpty { null }?.let { Text(it, color = colors.onSurfaceVariant, style = NodMono) }
            if (draft != null) {
                val ready = enabled && draft.isNotBlank() && draft.trim() != original.trim() && repository.safeInput(draft) &&
                    !home.refusesCode(draft) && safeApprovalText(draft)
                Button({ if (repository.reword(message, draft)) editing = null }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = ready, shape = MaterialTheme.shapes.extraLarge) {
                    Text("Give Nod this version", style = MaterialTheme.typography.titleMedium)
                }
                TextButton({ editing = null }, Modifier.align(Alignment.CenterHorizontally)) { Text("Keep the original") }
                Text(if (approval.generic) "This sends a change request, not approval. Ask Nod to show the revised action before it runs."
                    else "Nod drops this draft, writes it again with your words and asks once more before anything is sent.",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            } else {
                Button({ repository.approve(message, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                    enabled = enabled, shapes = pressMorph()) {
                    Icon(Icons.Default.Check, null)
                    Text(primary, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
                val rest = listOfNotNull(
                    ("Edit" to { editing = original }).takeIf { original.isNotBlank() },
                    (if (task != null && !approval.generic) "Skip this step" else approval.label(false)) to { repository.approve(message, false) },
                    ("Stop the task" to { repository.stopTask(message) }).takeIf { task != null })
                ConnectedActions(rest, enabled)
                Text(if (approval.questionOnly) questionDisclosure
                    else if (approval.generic) "Approve only if you recognize this action." else "Nothing is sent until you nod.",
                    Modifier.align(Alignment.CenterHorizontally), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            home.answerConflict(message)?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error, style = MaterialTheme.typography.bodyMedium)
            }
            ProgressOrError(home, id)
        }
    }
}

/** The quieter answers under a full-width yes: one control, each button as wide as its words need. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectedActions(actions: List<Pair<String, () -> Unit>>, enabled: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ConnectedGap)) {
        actions.forEachIndexed { index, (label, act) ->
            FilledTonalButton(act, modifier = Modifier.weight(label.length.coerceIn(8, 16).toFloat()).heightIn(min = 52.dp), enabled = enabled,
                shapes = connectedShapes(index, actions.size), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                Text(label, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun FactRow(label: String, value: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(label, Modifier.width(68.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, Modifier.weight(1f))
}

/** What is waiting and what is moving, under today's brief. Read from the task list, so a row never outlives its task. */
@Composable
internal fun BriefTasks(home: Home, open: (String) -> Unit) {
    val rows = (home.tasks.filter { it.status == "needs_you" } + home.tasks.filter { it.status == "working" }).take(3)
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { task ->
            Surface({ open(task.id) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorkShape(task.status)
                    Text(task.title, Modifier.weight(1f))
                    StatusPill(task.status)
                }
            }
        }
    }
}

/** Reply chips about the first thing that waits. With nothing waiting, the brief's own openers. */
internal fun briefReplies(tasks: List<Task>): List<Suggestion> {
    val first = tasks.firstOrNull { it.status == "needs_you" } ?: return listOf(Suggestion("What’s urgent?"), Suggestion("Plan my day"))
    return listOf(Suggestion("Handle it now", "Let’s deal with “${first.title}” now."), Suggestion("Remind me later", "Remind me about “${first.title}” this afternoon."))
}

/** "09:41 · GPT-6 · 3 steps" under an agent message: only the parts that are known. */
internal fun agentInfo(time: String?, model: String?, steps: Int?): String = listOfNotNull(
    time?.takeIf { it.isNotBlank() },
    model?.takeIf { it.isNotBlank() },
    steps?.takeIf { it > 0 }?.let { "$it step${if (it == 1) "" else "s"}" },
).joinToString(" · ")

/** "GPT-6 · $0.04 · 3 steps" under a finished reply. Only what the host's own ledger says about this message. */
@Composable
internal fun ReplyReceipt(
    entry: LedgerEntry, snapshot: ModelsSnapshot?, work: WorkRepository, steps: MutableMap<String, Int>, open: () -> Unit,
    time: String? = null, detailed: Boolean = false,
) {
    val online = LocalConnection.current == Connection.Connected
    LaunchedEffect(entry.id, online) {
        if (online && entry.id !in steps) runCatching { work.steps(entry.id).total }.onSuccess { steps[entry.id] = it }
    }
    val named = remember(entry, snapshot) {
        entry.copy(models = entry.models.map { used -> used.copy(model = snapshot?.connections?.firstNotNullOfOrNull { c -> c.models.find { it.id == used.model }?.name } ?: used.model) })
    }
    val line = if (detailed) listOfNotNull(time?.takeIf { it.isNotBlank() }, named.receipt(steps[entry.id]).ifEmpty { null }).joinToString(" · ")
        else named.receipt(steps[entry.id])
    if (line.isNotEmpty()) Box(Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = "Open the receipt", onClick = open).heightIn(min = 32.dp).padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart) { Caption(line) }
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
