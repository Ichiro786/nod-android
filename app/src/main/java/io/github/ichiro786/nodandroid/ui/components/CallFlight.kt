package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.NodState

/** Kept by the header so a departing call panel can hand its last position back. */
@Stable
internal class CallFlight {
    var elapsed by mutableStateOf<Int?>(null)
    var stage by mutableStateOf<Offset?>(null)
    val progress = Animatable(0f)
}

@Composable
internal fun CallTransfer(agent: AgentSheetState, pose: NodState) {
    val flight = agent.flight
    val active = flight.elapsed != null
    val ready = flight.stage != null && !agent.origin.isEmpty
    val motion = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val progress = flight.progress
    LaunchedEffect(active, ready, motion) {
        val target = if (active && ready) 1f else 0f
        if (motion) progress.animateTo(target, spring(1f, 500f)) else progress.snapTo(target)
        if (!active) flight.stage = null
    }
    if (!ready || !motion) return
    var origin by remember { mutableStateOf(Offset.Zero) }
    NodAvatar(pose, Modifier.size(72.dp).onGloballyPositioned { origin = it.positionInRoot() }
        .graphicsLayer {
            val p = progress.value.coerceIn(0f, 1f)
            val target = flight.stage ?: agent.origin.center
            val center = morphCenter(agent.origin.center, target, p) - origin
            translationX = center.x - size.width / 2
            translationY = center.y - size.height / 2
            scaleX = (50f + p * 22f) / 72f
            scaleY = scaleX
            alpha = if (p <= 0f || agent.visible) 0f else ((1f - p) / .15f).coerceIn(0f, 1f)
        }.clearAndSetSemantics { }, clock = agent.clock, drives = false)
}
