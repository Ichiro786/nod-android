package io.github.ichiro786.nodandroid.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme

/**
 * [sheet] is for a large surface that carries text over whatever is behind it, so it lets less through.
 * [blur] off draws the same glass without sampling the screen. A screen gets two live blurs, the composer or a sheet and
 * the navigation pill; anything smaller, or over a plain background, goes without.
 */
@Composable
internal fun Modifier.frosted(hazeState: HazeState, shape: Shape, scrim: Boolean = false, sheet: Boolean = false, blur: Boolean = true, dock: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = LocalNodDarkTheme.current
    val oled = dark && colors.surface == Color.Black
    val surface = if (oled) colors.surfaceContainerHigh else if (dark) colors.surfaceContainer else colors.surfaceContainerLow
    val tint = if (dock) (if (oled) .72f else .66f) else (if (dark) .52f else .48f) + if (sheet) .22f else 0f
    val fallback = if (dock) 1f else .92f
    val hairline = if (dark) colors.onSurface.copy(alpha = .10f) else colors.surfaceContainerLowest.copy(alpha = .80f)
    val backdrop = if (Build.VERSION.SDK_INT >= 31 && blur) {
        Modifier.hazeEffect(hazeState) {
            backgroundColor = surface
            tints = listOf(HazeTint(surface.copy(alpha = tint)))
            fallbackTint = HazeTint(surface.copy(alpha = fallback))
            blurRadius = 15.dp
            noiseFactor = 0f
        }
    } else {
        Modifier.background(if (blur) surface.copy(alpha = fallback) else surface)
    }

    if (scrim) return then(backdrop)
    if (dock) {
        val elevation = if (oled) 0.dp else if (dark) 8.dp else 6.dp
        val rim = Brush.verticalGradient(listOf(
            if (dark) colors.onSurface.copy(alpha = if (oled) .20f else .16f) else Color.White.copy(alpha = .8f),
            if (dark) colors.onSurface.copy(alpha = if (oled) .08f else .06f) else colors.outlineVariant.copy(alpha = .4f),
        ))
        return shadow(elevation, shape, clip = false).clip(shape).then(backdrop).border(1.dp, rim, shape)
    }
    return shadow(2.dp, shape, clip = false)
        .clip(shape)
        .then(backdrop)
        .border(1.dp, hairline, shape)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsHeader(
    hazeState: HazeState,
    onBack: () -> Unit,
    title: String = "Settings",
    step: Int? = null,
    backEnabled: Boolean = true,
    backLabel: String = "Back",
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .frosted(hazeState, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack, enabled = backEnabled) { Icon(Icons.AutoMirrored.Filled.ArrowBack, backLabel) }
            if (step == null) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            } else {
                Spacer(Modifier.weight(1f))
                Text(title, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (step != null) SetupProgress(step)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SetupProgress(step: Int) {
    LinearWavyProgressIndicator(
        progress = { step / 2f },
        // The last step still waves: it is where you are, not something finished.
        amplitude = { 1f },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.secondaryContainer,
    )
}
