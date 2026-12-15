package io.github.ichiro786.nodandroid.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import io.github.ichiro786.nodandroid.ui.theme.LocalNodDarkTheme

@Composable
internal fun Modifier.frosted(hazeState: HazeState, shape: Shape): Modifier {
    val surface = MaterialTheme.colorScheme.surface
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
