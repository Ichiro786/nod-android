package io.github.ichiro786.nodandroid.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.morphThrough
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.ensureActive

private fun localTime(raw: String) = runCatching { Instant.parse(raw).atZone(ZoneId.systemDefault()) }.getOrNull()
internal fun Message.dateLabel() = localTime(createdAt)?.toLocalDate()?.let { date ->
    when (date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatMark(label: String = "") {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(30.dp).background(colors.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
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

/**
 * A reply's presentation card. Every part is optional and drawn only when present, so a chart, a flight list,
 * a booking, a seat map, places, a pass, a draft, apps, a schedule run, a bug report, a diagram and any type
 * this app doesn't know all share one surface. Links go through the chat's [links] router; places open in a
 * maps app, or the web map when none is installed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Presentation(card: ChatCard, repository: NodRepository, links: UriHandler) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val openPlace: (Place) -> Unit = { place ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(place.geoUri()))) }
            .onFailure { runCatching { links.openUri(place.webUrl()) } }
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card.title.isNotBlank()) Text(card.title, style = MaterialTheme.typography.headlineSmall)
            card.caption?.let { Text(it) }
            card.status?.let { CardChip(it, highlight = true) }
            card.chart?.let { ChartPanel(it) }
            if (card.fields.isNotEmpty()) FieldPanel(card.fields, twoUp = card.type in passTypes)
            card.code?.let { CodePanel(it) }
            card.body?.let { BodyPanel(it, card.bodyMono) }
            if (card.seats.isNotEmpty()) SeatPanel(card.seats)
            card.columns.forEach { row ->
                if (row.heading) Text(row.label, Modifier.padding(top = 4.dp), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge)
                else CardRowPanel(row, repository, links, openPlace)
            }
            card.place?.let { place -> MapsButton { openPlace(place) } }
            if (card.links.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                card.links.forEach { link -> FilledTonalButton({ links.openUri(link.url) }) { Text(link.label) } }
            }
            card.note?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private val passTypes = setOf("pass", "boarding-pass", "ticket")

@Composable
private fun CardChip(text: String, highlight: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraSmall, color = if (highlight) colors.tertiaryContainer else colors.secondaryContainer,
        contentColor = if (highlight) colors.onTertiaryContainer else colors.onSecondaryContainer) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun MapsButton(open: () -> Unit) {
    TextButton(open, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp))
        Text("Open in Maps", Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun CardPicture(picture: Picture, repository: NodRepository) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, picture.id) {
        try {
            value = repository.picture(picture.id)
        } catch (_: Exception) {
            coroutineContext.ensureActive()
        }
    }
    bitmap?.let {
        Image(it.asImageBitmap(), picture.alt, Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(MaterialTheme.shapes.small))
    } ?: Text(picture.alt.ifBlank { "Image unavailable" }, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun CardRowPanel(row: CardRow, repository: NodRepository, links: UriHandler, openPlace: (Place) -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            row.picture?.let { CardPicture(it, repository) }
            if (row.label.isNotBlank()) Text(row.label, style = MaterialTheme.typography.titleMedium)
            if (row.detail.isNotBlank()) Text(row.detail, style = MaterialTheme.typography.bodyMedium)
            if (row.value.isNotBlank()) CardChip(row.value, row.highlight)
            if (row.place != null || row.link != null) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.place?.let { place -> MapsButton { openPlace(place) } }
                row.link?.let { link -> TextButton({ links.openUri(link) }) { Text("Open") } }
            }
        }
    }
}

/** The card's own fields: label and value side by side, or a pass's two-up grid of label over value. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldPanel(fields: List<CardRow>, twoUp: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLowest) {
        if (twoUp) FlowRow(Modifier.fillMaxWidth().padding(12.dp), maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fields.forEach { field ->
                Column(Modifier.weight(1f)) {
                    Text(field.label, color = colors.onSurfaceVariant, style = type.labelMedium)
                    Text(field.value.ifBlank { field.detail }, style = type.titleMedium)
                }
            }
        } else Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fields.forEach { field ->
                if (field.value.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(field.label, Modifier.weight(.4f), color = colors.onSurfaceVariant, style = type.bodyMedium)
                    Text(field.value, Modifier.weight(.6f), style = type.bodyMedium)
                } else Column {
                    Text(field.label, color = colors.onSurfaceVariant, style = type.labelMedium)
                    Text(field.detail, style = type.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun CodePanel(code: CardRow) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(code.label, style = MaterialTheme.typography.labelMedium)
            SelectionContainer { Text(code.value, style = NodMono, fontSize = 22.sp) }
        }
    }
}

@Composable
private fun BodyPanel(body: String, mono: Boolean) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        SelectionContainer {
            Text(body, Modifier.padding(12.dp), style = if (mono) NodMono else MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * A seat map: one line per row when labels carry a row number. State is never color alone: your seat has a
 * check, taken seats are struck through, and each seat reads its state aloud.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeatPanel(seats: List<Seat>) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            seatRows(seats).forEach { (row, list) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (row.isNotEmpty()) Text(row, Modifier.width(28.dp), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.forEach { seat -> SeatChip(seat, seat.label.removePrefix(row).ifEmpty { seat.label }) }
                    }
                }
            }
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SeatState.entries.forEach { state ->
                    val count = seats.count { it.state == state }
                    if (count > 0) Text("${seatWord(state)} · $count", color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun seatWord(state: SeatState) = when (state) {
    SeatState.Picked -> "Yours"
    SeatState.Open -> "Open"
    SeatState.Taken -> "Taken"
}

@Composable
private fun SeatChip(seat: Seat, shown: String) {
    val colors = MaterialTheme.colorScheme
    val (fill, ink) = when (seat.state) {
        SeatState.Picked -> colors.primary to colors.onPrimary
        SeatState.Open -> colors.secondaryContainer to colors.onSecondaryContainer
        SeatState.Taken -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    val spoken = listOf("Seat ${seat.label}", seatWord(seat.state).lowercase(), seat.detail).filter { it.isNotBlank() }.joinToString(", ")
    Surface(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, shape = MaterialTheme.shapes.small,
        color = fill, contentColor = ink) {
        Row(Modifier.heightIn(min = 36.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (seat.state == SeatState.Picked) Icon(Icons.Default.Check, null, Modifier.size(14.dp).padding(end = 2.dp))
            Text(shown, style = MaterialTheme.typography.labelLarge,
                textDecoration = if (seat.state == SeatState.Taken) TextDecoration.LineThrough else null)
        }
    }
}

/**
 * A bar or line chart. Series take theme colors in a fixed order and never cycle: a fifth series and beyond
 * appear only in the values table. Bars start at zero with 4 dp rounded data ends and a 2 dp gap; lines are
 * 2 dp with 8 dp markers ringed in the surface color. The grid is two hairlines. "Show values" is the table view,
 * and the canvas reads its values to TalkBack.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartPanel(chart: Chart) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.outline)
    val shown = chart.series.take(palette.size)
    val all = shown.flatMap { series -> series.values.filterNotNull() }
    val highest = all.maxOrNull() ?: return
    val lowest = all.min()
    val top = if (chart.line) highest else max(highest, 0.0)
    val bottom = if (chart.line) lowest else min(lowest, 0.0)
    val span = (top - bottom).takeIf { it > 0 } ?: 1.0
    val grid = colors.outlineVariant
    val ring = colors.surfaceContainerLowest
    var table by rememberSaveable { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (shown.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                shown.forEachIndexed { i, series ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(palette[i], CircleShape))
                        Text(series.name, Modifier.padding(start = 6.dp), style = type.labelMedium)
                    }
                }
            }
            Text(chart.label(top), color = colors.onSurfaceVariant, style = type.labelSmall)
            val summary = remember(chart) { chart.summary() }
            Canvas(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = summary }) {
                val pad = 6.dp.toPx()
                val height = size.height - pad * 2
                fun y(value: Double) = pad + (height * (1 - (value - bottom) / span)).toFloat()
                val hair = 1.dp.toPx()
                drawLine(grid, Offset(0f, pad), Offset(size.width, pad), hair)
                val base = y(if (chart.line) bottom else 0.0)
                drawLine(grid, Offset(0f, base), Offset(size.width, base), hair)
                val count = chart.labels.size.coerceAtLeast(1)
                if (chart.line) {
                    fun x(i: Int) = if (count > 1) i * size.width / (count - 1) else size.width / 2
                    shown.forEachIndexed { s, series ->
                        val path = Path()
                        var drawing = false
                        series.values.forEachIndexed { i, value ->
                            if (value == null) {
                                drawing = false
                            } else {
                                if (drawing) path.lineTo(x(i), y(value)) else path.moveTo(x(i), y(value))
                                drawing = true
                            }
                        }
                        drawPath(path, palette[s], style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        if (count <= 12) series.values.forEachIndexed { i, value ->
                            if (value != null) {
                                drawCircle(ring, 4.dp.toPx() + 2f, Offset(x(i), y(value)))
                                drawCircle(palette[s], 4.dp.toPx(), Offset(x(i), y(value)))
                            }
                        }
                    }
                } else {
                    val slot = size.width / count
                    val gap = 2.dp.toPx()
                    val bar = ((slot * .72f) - gap * (shown.size - 1)) / shown.size
                    val zero = y(0.0)
                    shown.forEachIndexed { s, series ->
                        series.values.forEachIndexed { i, value ->
                            if (value != null && bar > 0f) {
                                val left = i * slot + slot * .14f + s * (bar + gap)
                                val end = y(value)
                                val upper = min(end, zero)
                                val lower = max(max(end, zero), upper + 1f)
                                val radius = CornerRadius(min(4.dp.toPx(), bar / 2))
                                val up = value >= 0
                                val shape = RoundRect(left, upper, left + bar, lower,
                                    topLeftCornerRadius = if (up) radius else CornerRadius.Zero,
                                    topRightCornerRadius = if (up) radius else CornerRadius.Zero,
                                    bottomRightCornerRadius = if (up) CornerRadius.Zero else radius,
                                    bottomLeftCornerRadius = if (up) CornerRadius.Zero else radius)
                                drawPath(Path().apply { addRoundRect(shape) }, palette[s])
                            }
                        }
                    }
                }
            }
            if (bottom != 0.0) Text(chart.label(bottom), color = colors.onSurfaceVariant, style = type.labelSmall)
            if (!chart.line && chart.labels.size <= 8) Row(Modifier.fillMaxWidth()) {
                chart.labels.forEach {
                    Text(it, Modifier.weight(1f), color = colors.onSurfaceVariant, style = type.labelSmall,
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(chart.labels.first(), color = colors.onSurfaceVariant, style = type.labelSmall)
                if (chart.labels.size > 1) Text(chart.labels.last(), color = colors.onSurfaceVariant, style = type.labelSmall)
            }
            TextButton({ table = !table }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(if (table) "Hide values" else "Show values")
            }
            if (table) chart.table().forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(row.label, Modifier.weight(1f), style = type.bodyMedium)
                    Text(row.value, style = type.bodyMedium)
                }
            }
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
internal fun approvalReceipt(state: String, answered: String?): ApprovalReceipt? = when (state) {
    "working" -> ApprovalReceipt("Approved · Working", ReceiptKind.Approved)
    "done" -> ApprovalReceipt("Approved · Done", ReceiptKind.Approved)
    "declined" -> ApprovalReceipt("Skipped", ReceiptKind.Skipped)
    "expired" -> ApprovalReceipt("Expired", ReceiptKind.Expired)
    "pending" -> answered?.let { ApprovalReceipt("Answered · $it", ReceiptKind.Answered) }
    else -> ApprovalReceipt(desktop, ReceiptKind.Computer)
}

/** A settled approval: an icon for how it ended, its title, and the outcome as a chip. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReceiptRow(title: String, receipt: ApprovalReceipt) {
    val colors = MaterialTheme.colorScheme
    val (icon, fill, ink) = when (receipt.kind) {
        ReceiptKind.Approved -> Triple(NodIcons.Check, colors.tertiaryContainer, colors.onTertiaryContainer)
        ReceiptKind.Answered -> Triple(NodIcons.Chat, colors.secondaryContainer, colors.onSecondaryContainer)
        ReceiptKind.Computer -> Triple(NodIcons.Monitor, colors.secondaryContainer, colors.onSecondaryContainer)
        ReceiptKind.Skipped -> Triple(NodIcons.Stop, colors.surfaceContainerHighest, colors.onSurfaceVariant)
        ReceiptKind.Expired -> Triple(NodIcons.Clock, colors.surfaceContainerHighest, colors.onSurfaceVariant)
    }
    Surface(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).background(fill, MaterialShapes.Sunny.toShape()), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = ink)
            }
            Text(title.ifBlank { "Approval" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            CardChip(receipt.label, highlight = receipt.kind == ReceiptKind.Approved)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ApprovalCard(message: Message, home: Home, repository: NodRepository) {
    val approval = message.approval ?: return
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    // Deciding morphs the card into its receipt: the bounds shrink while the card fades out before the receipt fades
    // in. Keyed on settled or not, so a receipt's own label change (Answered to Approved) updates in place. A row that
    // first appears already settled shows its receipt straight away.
    AnimatedContent(
        targetState = approvalReceipt(approval.state, home.answered[message.id]),
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = { morphThrough(size) },
        contentKey = { it != null },
        label = "Approval receipt",
    ) { receipt ->
        if (receipt != null) ReceiptRow(approval.title, receipt) else ApprovalPrompt(message, approval, home, repository)
    }
}

/** An approval still waiting for a nod here: the question, its details and the Yes, Skip and Stop actions. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ApprovalPrompt(message: Message, approval: Approval, home: Home, repository: NodRepository) {
    val id = message.id
    val colors = MaterialTheme.colorScheme
    val enabled = home.canAnswer(message)
    val task = message.work?.takeIf { work -> work.kind == "task" && home.tasks.any { it.id == work.id } }
    val channel = approval.fields?.find { it.label == "Channel" }?.value
    val reply = approval.title.startsWith("Reply") || (approval.slug == "slack" && message.text.contains("reply", true))
    val verb = if (reply) "reply" else approval.title.substringBefore(' ').lowercase()
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, shadowElevation = 4.dp,
        color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
            Button({ repository.approve(id, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = enabled, shapes = pressMorph()) {
                Icon(Icons.Default.Check, null)
                Text("Yes, $verb", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            // M3 Expressive connected button group: round outer ends, tight joins, each button squares off on press.
            // No Edit button: the approval answer this app sends carries only yes or no, and there's no edit flow.
            val count = if (task != null) 2 else 1
            Row(horizontalArrangement = Arrangement.spacedBy(ConnectedGap)) {
                FilledTonalButton({ repository.approve(id, false) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = enabled, shapes = connectedShapes(0, count), contentPadding = PaddingValues(6.dp)) {
                    Text("Skip this step")
                }
                if (task != null) FilledTonalButton({ repository.stopTask(id) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = enabled, shapes = connectedShapes(1, count), contentPadding = PaddingValues(6.dp)) {
                    Text("Stop the task")
                }
            }
            Text(if (approval.body != null) "Nothing is sent until you nod." else "Nothing happens until you nod.",
                Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.bodySmall)
            ProgressOrError(home, id)
        }
    }
}
