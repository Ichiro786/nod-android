package io.github.ichiro786.nodandroid.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.offset

/**
 * Space content leaves under the floating header. It is fixed: the Working pill and the error banner
 * float over content instead of pushing it down.
 */
internal fun headerClearance(settingsChrome: Boolean): Dp = if (settingsChrome) 68.dp else 86.dp

/** Space content leaves above the bottom edge: room for the floating pill nav, or a small margin without it. */
internal fun navClearance(pillNav: Boolean): Dp = if (pillNav) 96.dp else 16.dp

/** Clear the system bars plus chrome; when the keyboard is taller, sit right on top of it instead. */
internal fun contentBottom(bars: Dp, chrome: Dp, ime: Dp): Dp = max(bars + chrome, ime)

/**
 * Content padding for destinations. Insets are read only when a side is calculated, so lists that take it as
 * contentPadding follow the keyboard in layout without recomposing the whole NavHost on every frame.
 */
@Immutable
internal data class ChromePadding(
    private val bars: PaddingValues,
    private val ime: PaddingValues,
    private val top: Dp,
    private val bottom: Dp,
    private val side: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = bars.calculateLeftPadding(layoutDirection) + side
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = bars.calculateRightPadding(layoutDirection) + side
    override fun calculateTopPadding() = bars.calculateTopPadding() + top
    override fun calculateBottomPadding() =
        contentBottom(bars.calculateBottomPadding(), bottom, ime.calculateBottomPadding())
}

/** [base] with its top replaced by [top], for content that sits under a pinned heading. */
@Immutable
internal data class BelowPadding(private val base: PaddingValues, private val top: Dp) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = base.calculateLeftPadding(layoutDirection)
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = base.calculateRightPadding(layoutDirection)
    override fun calculateTopPadding() = top
    override fun calculateBottomPadding() = base.calculateBottomPadding()
}

/** Room for a list between the floating header and a dock measured by its scaffold, both read only in layout. */
@Immutable
internal data class DockPadding(
    private val chrome: PaddingValues, private val dock: PaddingValues, private val side: Dp, private val gap: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = side
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = side
    override fun calculateTopPadding() = chrome.calculateTopPadding() + gap
    override fun calculateBottomPadding() = dock.calculateBottomPadding() + gap
}

/** Bottom padding resolved during layout, so keyboard motion relayouts instead of recomposing. */
internal fun Modifier.bottomPadding(padding: PaddingValues): Modifier = layout { measurable, constraints ->
    val bottom = padding.calculateBottomPadding().roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.offset(vertical = -bottom))
    val height = (placeable.height + bottom).coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(placeable.width, height) { placeable.placeRelative(0, 0) }
}

/** Draw beyond the dock, without reserving space or intercepting scroll gestures. */
internal fun Modifier.dockShade(color: Color, nav: Boolean = false) = drawWithCache {
    val edge = (if (nav) 48.dp else 56.dp).toPx()
    val gradient = Brush.verticalGradient(
        0f to color.copy(alpha = 0f), .25f to color.copy(alpha = .08f),
        .50f to color.copy(alpha = .28f), .72f to color.copy(alpha = .62f),
        .88f to color.copy(alpha = .88f), 1f to color.copy(alpha = if (nav) .94f else .98f),
        startY = -edge, endY = if (nav) size.height else 8.dp.toPx(),
    )
    onDrawBehind { drawRect(gradient, Offset(0f, -edge), Size(size.width, size.height + edge)) }
}
