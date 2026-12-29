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
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    /** What this chat's own turn is doing, or null when it is not running. */
    step: String?,
    onMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    chat: String? = null,
    onChat: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            // Solid down to the status pill, then a short fade: the timeline passes under the header, never through its words.
            .drawBehind {
                val solid = (size.height - HeaderFade.toPx()).coerceAtLeast(0f)
                drawRect(colors.background, size = Size(size.width, solid))
                drawRect(Brush.verticalGradient(listOf(colors.background, colors.background.copy(alpha = 0f)), solid, size.height),
                    Offset(0f, solid), Size(size.width, size.height - solid))
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = HeaderFade),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The header already sits on solid background, so there is nothing behind it worth blurring.
        Box(Modifier.widthIn(max = 608.dp).fillMaxWidth().frosted(hazeState, HeaderGlass, sheet = true, blur = false), contentAlignment = Alignment.Center) {
            Box(
                Modifier.align(Alignment.CenterStart).size(HeaderButton).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack ?: onMenu),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (onBack == null) Icons.Default.Menu else Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (onBack == null) "Open menu" else "Back",
                    tint = colors.onSurface,
                )
            }
            Box(Modifier.size(HeaderAvatar), contentAlignment = Alignment.Center) { NodAvatar(state) }
            Box(
                Modifier.align(Alignment.CenterEnd).size(HeaderButton).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .semantics { contentDescription = "Open Settings" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(36.dp)
                        .background(colors.secondaryContainer, nodShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Person, null, tint = colors.onSecondaryContainer)
                }
            }
        }

        AnimatedVisibility(
            visible = step != null || chat != null,
            enter = expandVertically(animationSpec = motion.defaultSpatialSpec()) +
                fadeIn(animationSpec = motion.fastEffectsSpec()),
            exit = shrinkVertically(animationSpec = motion.defaultSpatialSpec()) +
                fadeOut(animationSpec = motion.fastEffectsSpec()),
        ) {
            // Hold the last words while the pill leaves.
            val shown = remember { mutableStateOf(step) }.apply { if (step != null || chat != null) value = step }.value
            val named = remember { mutableStateOf(chat) }.apply { if (step != null || chat != null) value = chat }.value
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainer)
                    .then(if (named != null) Modifier.minimumInteractiveComponentSize()
                        .clickable(role = Role.Button, onClickLabel = "Switch chat", onClick = onChat) else Modifier)
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (shown != null) BouncingDots(colors.primary)
                Text(
                    text = listOfNotNull(named, shown).joinToString(" · "),
                    color = colors.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val HeaderFade = 18.dp
private val HeaderButton = 54.dp
private val HeaderAvatar = 70.dp

/** The header's three circles as one shape. Symmetric, so it reads the same right to left. */
private object HeaderGlass : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val button = with(density) { HeaderButton.toPx() }
        val avatar = with(density) { HeaderAvatar.toPx() }
        fun circle(x: Float, diameter: Float) = Rect(Offset(x, (size.height - diameter) / 2), Size(diameter, diameter))
        return Outline.Generic(Path().apply {
            addOval(circle(0f, button))
            addOval(circle((size.width - avatar) / 2, avatar))
            addOval(circle(size.width - button, button))
        })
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
