package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.max
import kotlin.math.abs

internal object Dock {
    val Side = 16.dp
    val Bar = 56.dp
    val Nav = 56.dp
    val Gap = 8.dp
    val Lift = 8.dp
    val MinNavBottom = 20.dp
    val MinBarBottom = 12.dp
    val ImeGap = 8.dp
    val ListGap = 12.dp
    val MaxWidth = 640.dp

    fun navBottom(safe: Dp) = max(safe + Lift, MinNavBottom)
    fun barShown(safe: Dp) = navBottom(safe) + Nav + Gap
    fun barHidden(safe: Dp) = max(safe + Lift, MinBarBottom)
    fun travel(safe: Dp) = barShown(safe) - barHidden(safe)
    fun barReserved(safe: Dp, ime: Dp) = max(barShown(safe), ime + ImeGap)
    fun barDrawn(safe: Dp, ime: Dp, hide: Float) = max(lerp(barShown(safe), barHidden(safe), hide), ime + ImeGap)
    fun fade(hide: Float, ime: Dp) = maxOf((hide / .7f), ime / 120.dp).coerceIn(0f, 1f)
}

/** Distances and velocities are dp and dp/s. Positive is toward older rows. */
internal data class DockModel(val hide: Float = 0f, val slack: Float = 0f, val direction: Int = 0) {
    fun scroll(dy: Float, distance: Float, travel: Float): DockModel {
        if (distance <= 0f) return DockModel()
        if (dy == 0f) return this
        val sign = if (dy > 0f) 1 else -1
        val threshold = if (sign > 0) 16f else 24f
        val total = abs(dy) + if (sign == direction) slack else 0f
        val delta = (total - threshold).coerceAtLeast(0f) * sign
        return DockModel((hide + delta / travel).coerceIn(0f, minOf(1f, distance / travel)), minOf(total, threshold), sign)
    }

    fun settle(velocity: Float, distance: Float, travel: Float): Float {
        val closing = if (abs(velocity) > 300f) velocity > 0f else hide >= .5f
        return if (closing) (distance / travel).coerceIn(0f, 1f) else 0f
    }
}

internal enum class DockPolicy { Shown, Frozen, Tracking }
internal fun dockPolicy(chat: Boolean, exploration: Boolean, navFocus: Boolean, overlay: Boolean) = when {
    !chat || exploration || navFocus -> DockPolicy.Shown
    overlay -> DockPolicy.Frozen
    else -> DockPolicy.Tracking
}
