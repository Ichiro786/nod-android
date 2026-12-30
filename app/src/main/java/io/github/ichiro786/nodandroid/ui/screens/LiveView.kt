@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

private const val LookEveryMs = 4_000L

/**
 * What Nod's browser shows while it works on [task], refreshed while the screen is in view. Null when nothing can be
 * shown truthfully: no browser, another task's page, or a page with a sign-in on it.
 */
@Composable
internal fun liveView(task: Task?, home: Home, work: WorkRepository): Bitmap? {
    var frame by remember(work, task?.id) { mutableStateOf<Bitmap?>(null) }
    val current by rememberUpdatedState(home)
    val owner = LocalLifecycleOwner.current
    val watching = task?.status == "working" && home.online
    LaunchedEffect(work, task?.id, watching) {
        if (!watching || task == null) { frame = null; return@LaunchedEffect }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    val request = current.messages.firstOrNull { it.id == task.messageId }?.text
                    val browser = work.browser()
                    frame = when {
                        browser == null -> null
                        browser.hasControlV1Capability -> {
                            val control = browser.validatedControlV1()
                            if (control?.taskId != task.id || control.privacy != BrowserPrivacy.Visible || control.origin == null) null
                            else (work.browserLook() as? BrowserLook.Page)?.takeIf { it.live && browser.acceptsPage(it) }?.image
                        }
                        browser.shows(task, current.tasks, request) -> work.browserScreen()
                        else -> null
                    }
                } catch (_: Exception) {
                    ensureActive()
                    frame = null
                }
                delay(LookEveryMs)
            }
        }
    }
    return frame
}

@Composable
internal fun LiveViewCard(frame: Bitmap, site: String?) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Surface({ open = true }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHighest) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).background(colors.error, CircleShape))
                Text("Live view", style = MaterialTheme.typography.titleSmall)
                Box(Modifier.weight(1f)) { site?.let { Caption(it) } }
                Text("Open", color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
            Crossfade(frame, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Live view") {
                Image(it.asImageBitmap(), "What Nod’s browser shows", Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(MaterialTheme.shapes.large),
                    contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            }
        }
    }
    if (open) WorkSheet("Live view", { open = false }, secure = true) {
        var scale by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            site?.let { Caption(it) }
            Image(frame.asImageBitmap(), "What Nod’s browser shows", Modifier.fillMaxWidth().aspectRatio(frame.width.toFloat() / frame.height).clip(MaterialTheme.shapes.large)
                .pointerInput(Unit) {
                    detectTransformGestures { _, move, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        pan = Offset((pan.x + move.x).coerceIn(-size.width * (scale - 1) / 2, size.width * (scale - 1) / 2),
                            (pan.y + move.y).coerceIn(-size.height * (scale - 1) / 2, size.height * (scale - 1) / 2))
                    }
                }.graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y })
            Text("Watching only. Nod asks when it needs you on this page.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
