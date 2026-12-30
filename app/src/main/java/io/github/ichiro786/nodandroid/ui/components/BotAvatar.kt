package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.NodState

/** Which of the bot looks an id gets. Stable, so a bot keeps its shape and tone everywhere. */
internal fun botLook(id: String, looks: Int): Int = Math.floorMod(id.hashCode(), looks)

/**
 * A chat's face. Nod's own chat (null [id]) is the living avatar held still; each bot keeps one expressive shape and
 * tone with its initial. [status] adds a dot: lists stay static, so nothing here animates.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BotAvatar(id: String?, initial: String, size: Dp, status: ChatStatus = ChatStatus.Idle) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size)) {
        if (id == null) NodAvatar(NodState.Idle, Modifier.fillMaxSize(), animated = false)
        else {
            val shapes = listOf(MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Pentagon,
                MaterialShapes.Cookie6Sided, MaterialShapes.Flower, MaterialShapes.Gem)
            val tones = listOf(colors.tertiaryContainer to colors.onTertiaryContainer,
                colors.secondaryContainer to colors.onSecondaryContainer, colors.primaryContainer to colors.onPrimaryContainer)
            val (fill, ink) = tones[botLook(id, tones.size)]
            Box(Modifier.fillMaxSize().background(fill, shapes[botLook(id, shapes.size)].toShape()), contentAlignment = Alignment.Center) {
                val type = MaterialTheme.typography
                val style = when {
                    size <= 40.dp -> type.labelLarge
                    size <= 48.dp -> type.titleMedium
                    else -> type.headlineSmall
                }
                Text(initial, color = ink, style = style, maxLines = 1)
            }
        }
        if (status != ChatStatus.Idle) {
            val dot = if (size > 48.dp) 16.dp else 12.dp
            Box(Modifier.align(if (id == null) Alignment.BottomEnd else Alignment.TopEnd).size(dot).background(colors.surface, CircleShape).padding(2.dp)
                .background(if (status == ChatStatus.NeedsYou) colors.error else colors.tertiary, CircleShape))
        }
    }
}
