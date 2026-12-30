package io.github.ichiro786.nodandroid.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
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
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import io.github.ichiro786.nodandroid.data.NodState
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.pow

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalHazeApi::class)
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
    scrollBlur: HeaderScrollBlur? = null,
    /** Opens what Nod is doing. The sheet grows out of the avatar, which steps aside while the sheet's own is on screen. */
    agent: AgentSheetState? = null,
    browserActive: Boolean = false,
    profile: LocalProfile? = null,
    next: DrawerChat? = null,
    switchChat: (String?) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val animationsEnabled = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
    val blurSupported = scrollBlur != null && animationsEnabled && Build.VERSION.SDK_INT >= 31
    if (scrollBlur != null) {
        DisposableEffect(scrollBlur, blurSupported) {
            scrollBlur.enabled = blurSupported
            if (!blurSupported) scrollBlur.reset()
            onDispose { scrollBlur.reset() }
        }
        if (blurSupported) {
            LaunchedEffect(scrollBlur) { scrollBlur.runDecay() }
        }
    }
    val blurActive by remember(scrollBlur, blurSupported) {
        derivedStateOf { blurSupported && (scrollBlur?.intensity ?: 0f) > HeaderBlurMinAlpha }
    }

    Box(modifier.fillMaxWidth()) {
        // Cheap scroll-linked progressive blur strip positioned strictly across the shade band below the controls.
        // Only mounted while scrolling or decaying back to rest, so idle screens pay zero GPU blur cost.
        if (blurActive && scrollBlur != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minHeight = 0))
                        layout(placeable.width, 0) {
                            placeable.place(0, -HeaderShadeInset.roundToPx())
                        }
                    }
                    .height(HeaderShadeSpan)
                    .hazeEffect(hazeState) {
                        val level = scrollBlur.intensity.coerceIn(0f, 1f)
                        backgroundColor = colors.background
                        tints = listOf(HazeTint(colors.background.copy(alpha = HeaderBlurTintAlpha * level)))
                        fallbackTint = HazeTint(colors.background.copy(alpha = HeaderBlurTintAlpha * level))
                        blurRadius = (HeaderBlurMaxRadiusDp * level).dp
                        noiseFactor = 0f
                        inputScale = HazeInputScale.Fixed(HeaderBlurInputScale)
                        alpha = level
                        progressive = HazeProgressive.verticalGradient(
                            easing = FastOutSlowInEasing,
                            startY = 0f,
                            startIntensity = 1f,
                            endY = Float.POSITIVE_INFINITY,
                            endIntensity = 0f,
                            preferPerformance = true,
                        )
                    },
            )
        }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Solid across the controls, then a long eased scrim that stretches below the measured header
            // without shifting layout or adding an always-on blur pass.
            .drawWithCache {
                val solid = (size.height - HeaderShadeInset.toPx()).coerceAtLeast(0f)
                val end = size.height + HeaderShadeTail.toPx()
                val gradient = Brush.verticalGradient(
                    colorStops = HeaderShadeStops.map { (stop, alpha) ->
                        stop to colors.background.copy(alpha = alpha)
                    }.toTypedArray(),
                    startY = solid,
                    endY = end,
                )
                onDrawBehind {
                    drawRect(colors.background, size = Size(size.width, solid))
                    drawRect(gradient, Offset(0f, solid), Size(size.width, end - solid))
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = HeaderFadePadding),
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
            Box(
                Modifier.size(HeaderAvatar).clip(CircleShape).then(if (agent == null) Modifier else Modifier
                    .onGloballyPositioned { agent.origin = it.boundsInRoot() }
                    .clickable(role = Role.Button, onClickLabel = "See what Nod is doing") { agent.show(if (browserActive) AgentTab.Browser else AgentTab.Activity) }),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.graphicsLayer { alpha = if (agent?.visible == true) 0f else 1f }) {
                    BotSwitch(next, animationsEnabled, switchChat) { movement ->
                        NodAvatar(state, movement, clock = agent?.clock ?: remember { NodAvatarClock() },
                            meter = LocalVoicePose.current.recording)
                    }
                }
            }
            Box(
                Modifier.align(Alignment.CenterEnd).size(HeaderButton).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .semantics { contentDescription = "Open Settings" },
                contentAlignment = Alignment.Center,
            ) {
                if (profile != null && (profile.photo != null || profile.name != null)) {
                    ProfileAvatar(profile, Modifier.size(40.dp))
                } else Box(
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
                if (shown != null) NodDots(colors.primary, dot = 4.5.dp)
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
}

internal val HeaderFadePadding = 18.dp
internal val HeaderShadeInset = 32.dp
internal val HeaderShadeTail = 56.dp
internal val HeaderShadeSpan = HeaderShadeInset + HeaderShadeTail

internal const val HeaderBlurMaxRadiusDp = 5f
internal const val HeaderBlurInputScale = 0.33f
internal const val HeaderBlurTintAlpha = 0.12f
internal const val HeaderBlurMinAlpha = 0.01f
internal const val HeaderBlurHoldMs = 48f
internal const val HeaderBlurDecayHalfLifeMs = 65f

/** Maps per-frame vertical scroll delta in pixels to a smooth [0, 1] softening intensity. */
internal fun scrollDeltaToBlurIntensity(deltaPx: Float, density: Float): Float {
    val dp = abs(deltaPx) / density.coerceAtLeast(1f)
    if (dp < 0.5f) return 0f
    val x = (dp / 18f).coerceIn(0f, 1f)
    return x * (2f - x)
}

/** Maps vertical fling launch velocity (px/s) to a smooth [0, 1] softening intensity. */
internal fun flingVelocityToBlurIntensity(velocityPxPerSec: Float, density: Float): Float {
    val dpPerSec = abs(velocityPxPerSec) / density.coerceAtLeast(1f)
    if (dpPerSec < 80f) return 0f
    val x = ((dpPerSec - 80f) / 1400f).coerceIn(0f, 1f)
    return x * (2f - x)
}

/** Exponential release decay so the blur settles off cleanly without snapping. */
internal fun decayScrollBlur(current: Float, dtMs: Float): Float {
    if (dtMs <= 0f || current <= 0f) return current.coerceAtLeast(0f)
    val next = current * 0.5f.pow(dtMs / HeaderBlurDecayHalfLifeMs)
    return if (next <= HeaderBlurMinAlpha) 0f else next
}

/**
 * Observes nested vertical scroll motion without consuming any delta and drives a cheap,
 * auto-suspending header softening intensity. Idle screens run zero frame callbacks and
 * mount zero Haze blur layers.
 */
@Stable
internal class HeaderScrollBlur {
    var density: Float = 1f
    var enabled: Boolean = false
    var intensity by mutableFloatStateOf(0f)
        private set

    private var receivedScrollSinceLastTick = false
    private var holdMs = 0f
    private val scrollTick = Channel<Unit>(Channel.CONFLATED)

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (enabled && abs(consumed.y) > 0f) {
                recordScrollDelta(consumed.y, density)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (enabled && abs(available.y) > 0f) {
                recordFling(available.y, density)
            }
            return Velocity.Zero
        }
    }

    internal fun recordScrollDelta(deltaPx: Float, density: Float) {
        val target = scrollDeltaToBlurIntensity(deltaPx, density)
        if (target <= 0f) return
        if (target > intensity) {
            intensity += (target - intensity) * 0.55f
        }
        receivedScrollSinceLastTick = true
        scrollTick.trySend(Unit)
    }

    internal fun recordFling(velocityPxPerSec: Float, density: Float) {
        val target = flingVelocityToBlurIntensity(velocityPxPerSec, density)
        if (target <= 0f) return
        if (target > intensity) {
            intensity = target
        }
        receivedScrollSinceLastTick = true
        scrollTick.trySend(Unit)
    }

    internal fun stepDecay(dtMs: Float) {
        if (receivedScrollSinceLastTick) {
            receivedScrollSinceLastTick = false
            holdMs = HeaderBlurHoldMs
        } else if (holdMs > 0f) {
            holdMs = (holdMs - dtMs.coerceAtLeast(0f)).coerceAtLeast(0f)
        } else {
            intensity = decayScrollBlur(intensity, dtMs)
        }
    }

    internal suspend fun runDecay(frameNanos: suspend () -> Long = { withFrameNanos { it } }) {
        for (ignored in scrollTick) {
            var prev = frameNanos()
            while (intensity > HeaderBlurMinAlpha) {
                val now = frameNanos()
                val dtMs = ((now - prev) / 1_000_000f).coerceIn(0f, 64f)
                prev = now
                stepDecay(dtMs)
            }
            intensity = 0f
        }
    }

    internal fun reset() {
        intensity = 0f
        holdMs = 0f
        receivedScrollSinceLastTick = false
    }
}

/** Smooth multi-stop falloff so slow-scrolling content dissolves gradually instead of hitting a sharp edge. */
internal val HeaderShadeStops: List<Pair<Float, Float>> = listOf(
    0.00f to 1.00f,
    0.18f to 0.82f,
    0.36f to 0.48f,
    0.56f to 0.22f,
    0.78f to 0.06f,
    1.00f to 0.00f,
)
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
