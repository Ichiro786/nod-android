package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Separate handles leave ordinary scrolling, tapping and long-press peek alone on the rail.
 * Keep layout slots stationary during the drag, including when the viewport scrolls under it.
 * Only a successful drop writes the complete order. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BotOrderPane(
    bots: List<DrawerChat>, reorder: (List<String>) -> Unit, open: (String?) -> Unit,
    manage: () -> Unit, done: () -> Unit,
) {
    val ids = bots.map { checkNotNull(it.id) }
    val scroll = rememberScrollState()
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val row = with(LocalDensity.current) { 72.dp * fontScale.coerceAtLeast(1f) }
    val stride = with(LocalDensity.current) { row.roundToPx().toFloat() }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    var source by remember(ids) { mutableIntStateOf(-1) }
    var startScroll by remember { mutableIntStateOf(0) }
    var dy by remember { mutableFloatStateOf(0f) }
    fun offset() = dy + (scroll.value - startScroll)
    val target by remember(ids, stride) { derivedStateOf {
        if (source < 0) -1 else (source + (offset() / stride).roundToInt()).coerceIn(ids.indices)
    } }
    LaunchedEffect(target) {
        if (target >= 0) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }
    LaunchedEffect(source, stride) {
        if (source < 0) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (source >= 0) {
            val now = withFrameNanos { it }
            val center = (source + .5f) * stride + dy - startScroll
            val edge = when {
                center < stride -> center - stride
                center > scroll.viewportSize - stride -> center - scroll.viewportSize + stride
                else -> 0f
            }
            if (edge != 0f) scroll.scrollBy(edge.coerceIn(-stride, stride) * 8 * ((now - last) / 1e9f).coerceAtMost(.04f))
            last = now
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Bots · "+bots.size, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        TextButton(manage) { Text("Manage") }
        FilledTonalButton(done) { Text("Done") }
    }
    Text("Drag to change the order. Swipe up on the chat avatar to switch bots.",
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).verticalScroll(scroll)) {
        bots.forEachIndexed { index, chat -> key(chat.id) {
            val dragging = source == index
            val shift = when {
                source < 0 -> 0f
                index > source && index <= target -> -stride
                index < source && index >= target -> stride
                else -> 0f
            }
            // Keep the release point in content coordinates while the keyed row changes slots.
            var landing by remember(stride) { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
            val drop = landing
            LaunchedEffect(drop, index) {
                if (drop != null) {
                    drop.animateTo(index * stride, spring)
                    landing = null
                }
            }
            fun release(commit: Boolean) {
                if (source != index) return
                val result = if (commit) ids.moved(index, target) else ids
                landing = Animatable(index * stride + offset())
                source = -1
                if (result != ids) reorder(result)
            }
            val slide by key(index) {
                animateFloatAsState(shift, spring, label = "Make space")
            }
            Row(Modifier.fillMaxWidth().height(row).zIndex(if (dragging) 2f else if (drop != null) 1f else 0f).graphicsLayer {
                translationY = when {
                    dragging -> offset()
                    drop != null -> drop.value - index * stride
                    else -> slide
                }
            }.padding(vertical = 2.dp).clip(MaterialTheme.shapes.large)
                .background(if (dragging) colors.secondaryContainer else colors.surfaceContainerHigh)
                .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).fillMaxHeight().clickable { open(chat.id) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotAvatar(chat.id, chat.initial, 44.dp, chat.status)
                    Column {
                        Text(chat.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(chat.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (ids.size > 1) Box(Modifier.size(56.dp).semantics {
                    contentDescription = "Reorder "+chat.name
                    stateDescription = "Position "+(index + 1)+" of "+ids.size
                    customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction("Move up") { reorder(ids.moved(index, index - 1)); true })
                        if (index < ids.lastIndex) add(CustomAccessibilityAction("Move down") { reorder(ids.moved(index, index + 1)); true })
                    }
                }.pointerInput(ids, stride) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            startScroll = scroll.value
                            dy = landing?.let { it.value - index * stride } ?: 0f
                            landing = null
                            source = index
                        },
                        onDragCancel = { release(commit = false) },
                        onDragEnd = { release(commit = true) },
                    ) { change, delta -> change.consume(); dy += delta }
                }, contentAlignment = Alignment.Center) { Icon(Icons.Default.Menu, null, tint = colors.onSurfaceVariant) }
            }
        } }
    }
}
