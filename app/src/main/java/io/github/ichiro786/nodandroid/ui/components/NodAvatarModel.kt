package io.github.ichiro786.nodandroid.ui.components
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*

/**
 * Nod's colours, from the theme: the body is the light primary tone (primaryContainer in light, primary in dark, so
 * Nod stays a bright shape on dark and AMOLED backgrounds), features use its on-colour, and the needs-you dot uses
 * the error role. Material You recolours Nod with the rest of the app.
 */
@Immutable
internal data class NodAvatarColors(
    val body: Color, val asleep: Color, val ink: Color, val alert: Color, val ring: Color, val spark: Color,
)

internal fun ColorScheme.nodAvatarColors(dark: Boolean) = NodAvatarColors(
    body = if (dark) primary else primaryContainer,
    asleep = outline.copy(alpha = .75f),
    ink = if (dark) onPrimary else onPrimaryContainer,
    alert = error,
    ring = surface,
    spark = tertiary,
)

/**
 * Whether [state] moves on its own and needs the frame clock: spin, morph, bounce, drifting Z. Idle and Done hold
 * still between transitions (Idle still blinks, Done still pops), so the header stops redrawing every frame.
 */
internal fun NodState.needsClock() = this != Idle && this != Done
