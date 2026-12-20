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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun Modifier.frosted(hazeState: HazeState, shape: Shape, scrim: Boolean = false,
    floatingTint: Color? = null): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = LocalNodDarkTheme.current
    val oled = dark && colors.surface == Color.Black
    val surface = when {
        oled -> Color(0xFF141414)
        floatingTint != null -> floatingTint
        dark -> colors.surfaceContainer
        else -> colors.surfaceContainerLow
    }
    val tint = if (oled) .78f else if (dark) .66f else .60f
    val fallback = if (oled) .90f else if (dark) .86f else .82f
    val hairline = Color.White.copy(alpha = if (oled) .12f else if (dark) .08f else .80f)
    val backdrop = if (Build.VERSION.SDK_INT >= 31) {
        Modifier.hazeEffect(hazeState) {
            backgroundColor = surface
            tints = listOf(HazeTint(surface.copy(alpha = tint)))
            fallbackTint = HazeTint(surface.copy(alpha = fallback))
            if (floatingTint != null) inputScale = HazeInputScale.Fixed(.33f)
            blurRadius = if (floatingTint == null) 22.dp else 14.dp
            noiseFactor = if (floatingTint == null) 0f else .025f
        }
    } else {
        Modifier.background(surface.copy(alpha = fallback))
    }

    if (scrim) return then(backdrop)
    return shadow(6.dp, shape, clip = false)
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
        progress = { step / 4f },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.secondaryContainer,
    )
}
