package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Corner radius a lone button rests at, and the squarer radius it morphs to while pressed. */
internal val ButtonRest = 28.dp
internal val ButtonPressed = 12.dp
/** The inner corners of a connected group, which stay tight so the buttons read as one control. */
internal val ConnectedInner = 6.dp
/** The gap between buttons in a connected group. */
internal val ConnectedGap = 2.dp

/** A lone button that squares off while pressed (M3 Expressive shape morph). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun pressMorph(): ButtonShapes = ButtonShapes(RoundedCornerShape(ButtonRest), RoundedCornerShape(ButtonPressed))

/**
 * Outer and inner corner radii for a button in a connected group of [count], at rest or [pressed]. The group's
 * outer ends are round, the joins between buttons stay tight, and a pressed button squares its outer end.
 */
internal fun connectedCorners(count: Int, pressed: Boolean): Pair<Dp, Dp> {
    val outer = if (pressed) ButtonPressed else ButtonRest
    return if (count <= 1) outer to outer else outer to ConnectedInner
}

/** Shapes for button [index] of [count] in a connected group (M3 Expressive connected button group). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun connectedShapes(index: Int, count: Int): ButtonShapes {
    fun shape(pressed: Boolean): RoundedCornerShape {
        val (outer, inner) = connectedCorners(count, pressed)
        return when {
            count <= 1 -> RoundedCornerShape(outer)
            index == 0 -> RoundedCornerShape(outer, inner, inner, outer)
            index == count - 1 -> RoundedCornerShape(inner, outer, outer, inner)
            else -> RoundedCornerShape(inner)
        }
    }
    return ButtonShapes(shape(false), shape(true))
}
