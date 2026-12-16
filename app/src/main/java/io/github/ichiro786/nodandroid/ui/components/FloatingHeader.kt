package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.data.NodState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingHeader(
    hazeState: HazeState,
    state: NodState,
    step: String,
    /** Initial shown on the Settings button, from the paired server. */
    initial: String,
    onMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(colors.background, Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.widthIn(max = 608.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(52.dp)
                    .frosted(hazeState, CircleShape)
                    .clickable(role = Role.Button, onClick = onBack ?: onMenu),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (onBack == null) Icons.Default.Menu else Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (onBack == null) "Open navigation drawer" else "Back",
                    tint = colors.onSurface,
                )
            }
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .frosted(hazeState, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                NodAvatar(state)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(52.dp)
                    .frosted(hazeState, CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .semantics { contentDescription = "Open Settings" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(34.dp)
                        .background(colors.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(initial, style = MaterialTheme.typography.titleMedium, color = colors.onSecondaryContainer)
                }
            }
        }

        AnimatedVisibility(
            visible = state == NodState.Working || state == NodState.Thinking,
            enter = expandVertically(animationSpec = motion.defaultSpatialSpec()) +
                fadeIn(animationSpec = motion.fastEffectsSpec()),
            exit = shrinkVertically(animationSpec = motion.defaultSpatialSpec()) +
                fadeOut(animationSpec = motion.fastEffectsSpec()),
        ) {
            Row(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .heightIn(min = 32.dp)
                    .frosted(hazeState, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BouncingDots(colors.primary)
                Text(
                    text = step,
                    color = colors.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BouncingDots(color: Color) {
    val animation = rememberInfiniteTransition(label = "Working dots")
    val offsets = List(3) { index ->
        animation.animateFloat(
            initialValue = 0f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 850
                    1f at 180
                    0f at 380
                },
                initialStartOffset = StartOffset(index * 110),
            ),
            label = "Dot ${index + 1}",
        )
    }
    Canvas(Modifier.size(width = 23.dp, height = 14.dp)) {
        offsets.forEachIndexed { index, offset ->
            drawCircle(
                color = color,
                radius = 2.dp.toPx(),
                center = Offset((3.dp + 8.dp * index).toPx(), center.y - 4.dp.toPx() * offset.value),
            )
        }
    }
}
