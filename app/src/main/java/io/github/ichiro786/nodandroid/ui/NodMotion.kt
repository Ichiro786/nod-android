package io.github.ichiro786.nodandroid.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset

/** How the NavHost moves between two destinations. */
internal enum class NavMotion { FadeThrough, Forward, Backward }

/**
 * Switching tabs fades through, so two screens are never drawn on top of each other.
 * Opening a sub-screen, or going back from one, slides on the shared X axis so predictive Back previews it.
 */
internal fun navMotion(fromTab: Boolean, toTab: Boolean, pop: Boolean): NavMotion = when {
    toTab && (fromTab || !pop) -> NavMotion.FadeThrough
    pop -> NavMotion.Backward
    else -> NavMotion.Forward
}

// M3 fade-through and shared-axis timing: the outgoing screen is gone before the incoming one starts to show.
internal const val FadeOutMillis = 90
internal const val FadeInMillis = 210
private const val FadeThroughScale = 0.92f

private fun fadeInSpec() = tween<Float>(FadeInMillis, delayMillis = FadeOutMillis, easing = LinearOutSlowInEasing)
private fun fadeOutSpec() = tween<Float>(FadeOutMillis, easing = FastOutLinearInEasing)

internal fun fadeThroughEnter(): EnterTransition =
    fadeIn(fadeInSpec()) + scaleIn(fadeInSpec(), initialScale = FadeThroughScale)

internal fun fadeThroughExit(): ExitTransition = fadeOut(fadeOutSpec())

/**
 * NavHost transitions. [slide] is the shared-axis travel in pixels, already negative in right-to-left layouts;
 * [spatial] is a motion scheme spatial spec so the slide settles in about 300 ms and can be seeked by Back.
 */
internal class NavTransitions(private val slide: Int, private val spatial: FiniteAnimationSpec<IntOffset>) {
    fun enter(motion: NavMotion): EnterTransition = when (motion) {
        NavMotion.FadeThrough -> fadeThroughEnter()
        NavMotion.Forward -> slideInHorizontally(spatial) { slide } + fadeIn(fadeInSpec())
        NavMotion.Backward -> slideInHorizontally(spatial) { -slide } + fadeIn(fadeInSpec())
    }

    fun exit(motion: NavMotion): ExitTransition = when (motion) {
        NavMotion.FadeThrough -> fadeThroughExit()
        NavMotion.Forward -> slideOutHorizontally(spatial) { -slide } + fadeOut(fadeOutSpec())
        NavMotion.Backward -> slideOutHorizontally(spatial) { slide } + fadeOut(fadeOutSpec())
    }
}
