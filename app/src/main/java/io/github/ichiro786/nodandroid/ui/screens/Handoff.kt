package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import java.io.DataInputStream
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

@Composable
internal fun HandoffViewer(turn: String, repository: NodRepository, close: () -> Unit) {
    val api = repository.remote ?: return
    if (!wireUuid.matches(turn)) return
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { close() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize()) {
            BrowserView(api, turn, close, repository::refresh)
        }
    }
}

@Composable
private fun BrowserView(api: NodApi, turn: String, close: () -> Unit, refresh: () -> Unit) {
    val scope = rememberCoroutineScope()
    val action = rememberWorkAction()
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var site by remember { mutableStateOf<String?>(null) }
    var login by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    val request = remember(turn) { buildJsonObject { put("turnId", turn) } }
    val savable = login
    if (savable != null) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text("Save the login for $savable?", style = MaterialTheme.typography.headlineSmall)
            Text("Nod kept it temporarily on your computer. Only the vault will receive it.")
            WorkError(action.error)
            BiometricButton("Save login", !action.busy) {
                action.perform("Couldn’t save this login.") {
                    api.request("browser-handoff/save-login", request)
                    close()
                }
            }
            TextButton(close) { Text("No thanks") }
        }
        return
    }
    DisposableEffect(attempt) {
        val view = UUID.randomUUID().toString()
        val call = api.handoffCall("turnId=$turn&view=$view")
        val job = scope.launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    check(response.isSuccessful)
                    val input = DataInputStream(checkNotNull(response.body).byteStream())
                    while (isActive) {
                        val bytes = input.nextBrowserImage()
                        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                        require(size.outWidth > 0 && size.outHeight > 0 && size.outWidth.toLong() * size.outHeight <= 8_388_608)
                        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                        val ack = api.request("browser-handoff/frame-ack", buildJsonObject {
                            put("turnId", turn)
                            put("view", view)
                        })
                        val origin = wire.decodeFromString<JsonObject>(ack).text("origin")
                        withContext(Dispatchers.Main) {
                            frame = bitmap
                            if (site != origin) typed = ""
                            site = origin
                            withFrameNanos { }
                        }
                    }
                }
            } catch (_: Exception) {
                ensureActive()
                withContext(Dispatchers.Main) { failed = true; frame = null; site = null }
            }
        }
        onDispose { job.cancel(); call.cancel() }
    }
    fun send(inputs: JsonArray) {
        action.perform("Input could not be confirmed. Check the page before retrying.") {
            api.request("browser-handoff", buildJsonObject { put("turnId", turn); put("inputs", inputs) })
        }
    }
    val image = frame
    val ready = image != null && !action.busy
    var zoom by remember(site, attempt) { mutableFloatStateOf(1f) }
    var pan by remember(site, attempt) { mutableStateOf(Offset.Zero) }
    Column(Modifier.safeDrawingPadding().imePadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(site ?: "Nod browser", style = MaterialTheme.typography.titleMedium, maxLines = 2)
        Row {
            for (nav in listOf("back", "reload")) TextButton({
                action.perform("Navigation failed.") {
                    api.request("browser-handoff/navigate", buildJsonObject { put("turnId", turn); put("action", nav) })
                }
            }, enabled = ready) { Text(nav.replaceFirstChar { it.uppercase() }) }
            if (zoom > 1f) TextButton({ zoom = 1f; pan = Offset.Zero }) { Text("Fit") }
            TextButton(close) { Text("Close") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
            if (failed) OutlinedButton({ failed = false; attempt++ }) { Text("View unavailable · Retry") }
            else if (image == null) WorkLoading()
            else Image(image.asImageBitmap(), "Remote browser", Modifier
                .aspectRatio(image.width.toFloat() / image.height)
                .pointerInput(site, attempt) {
                    // Pinch is local. v0.11.2 has wheel and mouse inputs but no zoom event.
                    detectTransformGestures { center, shift, factor, _ ->
                        val next = (zoom * factor).coerceIn(1f, 5f)
                        val focus = center - Offset(size.width / 2f, size.height / 2f)
                        val target = focus + (pan - focus) * (next / zoom) + shift
                        val dx = size.width * (next - 1) / 2
                        val dy = size.height * (next - 1) / 2
                        pan = Offset(target.x.coerceIn(-dx, dx), target.y.coerceIn(-dy, dy))
                        zoom = next
                    }
                }
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }
                .pointerInput(ready, zoom > 1f) {
                    if (zoom > 1f) return@pointerInput
                    var delta = 0f
                    detectVerticalDragGestures(onDragStart = { delta = 0f }, onDragEnd = {
                        if (ready && delta.toInt() != 0) send(buildJsonArray {
                            addJsonObject { put("type", "wheel"); put("deltaX", 0); put("deltaY", -delta.toInt()) }
                        })
                    }) { _, dy -> delta += dy }
                }
                .pointerInput(ready) {
                    detectTapGestures { point ->
                        if (ready) send(browserTap((point.x / size.width).coerceIn(0f, 1f), (point.y / size.height).coerceIn(0f, 1f)))
                    }
                })
        }
        WorkError(action.error)
        ConnectionSecret(typed, { if (api.pair.safeInput(it)) typed = it }, "Type into focused browser field", ready)
        Row {
            TextButton({
                val value = typed
                typed = ""
                send(buildJsonArray { addJsonObject { put("type", "text"); put("text", value) } })
            }, enabled = ready && typed.isNotEmpty() && site?.startsWith("https://") == true) { Text("Type") }
            for (key in listOf("Tab", "Backspace", "Enter")) TextButton({
                send(buildJsonArray { addJsonObject { put("type", "key"); put("key", key) } })
            }, enabled = ready) { Text(key) }
        }
        Button({
            action.perform("Check whether the handoff is still active.") {
                val result = wire.decodeFromString<JsonObject>(api.request("browser-handoff/done", request))
                login = (result["savableLogin"] as? JsonObject)?.text("host")
                if (login == null) close()
                refresh()
            }
        }, enabled = !action.busy) { Text("Hand back") }
    }
}
