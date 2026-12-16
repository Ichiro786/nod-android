package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape

// ---- Press-morph buttons ----------------------------------------------------------------------------------

/** Corner radius a lone button rests at, and the squarer radius it morphs to while pressed. */
internal val ButtonRest = 28.dp
internal val ButtonPressed = 12.dp
/** The inner corners of a connected group, which stay tight so the buttons read as one control. */
internal val ConnectedInner = 6.dp
/** The gap between buttons in a connected group. */
internal val ConnectedGap = 2.dp

/** A lone button that squares off while pressed (M3 Expressive shape morph). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun pressMorph(): ButtonShapes = ButtonShapes(RoundedCornerShape(ButtonRest), RoundedCornerShape(ButtonPressed))

/**
 * Outer and inner corner radii for a button in a connected group of [count], at rest or [pressed]. The group's
 * outer ends are round, the joins between buttons stay tight, and a pressed button squares its outer end.
 */
internal fun connectedCorners(count: Int, pressed: Boolean): Pair<Dp, Dp> {
    val outer = if (pressed) ButtonPressed else ButtonRest
    return if (count <= 1) outer to outer else outer to ConnectedInner
}

/** Shapes for button [index] of [count] in a connected group (M3 Expressive connected button group). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun connectedShapes(index: Int, count: Int): ButtonShapes {
    fun shape(pressed: Boolean): RoundedCornerShape {
        val (outer, inner) = connectedCorners(count, pressed)
        return when {
            count <= 1 -> RoundedCornerShape(outer)
            index == 0 -> RoundedCornerShape(outer, inner, inner, outer)
            index == count - 1 -> RoundedCornerShape(inner, outer, outer, inner)
            else -> RoundedCornerShape(inner)
        }
    }
    return ButtonShapes(shape(false), shape(true))
}

// ---- Notice --------------------------------------------------------------------------------------------------

internal enum class NoticeTone { Info, Error }

/**
 * A chat notice: an icon for why it's shown, a short [title], an optional [reason] and an optional action. Info
 * notices (computer-only, unsupported, payment) use the secondary container; errors use the error container.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Notice(
    title: String,
    reason: String? = null,
    icon: ImageVector = NodIcons.Monitor,
    tone: NoticeTone = NoticeTone.Info,
    action: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        NoticeTone.Info -> colors.secondaryContainer to colors.onSecondaryContainer
        NoticeTone.Error -> colors.errorContainer to colors.onErrorContainer
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = container, contentColor = content) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(40.dp).background(content.copy(alpha = .12f), MaterialShapes.Sunny.toShape()),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    reason?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                if (action != null && onAction != null) {
                    Button(
                        onClick = onAction, shapes = pressMorph(), modifier = Modifier.padding(top = 6.dp),
                        enabled = actionEnabled,
                        colors = if (tone == NoticeTone.Error)
                            ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                        else ButtonDefaults.buttonColors(),
                    ) { Text(action) }
                }
            }
        }
    }
}

// ---- Loading -------------------------------------------------------------------------------------------------

/**
 * First load of a screen or group: the M3 Expressive loading indicator over [rows] skeleton rows shaped like the
 * list rows they stand in for. Shown only while nothing has loaded yet; actions in progress keep a linear bar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoadingRows(modifier: Modifier = Modifier, rows: Int = 3) {
    val colors = MaterialTheme.colorScheme
    val pulse by rememberInfiniteTransition(label = "Skeleton").animateFloat(
        initialValue = .55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "Skeleton pulse",
    )
    val bone = colors.onSurface.copy(alpha = .08f)
    Column(
        modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = "Loading" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LoadingIndicator(Modifier.align(Alignment.CenterHorizontally).size(48.dp), color = colors.primary)
        repeat(rows) { row ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp)
                    .graphicsLayer { alpha = pulse },
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(24.dp).background(bone, CircleShape))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Bone(bone, if (row % 2 == 0) .5f else .38f, 14.dp)
                    Bone(bone, if (row % 2 == 0) .82f else .7f, 10.dp)
                }
            }
        }
    }
}

@Composable
private fun Bone(color: Color, fraction: Float, height: Dp) {
    Box(Modifier.fillMaxWidth(fraction).height(height).background(color, RoundedCornerShape(height / 2)))
}

// ---- Empty states --------------------------------------------------------------------------------------------

/** A list with nothing in it: a Flower-shaped mark with [icon] above one line of [text]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EmptyState(text: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 16.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(72.dp).background(colors.secondaryContainer, MaterialShapes.Flower.toShape()),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(28.dp), tint = colors.onSecondaryContainer)
        }
        Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center)
    }
}

// ---- Sheets --------------------------------------------------------------------------------------------------

/** Horizontal inset every sheet's content shares, so titles and fields line up from sheet to sheet. */
internal val SheetInset = 20.dp

/**
 * Nod's one bottom-sheet container: the same shape, colour and drag handle everywhere. [content] runs in the
 * sheet's own column, so callers can still weight a child (a model picker) against the sheet's height.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NodSheet(
    close: () -> Unit, secure: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
        shape = NodSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        content = content)
}

/** Every sheet's title: one size (headlineSmall), marked as a heading. */
@Composable
internal fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
}
