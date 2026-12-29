package io.github.ichiro786.nodandroid.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/** How the NavHost moves between two destinations. What is visible while it does is [DestinationGate]'s decision. */
internal enum class NavMotion { FadeThrough, Forward, Backward, Grow, Fold }

/**
 * Switching tabs fades through. Opening a sub-screen, or going back from one, slides on the shared X axis.
 * Opening a screen from a tapped row ([grows]: Tasks to a task) opens it out of that row, and going back folds it in again.
 * A back swipe is none of these: there the screen follows the finger ([NavTransitions.swipeExit]).
 */
internal fun navMotion(fromTab: Boolean, toTab: Boolean, pop: Boolean, grows: Boolean = false): NavMotion = when {
    toTab && (fromTab || !pop) -> NavMotion.FadeThrough
    pop -> if (grows) NavMotion.Fold else NavMotion.Backward
    grows -> NavMotion.Grow
    else -> NavMotion.Forward
}

// M3 fade-through timing for content that changes inside one surface: the old words are gone before the new ones show.
internal const val FadeOutMillis = 90
internal const val FadeInMillis = 210
private const val FadeThroughScale = 0.92f

private fun fadeInSpec() = tween<Float>(FadeInMillis, delayMillis = FadeOutMillis, easing = LinearOutSlowInEasing)
private fun fadeOutSpec() = tween<Float>(FadeOutMillis, easing = FastOutLinearInEasing)

/** The header changing hands. Its height is not animated: content clearance already moves on its own spring. */
internal fun chromeThrough(): ContentTransform = ContentTransform(fadeIn(fadeInSpec()), fadeOut(fadeOutSpec()), 0f, null)

/**
 * One surface becoming another in place (an approval into its receipt, the composer into its recording bar): the
 * bounds morph on [size], a motion scheme spatial spec, while the content fades through. The old content is gone
 * before the new one starts to show, and both are clipped to the morphing bounds only while it runs.
 */
internal fun morphThrough(size: FiniteAnimationSpec<IntSize>): ContentTransform =
    ContentTransform(fadeIn(fadeInSpec()), fadeOut(fadeOutSpec()), 0f, SizeTransform(clip = true) { _, _ -> size })

/**
 * Where a tappable row was last placed, so a tap can open the next screen out of it. A plain holder, not state:
 * placing (every scroll frame) never recomposes anything.
 */
internal class GrowSpot {
    private var coordinates: LayoutCoordinates? = null

    fun place(placed: LayoutCoordinates) {
        coordinates = placed
    }

    /** The row's bounds on screen, or null when it is not on screen (the caller falls back to sliding). */
    fun origin(): Rect? = coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.takeIf { it.width > 0 && it.height > 0 }
}

/**
 * NavHost transitions: movement only. [slide] is the shared-axis travel in pixels, already negative in right-to-left
 * layouts; the specs come from the motion scheme.
 */
internal class NavTransitions(
    private val slide: Int, private val spatial: FiniteAnimationSpec<IntOffset>, private val scale: FiniteAnimationSpec<Float>,
) {
    fun enter(motion: NavMotion): EnterTransition = when (motion) {
        NavMotion.FadeThrough -> scaleIn(scale, initialScale = FadeThroughScale)
        NavMotion.Grow, NavMotion.Fold -> EnterTransition.None
        NavMotion.Forward -> slideInHorizontally(spatial) { slide }
        NavMotion.Backward -> slideInHorizontally(spatial) { -slide }
    }

    fun exit(motion: NavMotion): ExitTransition = when (motion) {
        NavMotion.FadeThrough, NavMotion.Grow, NavMotion.Fold -> ExitTransition.None
        NavMotion.Forward -> slideOutHorizontally(spatial) { -slide }
        NavMotion.Backward -> slideOutHorizontally(spatial) { slide }
    }

    /** Linear, because the finger is the clock: a swipe across half the screen moves the card half the screen. */
    fun swipeExit(direction: Int): ExitTransition = slideOutHorizontally(tween(SwipeMillis, easing = LinearEasing)) { it * direction }

    fun swipeEnter(direction: Int): EnterTransition = slideInHorizontally(tween(SwipeMillis, easing = LinearEasing)) { -it / 4 * direction }
}

private const val SwipeMillis = 300
