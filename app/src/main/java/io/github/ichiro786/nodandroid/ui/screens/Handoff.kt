package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ichiro786.nodandroid.data.*
import java.io.DataInputStream
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

@Composable
internal fun HandoffViewer(turn: String, repository: NodRepository, close: () -> Unit) {
    val api = repository.remote ?: return
    val home by repository.home.collectAsStateWithLifecycle()
    if (!wireUuid.matches(turn)) return
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { close() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize()) {
            BrowserView(api, repository.work, home, turn, close, repository::refresh)
        }
    }
}

private const val InputBatch = 32

@Composable
private fun BrowserView(
    api: NodApi,
    work: WorkRepository?,
    home: Home,
    turn: String,
    close: () -> Unit,
    refresh: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val action = rememberWorkAction()
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var site by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf<Long?>(null) }
    var cursor by remember { mutableStateOf<BrowserCursor?>(null) }
    var browser by remember { mutableStateOf<CurrentBrowser?>(null) }
    var browserChecked by remember(work, turn) { mutableStateOf(false) }
    var privatePage by remember { mutableStateOf(false) }
    var originInvalid by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    val pending = remember { ArrayList<JsonObject>() }
    var sending by remember { mutableStateOf(false) }
    val request = remember(turn) { buildJsonObject { put("turnId", turn) } }

    fun clearSensitiveState() {
        typed = ""
        pending.clear()
        cursor = null
    }

    var requiresV1 by remember(turn) { mutableStateOf(false) }
    fun applyBrowser(current: CurrentBrowser?) {
        if (current?.hasControlV1Capability == true) requiresV1 = true
        if (requiresV1 && current?.hasControlV1Capability != true) {
            browserChecked = false
            failed = true
            frame = null
            clearSensitiveState()
            return
        }
        browser = current
        val v1 = current?.validatedControlV1()
        if (v1 != null) {
            if (v1.privacy == BrowserPrivacy.Private) {
                privatePage = true
                frame = null
                clearSensitiveState()
            } else {
                privatePage = false
                if (v1.origin != null) {
                    if (site != null && site != v1.origin) clearSensitiveState()
                    site = v1.origin
                    originInvalid = false
                }
                if (revision == null || v1.revision >= revision!!) revision = v1.revision
                cursor = null
            }
        }
        browserChecked = true
    }

    fun refreshBrowser() {
        val repo = work ?: return
        scope.launch {
            browserChecked = false
            runCatching { repo.browser() }.onSuccess(::applyBrowser).onFailure { failed = true }
        }
    }

    LaunchedEffect(work, turn, attempt) {
        val repo = work ?: return@LaunchedEffect
        browserChecked = false
        runCatching { repo.browser() }
            .onSuccess(::applyBrowser)
            .onFailure { failed = true }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        clearSensitiveState()
        frame = null
    }

    val hasV1 = requiresV1 || browser?.hasControlV1Capability == true
    val v1 = browser?.validatedControlV1()
    val v1Invalid = hasV1 && (v1 == null || v1.origin == null || v1.turnId != turn || v1.control !in setOf(BrowserControl.Owner, BrowserControl.Offered))
    val v1Mode = hasV1 && v1 != null
    val matchingOffer = home.handoffOffer?.takeIf { it.turnId == turn }
    val handoffMessageId = if (v1Mode) {
        v1?.handoffMessageId?.takeIf { matchingOffer != null && matchingOffer.messageId == it }
    } else null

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
    DisposableEffect(attempt, browserChecked, hasV1, v1Invalid, handoffMessageId, matchingOffer, home.online) {
        if (!browserChecked || v1Invalid || !home.online || matchingOffer == null || (hasV1 &&
                (handoffMessageId == null || v1?.privacy != BrowserPrivacy.Visible))) {
            frame = null
            clearSensitiveState()
            return@DisposableEffect onDispose { }
        }
        val view = UUID.randomUUID().toString()
        val call = api.handoffCall("turnId=$turn&view=$view")
        val job = scope.launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (response.code == 423) {
                        withContext(Dispatchers.Main) {
                            privatePage = true
                            frame = null
                            clearSensitiveState()
                        }
                        return@use
                    }
                    check(response.isSuccessful)
                    val input = DataInputStream(checkNotNull(response.body).byteStream())
                    while (isActive) {
                        val bytes = input.nextBrowserImage()
                        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                        require(size.outWidth > 0 && size.outHeight > 0 && size.outWidth.toLong() * size.outHeight <= 8_388_608)
                        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                        val ackRaw = api.request("browser-handoff/frame-ack", buildJsonObject {
                            put("turnId", turn)
                            put("view", view)
                        })
                        val ack = parseFrameAck(ackRaw)
                        withContext(Dispatchers.Main) {
                            when {
                                ack?.privacy == BrowserPrivacy.Private -> {
                                    privatePage = true
                                    frame = null
                                    clearSensitiveState()
                                }
                                ack?.originMalformed == true || (hasV1 && (ack?.privacy != BrowserPrivacy.Visible ||
                                    ack.origin == null || ack.revision == null || ack.revision < (revision ?: 0L))) -> {
                                    originInvalid = true
                                    frame = null
                                    clearSensitiveState()
                                }
                                else -> {
                                    val nextOrigin = ack?.origin
                                    if (nextOrigin != null && site != nextOrigin) clearSensitiveState()
                                    if (nextOrigin != null) {
                                        site = nextOrigin
                                        originInvalid = false
                                    } else if (hasV1) {
                                        originInvalid = site == null
                                    }
                                    if (ack?.revision != null && (revision == null || ack.revision >= revision!!)) {
                                        revision = ack.revision
                                    }
                                    cursor = ack?.cursor
                                    privatePage = false
                                    frame = bitmap
                                }
                            }
                            withFrameNanos { }
                        }
                    }
                }
            } catch (e: HttpFailure) {
                ensureActive()
                withContext(Dispatchers.Main) {
                    clearSensitiveState()
                    frame = null
                    site = null
                    if (e.code == 423) privatePage = true else failed = true
                }
            } catch (_: Exception) {
                ensureActive()
                withContext(Dispatchers.Main) { failed = true; frame = null; site = null; clearSensitiveState() }
            }
        }
        onDispose { job.cancel(); call.cancel() }
    }
    val image = frame.takeUnless { privatePage }
    val preconditionsValid = !v1Invalid && !privatePage && !originInvalid &&
        (!v1Mode || (strictOrigin(site) != null && revision != null && revision!! >= 0L && handoffMessageId != null))
    val ready = home.online && matchingOffer != null && !failed && browserChecked && image != null && !action.busy && preconditionsValid
    val effectiveCursor = if (hasV1 && image != null && !privatePage) {
        validCursor(cursor, BrowserPrivacy.Visible, frameVisible = true)
    } else null

    LaunchedEffect(failed, privatePage, originInvalid, v1Invalid) {
        if (failed || privatePage || originInvalid || v1Invalid) clearSensitiveState()
    }

    // One request at a time, in order. What piles up meanwhile goes together, so a drag stays a drag. Nothing is ever sent twice.
    fun send(inputs: List<JsonObject>) {
        if (!ready) return
        val expectedOrigin = site
        val expectedHandoff = handoffMessageId
        val useV1 = v1Mode
        pending += inputs
        if (sending) return
        sending = true
        inputError = null
        scope.launch {
            try {
                while (pending.isNotEmpty()) {
                    if (privatePage || originInvalid || v1Invalid || (useV1 && site != expectedOrigin)) {
                        clearSensitiveState()
                        break
                    }
                    val folded = foldInputs(pending)
                    val batch = folded.take(InputBatch)
                    val rest = folded.drop(InputBatch)
                    pending.clear()
                    pending += rest
                    if (batch.isEmpty()) break
                    val currentRev = revision
                    val payload = browserInputRequest(turn, batch, useV1, expectedOrigin, currentRev, expectedHandoff)
                    val raw = api.request("browser-handoff", payload)
                    if (useV1) {
                        val ackRev = confirmedBrowserRevision(raw, currentRev)
                        if (revision == null || ackRev > revision!!) revision = ackRev
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpFailure) {
                clearSensitiveState()
                when (e.code) {
                    423 -> {
                        privatePage = true
                        frame = null
                        inputError = "Hidden while something private is on the page."
                    }
                    409 -> {
                        inputError = "The page changed before your input ran. Check the page before retrying."
                        refreshBrowser()
                    }
                    else -> inputError = "Input could not be confirmed. Check the page before retrying."
                }
            } catch (_: Exception) {
                clearSensitiveState()
                frame = null
                failed = true
                inputError = "Input could not be confirmed. Check the page before retrying."
            } finally {
                sending = false
            }
        }
    }
    Column(Modifier.safeDrawingPadding().imePadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ControlCue(when {
            privatePage || v1Invalid -> BrowserControl.Paused
            ready -> BrowserControl.Owner
            else -> BrowserControl.Offered
        })
        Text(when {
            privatePage -> "Private page"
            else -> strictOrigin(site) ?: site ?: "Nod browser"
        }, style = MaterialTheme.typography.titleMedium, maxLines = 2)
        Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraLarge)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (nav in listOf("back", "reload")) TextButton({
                if (!ready) return@TextButton
                val expectedOrigin = site
                val expectedRevision = revision
                val expectedHandoff = handoffMessageId
                val useV1 = v1Mode
                action.perform("Navigation failed.", explain = { e ->
                    if ((e as? HttpFailure)?.code == 423) "Hidden while something private is on the page." else null
                }) {
                    val payload = browserNavigateRequest(turn, nav, useV1, expectedOrigin, expectedRevision, expectedHandoff)
                    try {
                        val raw = api.request("browser-handoff/navigate", payload)
                        if (useV1) {
                            val ackRev = confirmedBrowserRevision(raw, expectedRevision)
                            if (revision == null || ackRev > revision!!) revision = ackRev
                        }
                    } catch (e: HttpFailure) {
                        clearSensitiveState()
                        if (e.code == 423) { privatePage = true; frame = null }
                        else if (e.code == 409) refreshBrowser()
                        throw e
                    } catch (e: Exception) {
                        clearSensitiveState()
                        frame = null
                        failed = true
                        throw e
                    }
                }
            }, enabled = ready) { Text(nav.replaceFirstChar { it.uppercase() }) }
            TextButton(close) { Text("Close view") }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                privatePage -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Hidden while something private is on the page.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ refreshBrowser(); failed = false; attempt++ }) { Text("Check page again") }
                }
                v1Invalid -> Text("Browser control details couldn’t be verified. Close and refresh before interacting.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                failed -> OutlinedButton({ failed = false; attempt++ }) { Text("View unavailable · Retry") }
                image == null -> WorkLoading()
                else -> Box(Modifier.aspectRatio(image.width.toFloat() / image.height)) {
                    Image(image.asImageBitmap(), "Remote browser", Modifier
                        .fillMaxSize()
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
                    if (effectiveCursor != null) RemoteCursorOverlay(effectiveCursor, Modifier.fillMaxSize())
                }
            }
        }
        WorkError(inputError ?: action.error)
        if (originInvalid) Text("Waiting for a verified origin before accepting input.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        ConnectionSecret(typed, { if (api.pair.safeInput(it)) typed = it }, "Type into focused browser field", ready && strictOrigin(site)?.startsWith("https://") == true)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({
                if (!ready || strictOrigin(site)?.startsWith("https://") != true) return@TextButton
                val value = typed
                typed = ""
                send(listOf(browserText(value)))
            }, enabled = ready && typed.isNotEmpty() && strictOrigin(site)?.startsWith("https://") == true) { Text("Type") }
            for (key in listOf("Tab", "Backspace", "Enter")) FilledTonalButton({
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
