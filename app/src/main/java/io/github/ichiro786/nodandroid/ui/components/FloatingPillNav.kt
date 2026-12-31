package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.ui.NodTab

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
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val dock = LocalDock.current
    val interactive by remember(dock) { derivedStateOf { dock.interactive } }
    Row(
        modifier = modifier.graphicsLayer {
            val slide = dock.slide
            translationY = Dock.travel(dock.safe).toPx() * slide
            transformOrigin = TransformOrigin(.5f, 1f)
            scaleX = 1f - .08f * slide
            scaleY = scaleX
            alpha = 1f - dock.fade
        }.onFocusChanged { dock.navFocus = it.hasFocus }.focusGroup()
            .then(if (interactive) Modifier.selectableGroup() else Modifier.clearAndSetSemantics {})
            .frosted(hazeState, CircleShape, dock = true).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NodTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val badge = badges[tab]
            val fill by animateColorAsState(
                targetValue = if (selected) colors.primary else Color.Transparent,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "Tab selection",
            )
            val width by animateDpAsState(
                targetValue = if (selected) 72.dp else 52.dp,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "Tab width",
            )
            Box(
                // Read animated values in measure and draw, not in the row's composition.
                modifier = Modifier.layout { measurable, constraints ->
                    val target = Constraints.fixed(width.roundToPx(), 48.dp.roundToPx())
                    val child = measurable.measure(constraints.constrain(target))
                    layout(child.width, child.height) { child.placeRelative(0, 0) }
                }.clip(CircleShape).drawBehind { drawRect(fill) }
                    .then(if (!interactive) Modifier else Modifier.selectable(selected = selected, role = Role.Tab, onClick = {
                        if (!selected) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                        onSelectTab(tab)
                    }))
                    .semantics {
                        contentDescription = tab.title
                        if (badge != null) stateDescription = badge.description
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(24.dp)) {
                    NodTabIcon(tab, if (selected) colors.onPrimary else colors.onSurfaceVariant)
                    if (badge != null) {
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = if (badge.label.isEmpty()) 2.dp else 8.dp, y = if (badge.label.isEmpty()) (-2).dp else (-6).dp)
                                .defaultMinSize(if (badge.label.isEmpty()) 10.dp else 18.dp, if (badge.label.isEmpty()) 10.dp else 18.dp)
                                .background(colors.error, CircleShape).padding(horizontal = if (badge.label.isEmpty()) 0.dp else 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (badge.label.isNotEmpty()) Text(badge.label, Modifier.clearAndSetSemantics { },
                                color = colors.onError, style = MaterialTheme.typography.labelSmall)
                        }
                    }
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
