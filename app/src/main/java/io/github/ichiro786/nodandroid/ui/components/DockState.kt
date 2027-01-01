package io.github.ichiro786.nodandroid.ui.components

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal const val IdleRevealMs = 1500L
internal val LocalDock = staticCompositionLocalOf<DockState> { error("Missing chat dock") }

@Stable
internal class DockState(
    private val scope: CoroutineScope,
    private val bars: PaddingValues,
    private val keyboard: PaddingValues,
) {
    val safe get() = bars.calculateBottomPadding()
    val ime get() = keyboard.calculateBottomPadding()
    val reservation = object : PaddingValues by bars {
        override fun calculateBottomPadding() = Dock.barReserved(safe, ime)
    }
    val navPadding = object : PaddingValues by bars {
        override fun calculateBottomPadding() = Dock.navBottom(safe)
    }
    private val reduced get() = scope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    var position by mutableFloatStateOf(0f)
        private set
    private var opacityLoss by mutableFloatStateOf(0f)
    val slide get() = if (reduced) 0f else position
    val fade get() = Dock.fade(if (reduced) opacityLoss else position, ime)
    val interactive get() = position <= .5f && ime.value == 0f
    var navFocus by mutableStateOf(false)
    var policy by mutableStateOf(DockPolicy.Tracking)
        private set
    var sheet by mutableStateOf(false)
    var modelSheet by mutableStateOf(false)
    val tracking get() = policy == DockPolicy.Tracking && !sheet && !modelSheet
    private var motion: Job? = null
    private var model = DockModel()
    private var moved = false

    fun freeze() {
        motion?.cancel()
        moved = false
    }

    fun configure(next: DockPolicy) {
        policy = next
        when (next) {
            DockPolicy.Shown -> reveal()
            DockPolicy.Frozen -> freeze()
            DockPolicy.Tracking -> Unit
        }
    }

    fun begin() {
        if (!tracking) return
        motion?.cancel()
        moved = false
        model = DockModel(position)
    }

    fun scroll(dy: Float, distance: Float) {
        if (!tracking || dy == 0f) return
        if (!moved) begin()
        moved = true
        model = model.scroll(dy, distance, Dock.travel(safe).value)
        if (!reduced) position = model.hide
    }

    fun release(velocity: Float, distance: Float) {
        if (!tracking || !moved) return
        moved = false
        val travel = Dock.travel(safe).value
        val target = model.settle(velocity, distance, travel)
        move(target, velocity / travel)
    }

    fun reveal() {
        if (!tracking && policy != DockPolicy.Shown) return
        moved = false
        move(0f, 0f)
    }

    private fun move(target: Float, velocity: Float) {
        motion?.cancel()
        if (reduced) {
            position = target
            if (opacityLoss == target) return
            // MotionDurationScale is zero here. Keep just the short opacity transition.
            motion = scope.launch {
                val from = opacityLoss
                val start = withFrameNanos { it }
                do {
                    val fraction = withFrameNanos { (it - start) / 150_000_000f }.coerceIn(0f, 1f)
                    opacityLoss = from + (target - from) * fraction
                } while (fraction < 1f)
            }
        } else if (position != target) {
            motion = scope.launch {
                animate(position, target, velocity, spring(dampingRatio = .9f, stiffness = 600f)) { value, _ ->
                    position = value.coerceIn(0f, 1f)
                }
            }
        }
    }
}

@Composable
internal fun rememberDock(bars: PaddingValues, keyboard: PaddingValues, chat: Boolean, overlay: Boolean): DockState {
    val scope = rememberCoroutineScope()
    val dock = remember(scope, LocalDensity.current) { DockState(scope, bars, keyboard) }
    val accessibility = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var exploration by remember(accessibility) { mutableStateOf(accessibility?.isTouchExplorationEnabled == true) }
    DisposableEffect(accessibility) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploration = it }
        accessibility?.addTouchExplorationStateChangeListener(listener)
        onDispose { accessibility?.removeTouchExplorationStateChangeListener(listener) }
    }
    val policy = dockPolicy(chat, exploration, dock.navFocus, overlay)
    LaunchedEffect(dock, policy, dock.sheet, dock.modelSheet) {
        dock.configure(policy)
        if (policy == DockPolicy.Tracking && !dock.tracking) dock.freeze()
    }
    return dock
}

/** Only placement follows the finger. The reversed timeline's measured anchor never moves. */
internal fun Modifier.followDock(dock: DockState) = offset {
    val reserved = dock.reservation.calculateBottomPadding()
    IntOffset(0, reserved.roundToPx() - Dock.barDrawn(dock.safe, dock.ime, dock.position).roundToPx())
}

@Composable
internal fun rememberDockScroll(dock: DockState, list: LazyListState, sheet: Boolean): Modifier {
    val density = LocalDensity.current.density
    var down by remember { mutableStateOf(false) }
    DisposableEffect(dock, sheet) {
        dock.sheet = sheet
        onDispose { dock.sheet = false }
    }
    LaunchedEffect(dock, list) {
        dock.reveal()
        snapshotFlow { dock.tracking && !down && !list.isScrollInProgress }.collectLatest { idle ->
            if (idle) {
                delay(IdleRevealMs)
                dock.reveal()
            }
        }
    }
    val connection = remember(dock, list, density) {
        object : NestedScrollConnection {
            var velocity = 0f
            fun distance() = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset / density else Float.POSITIVE_INFINITY
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                dock.scroll(consumed.y / density, distance())
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                velocity = available.y / density
                return Velocity.Zero
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                dock.release(velocity, distance())
                return Velocity.Zero
            }
        }
    }
    return Modifier.nestedScroll(connection).pointerInput(dock) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            down = true
            dock.begin()
            try {
                while (awaitPointerEvent(PointerEventPass.Final).changes.any { it.pressed }) Unit
            } finally { down = false }
        }
    }
}
