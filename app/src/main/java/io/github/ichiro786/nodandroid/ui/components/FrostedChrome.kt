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
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme

@Composable
internal fun Modifier.frosted(hazeState: HazeState, shape: Shape): Modifier {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val hairline = Color.White.copy(alpha = if (LocalNodDarkTheme.current) 0.08f else 0.80f)
    val backdrop = if (Build.VERSION.SDK_INT >= 31) {
        Modifier.hazeEffect(hazeState) {
            backgroundColor = surface
            tints = listOf(HazeTint(surface.copy(alpha = 0.60f)))
            fallbackTint = HazeTint(surface.copy(alpha = 0.82f))
            blurRadius = 22.dp
            noiseFactor = 0f
        }
    } else {
        Modifier.background(surface.copy(alpha = 0.82f))
    }

    return shadow(6.dp, shape, clip = false)
        .clip(shape)
        .border(1.dp, hairline, shape)
        .then(backdrop)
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
        progress = { io.github.ichiro786.nodandroid.data.setupFraction(step) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.secondaryContainer,
    )
}
