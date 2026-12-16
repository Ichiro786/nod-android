package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val PillCorner = 28.dp
private val InnerCorner = 7.dp

/** Corner radii (start, end) of segment [index] of [count]; the selected one is a full pill. */
internal fun segmentCorners(index: Int, count: Int, selected: Boolean): Pair<Dp, Dp> =
    if (selected) PillCorner to PillCorner
    else (if (index == 0) PillCorner else InnerCorner) to (if (index == count - 1) PillCorner else InnerCorner)

/**
 * Connected button group. Selection animates in place (fill, ink, shape morph and check mark), so the group
 * stays mounted when the content it controls changes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodSegments(labels: List<String>, selection: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        labels.forEachIndexed { index, label ->
            val selected = index == selection
            val (startTarget, endTarget) = segmentCorners(index, labels.size, selected)
            val start by animateDpAsState(startTarget, motion.fastSpatialSpec(), label = "Segment start corner")
            val end by animateDpAsState(endTarget, motion.fastSpatialSpec(), label = "Segment end corner")
            val fill by animateColorAsState(if (selected) colors.primary else colors.surfaceContainerHigh,
                motion.defaultEffectsSpec(), label = "Segment fill")
            val ink by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface,
                motion.defaultEffectsSpec(), label = "Segment ink")
            // Springs may overshoot; a corner can't go below zero.
            val s = start.coerceAtLeast(0.dp)
            val e = end.coerceAtLeast(0.dp)
            val shape = RoundedCornerShape(s, e, e, s)
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                    .background(fill)
                    .selectable(selected, role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(motion.fastEffectsSpec()) + expandHorizontally(motion.fastSpatialSpec()),
                    exit = fadeOut(motion.fastEffectsSpec()) + shrinkHorizontally(motion.fastSpatialSpec()),
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(15.dp), tint = ink)
                }
                Text(label, color = ink, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}
