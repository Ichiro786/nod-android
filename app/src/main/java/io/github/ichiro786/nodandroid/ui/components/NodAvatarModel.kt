package io.github.ichiro786.nodandroid.ui.components
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*

/**
 * Nod's colours, from the theme. The body is Nod's pink, primaryContainer, in light and dark. Material You's dark themes
 * have a deep primaryContainer, so there Nod takes the bright primary instead and never sinks into the background.
 */
@Immutable
internal data class NodAvatarColors(
    val body: Color, val asleep: Color, val ink: Color, val asleepInk: Color, val alert: Color, val ring: Color, val shine: Color, val spark: Color,
)

internal fun ColorScheme.nodAvatarColors(dark: Boolean, bright: Boolean = primaryContainer.luminance() > .3f) = NodAvatarColors(
    body = if (bright) primaryContainer else primary,
    asleep = if (dark) outlineVariant else lerp(outlineVariant, outline, .22f),
    ink = if (bright) onPrimaryContainer else onPrimary,
    asleepInk = if (dark) outline else lerp(outline, onPrimaryContainer, .3f),
    alert = error,
    ring = surface,
    shine = if (dark) onSurface else surfaceContainerLowest,
    spark = tertiary,
)

/**
 * One face, measured from the concept's drawings. Units are hundredths of the avatar's size from its centre. Everything
 * is a number, so any two faces blend, even when a change interrupts another.
 */
@Immutable
internal data class Face(
    val eyeX: Float = 0f, val eyeY: Float, val eyeWide: Float, val eyeTall: Float,
    /** How far a closed eye bows: down asleep, up when happy. */
    val lid: Float = 0f,
    val mouthX: Float = 0f, val mouthY: Float, val mouthHalf: Float,
    /** The mouth's upper and lower edge. The same number for both is a line; a deeper lower edge is an open grin. */
    val curve: Float = 0f, val drop: Float = curve,
    /** A small round "o". */
    val oh: Float = 0f,
)

internal fun NodState.face() = when (this) {
    Idle -> Face(eyeY = -5f, eyeWide = 4.1f, eyeTall = 5.9f, mouthY = 7.4f, mouthHalf = 12.4f, curve = 9.4f)
    Thinking -> Face(eyeX = -2.6f, eyeY = -10.9f, eyeWide = 3.8f, eyeTall = 5.3f, mouthX = .6f, mouthY = 9.1f, mouthHalf = 5.9f, curve = 3f)
    Working -> Face(eyeY = -3f, eyeWide = 4.2f, eyeTall = 4f, mouthY = 9.4f, mouthHalf = 8.2f)
    NeedsYou -> Face(eyeY = -6.5f, eyeWide = 5.1f, eyeTall = 7.3f, mouthY = 10.6f, mouthHalf = 0f, oh = 1f)
    Done -> Face(eyeY = -1.6f, eyeWide = 4.1f, eyeTall = 0f, lid = -10f, mouthY = 6.4f, mouthHalf = 13.4f, curve = 0f, drop = 15f)
    Asleep -> Face(eyeY = -3.5f, eyeWide = 4.1f, eyeTall = 0f, lid = 7f, mouthY = 10.3f, mouthHalf = 4.1f)
}

/**
 * Whether [state] moves on its own and needs the frame clock: spin, morph, bounce, drifting Z. Idle and Done hold
 * still between transitions (Idle still blinks, Done still pops), so the header stops redrawing every frame.
 */
internal fun NodState.needsClock() = this != Idle && this != Done
