package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodSegments(labels: List<String>, selection: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (labels.isEmpty()) return
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
    val minimum = with(LocalDensity.current) { widest.toDp() } + 32.dp
    val motion = MaterialTheme.motionScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 2.dp
        val slot = (maxWidth - gap * labels.lastIndex) / labels.size
        // On phones, let the selected shape and color carry the check before hiding a whole tab.
        val check = slot >= minimum || labels.size < 4
        val width = maxOf(48.dp, if (check) minimum else minimum - 20.dp, slot)
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            labels.forEachIndexed { index, label ->
                val selected = index == selection
                val start by animateDpAsState(if (selected || index == 0) 28.dp else 6.dp,
                    motion.fastSpatialSpec(), label = "Segment start")
                val end by animateDpAsState(if (selected || index == labels.lastIndex) 28.dp else 6.dp,
                    motion.fastSpatialSpec(), label = "Segment end")
                val fill by animateColorAsState(if (selected) colors.primary else colors.surfaceContainerHigh, motion.fastEffectsSpec(), label = "Segment fill")
                val ink by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface, motion.fastEffectsSpec(), label = "Segment ink")
                Row(
                    Modifier.width(width).heightIn(min = 48.dp).clip(RoundedCornerShape(start, end, end, start))
                        .background(fill)
                        .selectable(selected, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected && check) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = colors.onPrimary)
                    Text(label, color = ink,
                        style = style, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}
