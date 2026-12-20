package io.github.ichiro786.nodandroid.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import io.github.ichiro786.nodandroid.data.ChatRow
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.Message

@Composable
internal fun MessageActions(
    message: Message, home: Home, canReply: Boolean, origin: TransformOrigin,
    onDismiss: () -> Unit, onReply: () -> Unit, onReact: (String) -> Unit,
) {
    val mine = message.row == ChatRow.User
    val text = message.menuText()
    val context = LocalContext.current
    val lift = remember { Animatable(0f) }
    var closing by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun close(action: () -> Unit = {}) {
        if (closing == null) closing = action
    }
    LaunchedEffect(closing) {
        val action = closing
        if (action == null) lift.animateTo(1f, spring(.78f, 520f))
        else {
            lift.animateTo(0f, spring(1f, 1100f))
            onDismiss()
            action()
        }
    }
    Dialog(onDismissRequest = { close() }) {
        if (Build.VERSION.SDK_INT >= 31) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            val radius = with(LocalDensity.current) { 12.dp.roundToPx() }
            LaunchedEffect(window, radius) {
                if (window != null) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = radius }
                }
            }
        }
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().graphicsLayer {
            transformOrigin = origin
            alpha = lift.value.coerceIn(0f, 1f)
            scaleX = .82f + .18f * lift.value
            scaleY = scaleX
        }.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (!mine) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                    FlowRow(Modifier.padding(4.dp)) {
                        (listOf("👍", "❤️", "👎") + listOfNotNull(message.reaction)).distinct().forEach { emoji ->
                            FilledTonalIconToggleButton(checked = message.reaction == emoji,
                                onCheckedChange = { close { onReact(emoji) } },
                                enabled = home.canSend && !home.needsYou && "react:${message.id}" !in home.submitting) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
            }
            if (text != null) {
                Surface(shape = MaterialTheme.shapes.large, color = if (mine) colors.primary else colors.surfaceContainerHigh) {
                    Text(text, Modifier.padding(16.dp), maxLines = 8, overflow = TextOverflow.Ellipsis)
                }
            }
            Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                FlowRow(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    if (!mine) TextButton({ close(onReply) }, enabled = canReply) { Text("Reply") }
                    if (text != null) TextButton({
                        val clip = ClipData.newPlainText("Nod message", text)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                        close()
                    }) { Text("Copy") }
                    TextButton({ close() }) { Text("Cancel") }
                }
            }
        }
    }
}
