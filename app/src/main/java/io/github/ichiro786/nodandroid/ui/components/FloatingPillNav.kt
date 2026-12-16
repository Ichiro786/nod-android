package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.ui.NodTab

/**
 * Icon-only pill nav. The selected tab grows into a filled pill with its label; the others stay icons. [badges]
 * follow [navBadges]: a count (or a dot) on the tab where the waiting items live.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingPillNav(
    hazeState: HazeState,
    selectedTab: NodTab?,
    badges: Map<NodTab, NavBadge>,
    onSelectTab: (NodTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Row(
        modifier = modifier.frosted(hazeState, CircleShape).selectableGroup().padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NodTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val badge = badges[tab]
            val fill by animateColorAsState(
                targetValue = if (selected) colors.primary else Color.Transparent,
                animationSpec = motion.fastEffectsSpec(),
                label = "Tab selection",
            )
            val ink = if (selected) colors.onPrimary else colors.onSurfaceVariant
            Row(
                modifier = Modifier.height(48.dp).widthIn(min = 52.dp).clip(CircleShape).background(fill)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelectTab(tab) })
                    .semantics {
                        contentDescription = tab.title
                        if (badge != null) stateDescription = badge.description
                    }
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgedBox(badge = {
                    // No content gives the small dot; a label gives the counted badge.
                    when {
                        badge == null -> Unit
                        badge.label.isEmpty() -> Badge(containerColor = colors.error, contentColor = colors.onError)
                        else -> Badge(containerColor = colors.error, contentColor = colors.onError) { Text(badge.label) }
                    }
                }) { NodTabIcon(tab, ink) }
                // The label rides in with the pill's growth; the selectable already carries the tab's name.
                AnimatedVisibility(
                    visible = selected,
                    enter = expandHorizontally(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                    exit = shrinkHorizontally(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                ) {
                    Text(tab.title, Modifier.padding(start = 8.dp).clearAndSetSemantics {}, color = ink,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun NodTabIcon(tab: NodTab, tint: Color) {
    Canvas(Modifier.size(24.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(tabPaths.getValue(tab), tint, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private val tabPaths = NodTab.entries.associateWith { tab ->
    Path().apply {
        when (tab) {
            NodTab.Chat -> {
                moveTo(4f, 17f)
                cubicTo(0f, 10f, 6f, 4f, 12f, 4f)
                cubicTo(18f, 4f, 21f, 8f, 21f, 12f)
                cubicTo(21f, 18f, 15f, 21f, 8f, 19f)
                lineTo(3f, 20f)
                close()
            }
            NodTab.Tasks -> {
                moveTo(4f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 20f)
                lineTo(4f, 20f)
                close()
                moveTo(8f, 12f)
                lineTo(11f, 15f)
                lineTo(16f, 9f)
            }
            NodTab.Activity -> {
                moveTo(3f, 12f)
                lineTo(7f, 12f)
                lineTo(10f, 4f)
                lineTo(14f, 20f)
                lineTo(17f, 12f)
                lineTo(21f, 12f)
            }
            NodTab.Trust -> {
                moveTo(12f, 3f)
                lineTo(20f, 6f)
                lineTo(20f, 12f)
                cubicTo(20f, 16f, 17f, 20f, 12f, 21f)
                cubicTo(7f, 20f, 4f, 16f, 4f, 12f)
                lineTo(4f, 6f)
                close()
                moveTo(9f, 12f)
                lineTo(11f, 14f)
                lineTo(15f, 10f)
            }
        }
    }
}
