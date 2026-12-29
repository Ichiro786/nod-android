package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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

private const val InputBatch = 32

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
    // One request at a time, in order. What piles up meanwhile goes together, so a drag stays a drag. Nothing is ever sent twice.
    val pending = remember { ArrayList<JsonObject>() }
    var sending by remember { mutableStateOf(false) }
    var inputError by remember { mutableStateOf<String?>(null) }
    fun send(inputs: List<JsonObject>) {
        pending += inputs
        if (sending) return
        sending = true
        inputError = null
        scope.launch {
            try {
                while (pending.isNotEmpty()) {
                    val batch = foldInputs(pending).take(InputBatch)
                    val rest = foldInputs(pending).drop(InputBatch)
                    pending.clear()
                    pending += rest
                    api.request("browser-handoff", buildJsonObject { put("turnId", turn); put("inputs", JsonArray(batch)) })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending.clear()
                inputError = "Input could not be confirmed. Check the page before retrying."
            } finally {
                sending = false
            }
        }
    }
    LaunchedEffect(failed) { if (failed) pending.clear() }
    val image = frame
    val ready = image != null && !action.busy
    Column(Modifier.safeDrawingPadding().imePadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ControlCue(if (image != null) BrowserControl.Owner else BrowserControl.Offered)
        Text(site ?: "Nod browser", style = MaterialTheme.typography.titleMedium, maxLines = 2)
        Row {
            for (nav in listOf("back", "reload")) TextButton({
                action.perform("Navigation failed.") {
                    api.request("browser-handoff/navigate", buildJsonObject { put("turnId", turn); put("action", nav) })
                }
            }, enabled = ready) { Text(nav.replaceFirstChar { it.uppercase() }) }
            TextButton(close) { Text("Close view") }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (failed) OutlinedButton({ failed = false; attempt++ }) { Text("View unavailable · Retry") }
            else if (image == null) WorkLoading()
            else Image(image.asImageBitmap(), "Remote browser", Modifier
                .aspectRatio(image.width.toFloat() / image.height)
                .pointerInput(ready) {
                    // The page follows the finger: remote pixels per screen pixel, with the fraction carried over.
                    var delta = 0f
                    detectVerticalDragGestures(onDragStart = { delta = 0f }) { change, dy ->
                        change.consume()
                        delta -= dy * image.height / size.height
                        val whole = delta.toInt()
                        if (ready && whole != 0) {
                            delta -= whole
                            send(listOf(browserWheel(0, whole)))
                        }
                    }
                }
                .pointerInput(ready) {
                    detectTapGestures { point ->
                        if (ready) {
                            val x = (point.x / size.width).coerceIn(0f, 1f)
                            val y = (point.y / size.height).coerceIn(0f, 1f)
                            send(listOf(browserMouse("down", x, y), browserMouse("up", x, y)))
                        }
                    }
                })
        }
        WorkError(inputError ?: action.error)
        ConnectionSecret(typed, { if (api.pair.safeInput(it)) typed = it }, "Type into focused browser field", ready)
        Row {
            TextButton({
                val value = typed
                typed = ""
                send(listOf(browserText(value)))
            }, enabled = ready && typed.isNotEmpty() && site?.startsWith("https://") == true) { Text("Type") }
            for (key in listOf("Tab", "Backspace", "Enter")) TextButton({
                send(listOf(browserKey(key)))
            }, enabled = ready) { Text(key) }
        }
        Button({
            action.perform("Check whether the handoff is still active.") {
                val result = wire.decodeFromString<JsonObject>(api.request("browser-handoff/done", request))
                login = (result["savableLogin"] as? JsonObject)?.text("host")
                if (login == null) close()
                refresh()
            }
        }, enabled = !action.busy && !sending) { Text("Hand back to Nod") }
    }
}
