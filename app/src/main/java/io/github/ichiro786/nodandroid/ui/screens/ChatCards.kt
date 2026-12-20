package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.ensureActive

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
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(if (label.isBlank()) 32.dp else 40.dp).background(colors.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
        contentAlignment = Alignment.Center) {
        if (label.isNotBlank()) Text(label, color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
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

@Composable
internal fun Presentation(card: ChatCard, repository: NodRepository) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.title, style = MaterialTheme.typography.headlineSmall)
            card.caption?.let { Text(it) }
            card.columns.forEach { row ->
                Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.picture?.let { picture ->
                            val bitmap by produceState<android.graphics.Bitmap?>(null, picture.id) {
                                try {
                                    value = repository.picture(picture.id)
                                } catch (_: Exception) {
                                    coroutineContext.ensureActive()
                                }
                            }
                            bitmap?.let {
                                Image(it.asImageBitmap(), picture.alt,
                                    Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(MaterialTheme.shapes.small))
                            } ?: Text(picture.alt.ifBlank { "Image unavailable" }, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(row.label, style = MaterialTheme.typography.titleMedium)
                        if (row.detail.isNotBlank()) Text(row.detail, style = MaterialTheme.typography.bodyMedium)
                        if (row.value.isNotBlank()) Surface(shape = MaterialTheme.shapes.extraSmall,
                            color = if (row.highlight) colors.tertiaryContainer else colors.secondaryContainer) {
                            Text(row.value, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            card.note?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun ApprovalCard(message: Message, home: Home, repository: NodRepository) {
    val approval = message.approval ?: return
    val id = message.id
    val colors = MaterialTheme.colorScheme
    val enabled = approval.state == "pending" && home.canAnswer(message)
    val task = message.work?.takeIf { work -> work.kind == "task" && home.tasks.any { it.id == work.id } }
    val channel = approval.fields?.find { it.label == "Channel" }?.value
    val reply = approval.title.startsWith("Reply") || (approval.slug == "slack" && message.text.contains("reply", true))
    val verb = if (reply) "reply" else approval.title.substringBefore(' ').lowercase()
    val receipt = when (approval.state) {
        "working" -> "Approved · Working"
        "done" -> "Approved · Done"
        "declined" -> "Skipped"
        "expired" -> "Expired"
        "pending" -> home.answered[id]?.let { "Answered · $it" }
        else -> desktop
    }
    AnimatedContent(
        targetState = receipt,
        transitionSpec = {
            (fadeIn(spring(1f, 600f)) togetherWith fadeOut(spring(1f, 600f)))
                .using(SizeTransform { _, _ -> spring(.8f, 380f) })
        },
        label = "Approval receipt",
    ) { result ->
        if (result != null) {
            Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainer) {
                Text("${approval.title} · $result", Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.padding(14.dp))
            }
            return@AnimatedContent
        }
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, shadowElevation = 0.dp,
            color = colors.surfaceContainerHigh, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatMark(if (approval.slug == "slack") "#" else approval.app.take(1))
                    Text(listOfNotNull(approval.app.ifBlank { "Nod" }, channel).joinToString(" · "),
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
                approval.body?.let {
                    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                        Text(it, Modifier.fillMaxWidth().padding(16.dp))
                    }
                }
                message.text.takeIf { it.isNotBlank() && it != approval.body && it != approval.cardQuestion }?.let { Text(it) }
                message.work?.title?.takeIf { it.isNotBlank() }?.let { Text("From $it", style = NodMono) }
                val presses = remember { MutableInteractionSource() }
                val pressed by presses.collectIsPressedAsState()
                val corner by animateDpAsState(
                    if (pressed) 12.dp else 28.dp, spring(.8f, 380f), label = "Approval press",
                )
                Button({ repository.approve(id, true) }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    enabled, shape = RoundedCornerShape(corner), interactionSource = presses) {
                    Icon(Icons.Default.Check, null)
                    Text("Yes, $verb", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
                FilledTonalButton({ repository.approve(id, false) }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    enabled) { Text("Skip this step") }
                if (task != null) OutlinedButton({ repository.stopTask(id) }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled, border = BorderStroke(1.dp, colors.error)) {
                    Text("Stop the task", color = colors.error)
                }
                Text(if (approval.body != null) "Nothing is sent until you nod." else "Nothing happens until you nod.",
                    Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.bodySmall)
                ProgressOrError(home, id)
            }
        }
    }
}

internal fun Message.plainBubble() = !computerOnly && !unsupported && !pending && approval == null &&
    answerChoices == null && suggestions == null && presentation == null && attachments.isEmpty() &&
    replyTo == null && replyToMessageId == null && reaction == null && text.isNotBlank()

internal fun Message.joinsBubble(older: Message): Boolean {
    if (role != older.role || botId != older.botId) return false
    val start = localTime(older.createdAt) ?: return false
    val end = localTime(createdAt) ?: return false
    return start.toLocalDate() == end.toLocalDate() && !end.isBefore(start) && !end.isAfter(start.plusSeconds(120))
}

internal fun Message.shortTime() = localTime(createdAt)?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
