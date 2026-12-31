package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp

internal val HeaderMark = 50.dp
internal val SheetAvatar = 56.dp

/** The 70dp hit target is the panel origin, not the visible mark. */
internal fun markScale(progress: Float): Float {
    val start = HeaderMark / SheetAvatar
    return start + (1f - start) * progress.coerceIn(0f, 1f)
}

internal fun sheetPreview(back: Float) = 1f - .3f * back.coerceIn(0f, 1f)

/** The sheet that grows out of the header's avatar. One value drives opening, closing and the back swipe. */
@Stable
internal class AgentSheetState {
    /** Track header re-placement during rotation and split-screen resize. */
    var origin by mutableStateOf(Rect.Zero)
    val clock = NodAvatarClock()
    val flight = CallFlight()
    val progress = Animatable(0f)
    var visible by mutableStateOf(false)
        private set
    var closing by mutableStateOf(false)
        private set
    /** The tab to open on. */
    var tab by mutableStateOf(AgentTab.Activity)
        private set

    fun show(tab: AgentTab = AgentTab.Activity) {
        this.tab = tab
        closing = false
        visible = true
    }

    fun close() { if (visible) closing = true }

    fun gone() {
        if (!closing) return // Reopened before the last close frame was delivered.
        visible = false
        closing = false
    }
}

internal enum class AgentTab { Activity, Browser, Work }

/** Lets a card in the chat open the sheet the header owns. */
internal val LocalAgentSheet = androidx.compose.runtime.staticCompositionLocalOf<AgentSheetState?> { null }

@Composable
internal fun rememberAgentSheetState() = remember { AgentSheetState() }

/** The sheet's outline at [progress], between the avatar's circle and the full panel. Overshoot moves edges, never past nothing. */
internal fun morphRect(from: Rect, to: Rect, progress: Float): Rect {
    fun mix(a: Float, b: Float) = a + (b - a) * progress.coerceAtLeast(0f)
    val left = mix(from.left, to.left)
    val top = mix(from.top, to.top)
    return Rect(left, top, maxOf(left, mix(from.right, to.right)), maxOf(top, mix(from.bottom, to.bottom)))
}

internal fun morphCenter(from: Offset, to: Offset, progress: Float) = from + (to - from) * progress
