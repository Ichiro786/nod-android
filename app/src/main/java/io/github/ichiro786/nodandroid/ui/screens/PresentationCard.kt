package io.github.ichiro786.nodandroid.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.ensureActive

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
        if (place.valid) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(place.geoUri()))) }
                .onFailure { previewableCardUrl(place.webUrl())?.let { safe -> runCatching { links.openUri(safe) } } }
        }
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card.title.isNotBlank()) Text(card.title, style = MaterialTheme.typography.headlineSmall)
            card.caption?.let { Text(it) }
            if (card.type.isEmpty()) {
                // Previews are text only, never route them through active row or link panels.
                card.columns.forEach { row -> Text(listOf(row.label, row.value).filter(String::isNotBlank).joinToString(" · ")) }
                return@Column
            }
            card.status?.let { CardChip(it, highlight = true) }
            card.chart?.let { ChartPanel(it) }
            if (card.fields.isNotEmpty()) FieldPanel(card.fields)
            card.code?.let { CodePanel(it) }
            card.body?.let { BodyPanel(it) }
            if (card.seats.isNotEmpty()) SeatPanel(card.seats)
            var expanded by rememberSaveable(card.type, card.title) { mutableStateOf(false) }
            val preview = 4
            val rows = if (expanded) card.columns else card.columns.take(preview)
            rows.forEach { row -> CardRowPanel(row, repository, links, openPlace) }
            if (card.columns.size > preview) TextButton({ expanded = !expanded }) {
                Text(if (expanded) "Show less" else "View all (${card.columns.size})")
            }
            if (card.links.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                card.links.forEach { link ->
                    val appPath = appPagePath(link.url)
                    if (appPath != null) {
                        if (phoneAppRoute(appPath)) {
                            FilledTonalButton({ links.openUri(appPath) }) { Text(link.label) }
                        } else {
                            Text("${link.label} · Open in Nod",
                                Modifier.padding(vertical = 8.dp),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        val safe = if (card.type == "facts") actionCardUrl(link.url) else previewableCardUrl(link.url)
                        if (safe != null) {
                            val host = hostLabel(safe)
                            FilledTonalButton(
                                { links.openUri(safe) },
                                Modifier.semantics { if (host != null) contentDescription = "${link.label}, opens $host" },
                            ) { Text(link.label) }
                        }
                    }
                }
            }
            card.note?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun CardChip(text: String, highlight: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraSmall, color = if (highlight) colors.tertiaryContainer else colors.secondaryContainer,
        contentColor = if (highlight) colors.onTertiaryContainer else colors.onSecondaryContainer) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}

private fun hostLabel(url: String): String? =
    runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() }

@Composable
private fun MapsButton(label: String, open: () -> Unit) {
    TextButton(
        open,
        Modifier.semantics { if (label.isNotBlank()) contentDescription = "Open $label in Maps" },
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Icon(Icons.Default.LocationOn, null, Modifier.size(20.dp))
        Text("Open in Maps", Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun CardPicture(picture: Picture, repository: NodRepository) {
    if (!artifactId.matches(picture.id)) return
    val bitmap by produceState<android.graphics.Bitmap?>(null, repository.remote, picture.id) {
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
            row.photos.forEach { CardPicture(it, repository) }
            if (row.label.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.service?.let { AppMark(it, row.label) }
                Text(row.label, style = MaterialTheme.typography.titleMedium)
            }
            if (row.detail.isNotBlank()) Text(row.detail, style = MaterialTheme.typography.bodyMedium)
            if (row.value.isNotBlank()) SelectionContainer { CardChip(row.value, row.highlight) }
            val place = row.place?.takeIf { it.valid }
            val safeLink = row.link?.let(::previewableCardUrl)
            if (place != null || safeLink != null) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                place?.let { MapsButton(row.label) { openPlace(it) } }
                safeLink?.let { link ->
                    val host = hostLabel(link)
                    TextButton(
                        { links.openUri(link) },
                        Modifier.semantics { if (host != null) contentDescription = "Open ${row.label} on $host" },
                    ) { Text("Open") }
                }
            }
        }
    }
}

@Composable
private fun FieldPanel(fields: List<CardRow>) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            SelectionContainer { Text(code.value, style = NodMono.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize)) }
        }
    }
}

