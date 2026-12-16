package io.github.ichiro786.nodandroid.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/** How the NavHost moves between two destinations. */
internal enum class NavMotion { FadeThrough, Forward, Backward, Grow }

/**
 * Switching tabs fades through, so two screens are never drawn on top of each other.
 * Opening a sub-screen, or going back from one, slides on the shared X axis so predictive Back previews it.
 * Opening a screen from a tapped row ([grows]: Tasks to a task) fades through while growing out of that row;
 * going back still slides, so predictive Back is unchanged.
 */
internal fun navMotion(fromTab: Boolean, toTab: Boolean, pop: Boolean, grows: Boolean = false): NavMotion = when {
    toTab && (fromTab || !pop) -> NavMotion.FadeThrough
    pop -> NavMotion.Backward
    grows -> NavMotion.Grow
    else -> NavMotion.Forward
}

// M3 fade-through and shared-axis timing: the outgoing screen is gone before the incoming one starts to show.
internal const val FadeOutMillis = 90
internal const val FadeInMillis = 210
private const val FadeThroughScale = 0.92f
/** Starting scale of a screen growing out of a row: smaller than fade-through, so the row it came from reads. */
internal const val GrowScale = 0.85f

private fun fadeInSpec() = tween<Float>(FadeInMillis, delayMillis = FadeOutMillis, easing = LinearOutSlowInEasing)
private fun fadeOutSpec() = tween<Float>(FadeOutMillis, easing = FastOutLinearInEasing)

/** Growing in when the old content is already gone (a key swap), so there is nothing to wait out. */
internal fun growInSpec() = tween<Float>(FadeInMillis, easing = LinearOutSlowInEasing)

internal fun fadeThroughEnter(): EnterTransition =
    fadeIn(fadeInSpec()) + scaleIn(fadeInSpec(), initialScale = FadeThroughScale)

internal fun fadeThroughExit(): ExitTransition = fadeOut(fadeOutSpec())

/**
 * Container transform, approximated: fade-through timing, scaling up from [origin] (the tapped row's centre).
 * The outgoing screen is gone before this one shows, so the two never overlap.
 */
internal fun growThroughEnter(origin: TransformOrigin): EnterTransition =
    fadeIn(fadeInSpec()) + scaleIn(fadeInSpec(), initialScale = GrowScale, transformOrigin = origin)

/**
 * One surface becoming another in place (an approval into its receipt, the composer into its recording bar): the
 * bounds morph on [size], a motion scheme spatial spec, while the content fades through. The old content is gone
 * before the new one starts to show, and both are clipped to the morphing bounds only while it runs.
 */
internal fun morphThrough(size: FiniteAnimationSpec<IntSize>): ContentTransform =
    ContentTransform(fadeIn(fadeInSpec()), fadeThroughExit(), 0f, SizeTransform(clip = true) { _, _ -> size })

/**
 * Where a screen grows from: [center] of the tapped row as a fraction of the [root] it is drawn in. Clamped, and
 * the middle of the screen if the root has no size yet.
 */
internal fun growOrigin(center: Offset, root: IntSize): TransformOrigin {
    if (root.width <= 0 || root.height <= 0) return TransformOrigin.Center
    return TransformOrigin((center.x / root.width).coerceIn(0f, 1f), (center.y / root.height).coerceIn(0f, 1f))
}

/**
 * Where a tappable row was last placed, so a tap can grow the next screen out of it. A plain holder, not state:
 * placing (every scroll frame) never recomposes anything.
 */
internal class GrowSpot {
    private var coordinates: LayoutCoordinates? = null

    fun place(placed: LayoutCoordinates) {
        coordinates = placed
    }

    /** The row's centre as a [TransformOrigin], or null when it is not on screen (the caller falls back). */
    fun origin(): TransformOrigin? {
        val placed = coordinates?.takeIf { it.isAttached } ?: return null
        return growOrigin(placed.boundsInRoot().center, placed.findRootCoordinates().size)
    }
}

/**
 * NavHost transitions. [slide] is the shared-axis travel in pixels, already negative in right-to-left layouts;
 * [spatial] is a motion scheme spatial spec so the slide settles in about 300 ms and can be seeked by Back.
 */
internal class NavTransitions(private val slide: Int, private val spatial: FiniteAnimationSpec<IntOffset>) {
    fun enter(motion: NavMotion, origin: TransformOrigin = TransformOrigin.Center): EnterTransition = when (motion) {
        NavMotion.FadeThrough -> fadeThroughEnter()
        NavMotion.Grow -> growThroughEnter(origin)
        NavMotion.Forward -> slideInHorizontally(spatial) { slide } + fadeIn(fadeInSpec())
        NavMotion.Backward -> slideInHorizontally(spatial) { -slide } + fadeIn(fadeInSpec())
    }

    fun exit(motion: NavMotion): ExitTransition = when (motion) {
        NavMotion.FadeThrough, NavMotion.Grow -> fadeThroughExit()
        NavMotion.Forward -> slideOutHorizontally(spatial) { -slide } + fadeOut(fadeOutSpec())
        NavMotion.Backward -> slideOutHorizontally(spatial) { slide } + fadeOut(fadeOutSpec())
    }
}
