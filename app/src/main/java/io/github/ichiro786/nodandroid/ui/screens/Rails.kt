package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.components.NodIcons

/** Draws [side] past the padding on both edges, so a rail runs off the screen instead of stopping short of it. */
internal fun Modifier.bleed(side: Dp) = layout { measurable, constraints ->
    val extra = side.roundToPx()
    val placed = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * extra))
    layout(constraints.maxWidth, placed.height) { placed.place(-extra, 0) }
}

@Composable
internal fun SectionTitle(title: String, count: Int? = null, all: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (count != null) Text("  $count", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        if (all != null) TextButton(all) { Text("View all") }
    }
}

/** A titled row of cards that scrolls sideways. Shows a preview; [all] opens the whole list. */
@Composable
internal fun <T> Rail(
    title: String, entries: List<T>, key: (T) -> Any, count: Int? = null, all: (() -> Unit)? = null, card: @Composable (T) -> Unit,
) {
    Column {
        SectionTitle(title, count, all)
        LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries, key = key) { Box(Modifier.animateItem()) { card(it) } }
        }
    }
}

@Composable
internal fun RailCard(
    title: String, detail: String?, footnote: String?, modifier: Modifier = Modifier, urgent: Boolean = false, enabled: Boolean = true,
    mark: @Composable () -> Unit, open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(open, modifier.width(208.dp).height(160.dp), enabled = enabled, shape = MaterialTheme.shapes.extraLarge,
        color = if (urgent) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (urgent) colors.onSecondaryContainer else colors.onSurface) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                mark()
                Spacer(Modifier.weight(1f))
                if (urgent) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (urgent) colors.onSecondaryContainer else colors.onSurfaceVariant)
            if (!footnote.isNullOrBlank()) Text(footnote, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                color = if (urgent) colors.onSecondaryContainer else colors.onSurfaceVariant)
        }
    }
}

internal fun artifactIcon(type: String): ImageVector = when (type) {
    "images" -> NodIcons.Picture
    "data" -> NodIcons.Table
    "slides" -> Icons.Default.PlayArrow
    else -> NodIcons.Document
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ArtifactMark(type: String) {
    val colors = MaterialTheme.colorScheme
    val image = type == "images"
    Box(Modifier.size(40.dp).background(if (image) colors.tertiaryContainer else colors.secondaryContainer, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center) {
        Icon(artifactIcon(type), null, Modifier.size(20.dp), tint = if (image) colors.onTertiaryContainer else colors.onSecondaryContainer)
    }
}