@Composable
private fun BodyPanel(body: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        SelectionContainer {
            Text(body, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A recommendation does not reserve a seat or change its availability. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeatPanel(seats: List<Seat>) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val rows = remember(seats) { seatRows(seats) }
            var expanded by rememberSaveable { mutableStateOf(false) }
            val shown = if (expanded) rows else rows.take(5)
            shown.forEachIndexed { index, (row, list) ->
                val section = list.first().section
                if (index == 0 || shown[index - 1].second.first().sectionId != list.first().sectionId)
                    Text(section, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (row.isNotEmpty()) Text(row, Modifier.width(32.dp), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium)
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        list.forEach { seat -> SeatChip(seat, seat.label.removePrefix(row).ifEmpty { seat.label }) }
                    }
                }
            }
            if (rows.size > 5) TextButton({ expanded = !expanded }) {
                Text(if (expanded) "Show fewer rows" else "View all ${rows.size} rows")
            }
            seats.filter { it.recommended }.forEach { seat ->
                Text("Recommended · ${seat.section} · ${seat.label}", color = colors.primary, style = MaterialTheme.typography.titleSmall)
            }
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    SeatState.Unknown -> "Unknown"
    SeatState.Open -> "Open"
    SeatState.Taken -> "Unavailable"
}

@Composable
private fun SeatChip(seat: Seat, shown: String) {
    val colors = MaterialTheme.colorScheme
    val (fill, ink) = when (seat.state) {
        SeatState.Unknown -> colors.surfaceContainer to colors.onSurface
        SeatState.Open -> colors.secondaryContainer to colors.onSecondaryContainer
        SeatState.Taken -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    val spoken = listOf("Seat ${seat.label}", seatWord(seat.state).lowercase(), seat.detail,
        if (seat.recommended) "Recommended" else "").filter { it.isNotBlank() }.joinToString(", ")
    Surface(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, shape = MaterialTheme.shapes.small,
        color = fill, contentColor = ink) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            val mark = if (seat.recommended) "★ " else ""
            Text(mark + shown + if (seat.state == SeatState.Unknown) " ?" else "", style = MaterialTheme.typography.labelLarge,
                textDecoration = if (seat.state == SeatState.Taken) TextDecoration.LineThrough else null)
            if (seat.detail.isNotBlank()) Text(seat.detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SliceChart(chart: Chart) {
    val c = MaterialTheme.colorScheme
    val palette = listOf(c.primary, c.tertiary, c.secondary, c.primaryContainer, c.tertiaryContainer, c.secondaryContainer,
        c.inversePrimary, c.onPrimaryContainer, c.onTertiaryContainer, c.onSecondaryContainer, c.outline, c.outlineVariant)
    val values = chart.series.singleOrNull()?.values?.filterNotNull() ?: return
    if (values.size !in 1..palette.size || values.size != chart.labels.size) return
    val total = values.sum()
    if (total <= 0.0 || !total.isFinite()) return
    val summary = remember(chart) { chart.summary() }
    Surface(shape = MaterialTheme.shapes.medium, color = c.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.size(160.dp).align(Alignment.CenterHorizontally).semantics { contentDescription = summary }) {
                var start = -90f
                values.forEachIndexed { index, value ->
                    val sweep = (360 * value / total).toFloat()
                    drawArc(palette[index], start, sweep, useCenter = true)
                    start += sweep
                }
                if (chart.kind == "donut") drawCircle(c.surfaceContainerLowest, size.minDimension * .28f)
            }
            chart.table().forEachIndexed { index, row ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(12.dp).background(palette[index], CircleShape))
                    Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(row.value, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartPanel(chart: Chart) {
    if (chart.kind == "pie" || chart.kind == "donut") return SliceChart(chart)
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
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (shown.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                shown.forEachIndexed { i, series ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(palette[i], CircleShape))
                        Text(series.name, Modifier.padding(start = 8.dp), style = type.labelMedium)
                    }
                }
            }
            Text(chart.label(top), color = colors.onSurfaceVariant, style = type.labelSmall)
            val summary = remember(chart) { chart.summary() }
            Canvas(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = summary }) {
                val pad = 8.dp.toPx()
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
                    val gap = min(2.dp.toPx(), slot * .12f)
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
