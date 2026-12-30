package io.github.ichiro786.nodandroid.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

internal val channelOptions = listOf(
    Triple("telegram", "Telegram", "Approve with buttons"),
    Triple("whatsapp", "WhatsApp", "Reply to Nod in WhatsApp"),
)

@Composable
internal fun ChannelRow(title: String, subtitle: String, status: String, mark: String, open: (() -> Unit)? = null) {
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AppMark(mark, mark, channel = true)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val positive = status == "On" || status == "Connected" || status == "Linked"
            val attention = status == "Connection failed" || status == "Needs setup" || status == "Finish setup"
            Surface(color = when {
                positive -> MaterialTheme.colorScheme.tertiaryContainer
                attention -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.secondaryContainer
            }, shape = MaterialTheme.shapes.medium) {
                Text(status, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    if (open == null) Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, content = content)
    else Surface(onClick = open, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, content = content)
}

@Composable
internal fun ChannelScreen(library: LibraryRepository, provider: String, padding: PaddingValues) {
    val title = channelOptions.firstOrNull { it.first == provider }?.second ?: return
    val telegram = provider == "telegram"
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val action = rememberWorkAction()
    var refresh by remember { mutableIntStateOf(0) }
    val status = workRead(library, refresh, keep = "channels") { library.channelSettings() }
    val liveState = workRead(library, refresh, keep = "channelsLive") { library.channels() }
    val summary = status.value?.channels?.find { it.provider == provider }
    val live = liveState.value?.channel(provider)
    var edit by rememberSaveable { mutableStateOf(false) }
    var unlink by rememberSaveable { mutableStateOf(false) }
    var pairing by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<ChannelLink?>(null) }
    var qrError by remember { mutableStateOf(false) }
    var browserError by remember { mutableStateOf(false) }
    var showBotQr by remember { mutableStateOf(false) }
    var copyState by remember(pairing) { mutableStateOf<String?>(null) }
    var stuck by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    val linkedMode = summary?.enabled == true && summary.mode == "linked"
    val currentState = link?.state ?: summary?.connectionState
    val setupPending = pairing != null || (linkedMode && link?.state != "connected")
    val freshPairing = pairing?.takeIf {
        runCatching { Instant.parse(summary?.pairingExpiresAt).isAfter(now) }.getOrDefault(false)
    }
    val pairingCommand = remember(freshPairing, summary?.accountHandle) {
        if (telegram) telegramPairingCommand(freshPairing, summary?.accountHandle) else null
    }

    if (link?.activeQr(now) != null || freshPairing != null || showBotQr) ProtectConnectionForm()

    LaunchedEffect(currentState) {
        stuck = false
        if (currentState != "disconnected") return@LaunchedEffect
        delay(20_000)
        stuck = true
    }

    fun accept(result: ChannelResult) {
        val current = status.value ?: ChannelSettings()
        status.value = current.copy(channels = current.channels.filter { it.provider != provider } + result.channel)
        pairing = channelPairingUrl(provider, result.pairingUrl)
        copyState = null
        now = Instant.now()
        refresh++
    }

    fun copyCommand(command: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        copyState = try {
            checkNotNull(clipboard).setPrimaryClip(ClipData.newPlainText("Telegram pairing command", command))
            "copied"
        } catch (_: Exception) {
            "failed"
        }
    }

    fun launch(url: String, deepLink: Boolean = false) {
        browserError = if (deepLink) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                false
            } catch (_: ActivityNotFoundException) {
                !openModelLink(context, url)
            }
        } else !openModelLink(context, url)
    }

    LaunchedEffect(library, lifecycle, linkedMode, setupPending, refresh, edit) {
        if (!setupPending || edit || summary?.managed == true) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = Instant.now()
                if (!action.busy) {
                    try {
                        if (linkedMode && link?.state != "connected") {
                            link = library.whatsappLink()
                            if (link?.state == "connected") {
                                status.value = library.channelSettings()
                                liveState.value = runCatching { library.channels() }.getOrNull() ?: liveState.value
                            }
                        }
                        if (pairing != null) {
                            val saved = library.channelSettings()
                            status.value = saved
                            if (saved.channels.find { it.provider == provider }?.pairingExpiresAt == null) pairing = null
                        }
                        qrError = false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        qrError = true
                    }
                }
                delay(2_000)
            }
        }
    }
    LaunchedEffect(setupPending) {
        while (setupPending) {
            now = Instant.now()
            delay(1_000)
        }
    }

    Column(Modifier.widthIn(max = 640.dp).fillMaxSize()
        .verticalScroll(rememberScrollState()).padding(padding.workContent()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        Text("Nod must be running to receive messages. If Nod runs on your computer, keep it awake.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WorkError(if (status.error) "Couldn’t load $title settings." else null) { status.retry++; liveState.retry++ }
        WorkError(live?.error ?: liveState.value?.error?.takeIf {
            it.isNotBlank() && liveState.value?.channels.orEmpty().none { ch -> ch.error == it }
        })
        WorkError(action.error ?: when {
            browserError -> "Couldn’t open the link."
            qrError -> "Couldn’t check pairing. Nod will retry while this screen is open."
            else -> null
        })
        if (status.value == null && !status.error) WorkLoading()
        if (status.value?.ready == false && summary?.managed != true) {
            Text("Channel setup requires a secure key store on your Nod server.")
        }
        if (summary?.managed == true) {
            Panel {
                Text("Managed on the server", style = MaterialTheme.typography.titleMedium)
                Text(if (summary.enabled) "This channel is enabled in your server configuration." else "This channel is disabled in your server configuration.")
                live?.lastMessageAt?.let { Text("Last message from you: ${local(it)}", style = MaterialTheme.typography.bodySmall) }
                if (summary.enabled) OutlinedButton({
                    action.perform("Couldn’t reconnect $title.", ::connectBlocker) {
                        accept(library.channelAction(provider, "reconnect"))
                    }
                }, enabled = !action.busy) { Text("Reconnect") }
            }
        } else if (summary?.enabled == true) {
            val accountDetail = summary.accountHandle ?: when {
                telegram -> "Telegram bot"
                linkedMode -> "Linked device"
                else -> "Cloud API"
            }
            ChannelRow(summary.accountName ?: title, accountDetail, summary.statusWith(live), provider)
            if (live != null) {
                val inboxSummary = channelQueueSummary(liveState.value?.inbox.orEmpty())
                val deliverySummary = channelQueueSummary(liveState.value?.deliveries.orEmpty())
                Panel {
                    Text(
                        live.lastMessageAt?.let { "Last message from you: ${local(it)}" } ?: "No message from you yet.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (live.status == "setup_required" && live.missing.isNotEmpty()) {
                        Text("Missing: ${live.missing.joinToString(", ")}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (inboxSummary != null) Text("Inbox: $inboxSummary", style = MaterialTheme.typography.bodySmall)
                    if (deliverySummary != null) Text("Deliveries: $deliverySummary", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (telegram) {
                val paired = summary.allowedUserId != null && !summary.needsDelivery
                val stepLabel = when {
                    paired -> null
                    summary.needsDelivery -> "Step 3 of 3 · Confirm message delivery"
                    else -> "Step 3 of 3 · Link your Telegram account"
                }
                Panel {
                    stepLabel?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(when {
                        summary.needsDelivery -> "Delivery isn’t confirmed yet"
                        paired -> "Paired with your Telegram account"
                        else -> "Pair with your Telegram account"
                    }, style = MaterialTheme.typography.titleMedium)
                    when {
                        summary.needsDelivery -> {
                            Text("Your bot is saved, but Nod couldn’t start receiving messages yet.")
                            Button({
                                action.perform("Couldn’t confirm Telegram delivery.", ::connectBlocker) {
                                    accept(library.channelAction(provider, "reconnect"))
                                }
                            }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text("Retry connection") }
                        }
                        else -> {
                            if (paired) {
                                val allowedLabel = listOfNotNull(
                                    summary.pairedUser,
                                    summary.pairedUsername?.let { "@${it.removePrefix("@")}" },
                                ).joinToString(" · ")
                                Text(allowedLabel.ifBlank { "Your Telegram account" })
                                telegramBotUrl(summary.accountHandle)?.let { botUrl ->
                                    WorkActions {
                                        FilledTonalButton({ launch(botUrl, true) }) { Text("Open bot in Telegram") }
                                        OutlinedButton({ showBotQr = !showBotQr }) {
                                            Text(if (showBotQr) "Hide QR code" else "Scan on phone")
                                        }
                                    }
                                    if (showBotQr) PairingQr(botUrl, "Open your Telegram bot on your phone QR code")
                                }
                            } else {
                                Text("Open the bot and tap Start. A pairing link works for 15 minutes.")
                            }
                            freshPairing?.let { url ->
                                PairingQr(url, "Telegram bot pairing QR code")
                                Button({ launch(url, true) }, Modifier.fillMaxWidth()) { Text("Open Telegram") }
                                pairingCommand?.let { command ->
                                    OutlinedButton({ copyCommand(command) }, Modifier.fillMaxWidth()) {
                                        Text(if (copyState == "copied") "Copied pairing command" else "Copy pairing command")
                                    }
                                    if (copyState == "copied") {
                                        Text("Copied to clipboard.", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (copyState == "failed") {
                                        SelectionContainer { Text(command, style = NodMono) }
                                    }
                                }
                                Text("Waiting for Start… Link expires in 15 minutes.",
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (freshPairing == null || paired) OutlinedButton({
                                action.perform("Couldn’t create a Telegram pairing link.", ::connectBlocker) {
                                    accept(library.channelAction(provider, "pairing"))
                                }
                            }, Modifier.fillMaxWidth(), enabled = !action.busy) {
                                Text(if (paired) "Link another account" else "Create pairing link")
                            }
                            if (paired) Text("Linking another account replaces the currently allowed Telegram account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else if (linkedMode) {
                val state = currentState
                val activeQr = link?.activeQr(now)
                val canRestart = link?.canRestart == true || state in setOf("failed", "expired", "logged_out", "disconnected") || stuck
                if (state != "connected") {
                    Panel {
                        Text("Step 1 of 2 · Link a WhatsApp device",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text("Open WhatsApp on your phone, go to Linked devices (iPhone: Settings → Linked Devices · Android: Menu → Linked devices), then tap Link a device and scan this code from a second screen.")
                        if (activeQr != null) {
                            if (link?.rescan == true) {
                                Text("WhatsApp asked to scan again. Scan this new code.",
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    color = MaterialTheme.colorScheme.error)
                            }
                            PairingQr(activeQr, "WhatsApp linked-device QR code")
                        } else {
                            val problem = link?.error ?: when (state) {
                                "expired" -> "The QR session expired. Start again to get a new code."
                                "logged_out" -> "WhatsApp signed out this device. Link the account again."
                                "failed" -> "WhatsApp could not connect. Check your connection, then try again."
                                "awaiting_scan" -> "Waiting for a fresh QR code…"
                                "disconnected" -> "WhatsApp is disconnected. Nod is trying to connect again."
                                else -> "Connecting to WhatsApp…"
                            }
                            Text(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        link?.pairingId?.takeIf { state == "awaiting_scan" }?.let { current ->
                            FilledTonalButton({
                                action.perform("Couldn’t cancel linking.") {
                                    library.cancelWhatsApp(current)
                                    link = null
                                }
                            }, enabled = !action.busy) { Text("Cancel QR linking") }
                        }
                        if (activeQr == null && canRestart) {
                            val pairingId = link?.pairingId
                            OutlinedButton({
                                action.perform("Couldn’t restart WhatsApp linking.", ::connectBlocker) {
                                    if (pairingId != null) link = library.restartWhatsApp(pairingId)
                                    else {
                                        accept(library.channelAction(provider, "reconnect"))
                                        link = null
                                    }
                                }
                            }, Modifier.fillMaxWidth(), enabled = !action.busy) {
                                Text("Restart linking")
                            }
                        }
                    }
                } else {
                    val numberHandle = link?.accountHandle ?: summary.accountHandle
                    val chatUrl = whatsappChatUrl(numberHandle)
                    val lastMsg = live?.lastMessageAt
                    val linkedAt = link?.linkedAt
                    val saidHi = lastMsg != null && (linkedAt == null ||
                        runCatching { Instant.parse(lastMsg) >= Instant.parse(linkedAt) }.getOrDefault(true))
                    Panel {
                        Text(if (saidHi || summary.pairedUser != null) "WhatsApp is ready" else "Step 2 of 2 · Say hi to Nod",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(if (summary.pairedUser != null) "Paired number · ${summary.pairedUser}"
                            else if (saidHi) "Keep chatting with Nod in Message yourself."
                            else "Send “hi” in Message yourself on your phone, or pair another number so you get notifications like any other chat.")
                        numberHandle?.let {
                            Text("Nod’s number · $it${link?.accountName?.let { n -> " · $n" } ?: ""}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        chatUrl?.let { url ->
                            FilledTonalButton({ launch(url, true) }, Modifier.fillMaxWidth()) { Text("Open WhatsApp") }
                        }
                        freshPairing?.let { url ->
                            PairingQr(url, "WhatsApp phone pairing QR code")
                            Button({ launch(url, true) }, Modifier.fillMaxWidth()) { Text("Open WhatsApp pairing message") }
                            Text("Send the generated message from the phone you’ll chat from. The link works for 15 minutes.",
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodySmall)
                        } ?: OutlinedButton({
                            action.perform("Couldn’t create a WhatsApp pairing message.", ::connectBlocker) {
                                accept(library.channelAction(provider, "phone"))
                            }
                        }, Modifier.fillMaxWidth(), enabled = !action.busy) {
                            Text(if (summary.pairedUser != null) "Pair another phone" else "Write from another phone")
                        }
                    }
                }
            } else {
                Panel {
                    Text("Register the Meta webhook", style = MaterialTheme.typography.titleMedium)
                    Text("In the Meta app, set this callback and the verification token you chose. Subscribe to messages, then send a message from the allowed number.")
                    SelectionContainer {
                        Text(summary.webhookUrl ?: library.origin + "/api/webhooks/whatsapp", style = NodMono)
                    }
                }
            }
            OutlinedButton({
                action.perform("Couldn’t reconnect $title.", ::connectBlocker) {
                    accept(library.channelAction(provider, "reconnect"))
                    link = null
                }
            }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text("Reconnect") }
            FilledTonalButton({ edit = true }, enabled = !action.busy && status.value?.ready == true) { Text("Change setup") }
            OutlinedButton({ unlink = true }, enabled = !action.busy) { Text("Disconnect $title", color = MaterialTheme.colorScheme.error) }
        } else {
            Panel {
                Text(if (telegram) "Connect Telegram" else "Connect WhatsApp", style = MaterialTheme.typography.titleMedium)
                Text(if (telegram) "Create a bot with BotFather, then pair it with your Telegram account. Nod replies only in your private chat with the bot."
                    else "Link a personal account or connect a business number through WhatsApp Cloud.")
                Button({ edit = true }, Modifier.fillMaxWidth(), enabled = status.value?.ready == true) { Text("Start setup") }
            }
        }
    }

    if (edit) ChannelSetupForm(library, provider, summary?.mode, { edit = false }) {
        link = null
        accept(it)
        edit = false
    }
    if (unlink) ConnectionForm("Disconnect $title?", { if (!action.busy) unlink = false }) {
        Text("Nod will stop receiving and replying to messages through $title.")
        WorkError(action.error)
        Button({
            action.perform("Couldn’t disconnect $title.") {
                library.disconnectChannel(provider)
                accept(ChannelResult(ChannelSummary(provider)))
                link = null
                unlink = false
            }
        }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text("Disconnect") }
        FilledTonalButton({ unlink = false }, enabled = !action.busy) { Text("Keep connected") }
    }
}

@Composable
private fun ChannelSetupForm(
    library: LibraryRepository, provider: String, mode: String?, close: () -> Unit, saved: (ChannelResult) -> Unit,
) {
    val context = LocalContext.current
    val action = rememberWorkAction()
    val telegram = provider == "telegram"
    var stage by rememberSaveable { mutableIntStateOf(0) }
    var cloud by rememberSaveable { mutableStateOf(mode == "webhook") }
    var terms by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var phoneId by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var verification by remember { mutableStateOf("") }
    var webhookUrl by remember { mutableStateOf("") }
    var openError by remember { mutableStateOf(false) }
    ConnectionForm(if (telegram) "Set up Telegram" else "Set up WhatsApp", { if (!action.busy) close() }, secure = true) {
        WorkError(action.error ?: if (openError) "Couldn’t open the link." else null)
        if (telegram && stage == 0) {
            Text("Step 1 of 3 · Create a bot", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Panel {
                Text("Create your bot", style = MaterialTheme.typography.titleMedium)
                Text("Open BotFather, send /newbot and follow the prompts. Copy the bot token you receive.")
                OutlinedButton({ openError = !openModelLink(context, "https://t.me/BotFather") }) { Text("Open BotFather") }
            }
            Button({ stage = 1 }, Modifier.fillMaxWidth()) { Text("I have my token") }
        } else {
            if (telegram) {
                Text("Step 2 of 3 · Add token", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("Paste the bot token or full reply from BotFather. Nod checks it before saving it on your server.")
                ConnectionSecret(token, { token = collapseNewlines(it).take(8192) }, "Bot token", !action.busy)
                WorkField(webhookUrl, { if (library.safeInput(it)) webhookUrl = it.take(2048) },
                    "Public HTTPS webhook URL (optional)", !action.busy)
            } else {
                NodSegments(listOf("Linked device", "Cloud API"), if (cloud) 1 else 0) {
                    if (!action.busy) { cloud = it == 1; terms = false }
                }
                Text(if (cloud) "Use a Meta app with WhatsApp enabled and a business sender number. Replies are available for 24 hours after a message."
                    else "WhatsApp will show Nod as a linked device. Unofficial linking carries a small risk of account restriction, and Message yourself won’t notify you unless you pair a second number.")
                FilledTonalButton({
                    val url = if (cloud) "https://www.whatsapp.com/legal/business-solution-terms"
                        else "https://www.whatsapp.com/legal/terms-of-service"
                    openError = !openModelLink(context, url)
                }) { Text("Read WhatsApp terms") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(terms, { terms = it }, enabled = !action.busy)
                    Text("I’ve checked that my use is allowed under these terms.")
                }
                if (cloud) {
                    WorkField(phoneId, { phoneId = it.take(30) }, "Business phone number ID", !action.busy)
                    WorkField(number, { number = it.take(15) }, "Your number · international digits", !action.busy)
                    ConnectionSecret(token, { token = it.take(4096) }, "Business access token", !action.busy)
                    ConnectionSecret(secret, { secret = it.take(32) }, "Meta app secret", !action.busy)
                    WorkField(webhookUrl, { if (library.safeInput(it)) webhookUrl = it.take(2048) },
                        "Public HTTPS callback (optional)", !action.busy)
                    ConnectionSecret(verification, { verification = it.take(256) }, "Choose a webhook verification token", !action.busy)
                    Text("Use 16–256 letters, numbers, hyphens or underscores. You’ll enter the same token in Meta.", style = MaterialTheme.typography.bodySmall)
                }
            }
            val hookValid = webhookUrl.isBlank() || httpsAddress(webhookUrl.trim()) != null
            val valid = when {
                telegram -> token.trim().isNotBlank() && hookValid
                !cloud -> terms
                else -> terms && hookValid && phoneId.matches(Regex("[0-9]{1,30}")) && number.matches(Regex("[0-9]{7,15}")) &&
                    token.trim().length >= 10 && secret.matches(Regex("[0-9a-fA-F]{32}")) && verification.matches(Regex("[A-Za-z0-9_-]{16,256}"))
            }
            if (!hookValid) Text("Use a public HTTPS URL for the webhook callback.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Button({
                action.perform("Couldn’t verify $provider setup. Check the account details and server configuration.", ::connectBlocker) {
                    val body = when {
                        telegram -> telegramSetupPayload(token, webhookUrl)
                        cloud -> whatsappCloud(phoneId, number, token, secret, verification, webhookUrl)
                        else -> whatsappLinkedPayload()
                    }
                    val result = library.configureChannel(provider, body)
                    token = ""
                    secret = ""
                    verification = ""
                    saved(result)
                }
            }, Modifier.fillMaxWidth(), enabled = valid && !action.busy) {
                Text(when {
                    telegram -> "Connect bot"
                    cloud -> "Verify and save"
                    else -> "Show QR code"
                })
            }
            if (telegram) FilledTonalButton({ stage = 0 }, enabled = !action.busy) { Text("Back to BotFather instructions") }
        }
        if (action.busy) WorkLoading()
    }
}

@Composable
private fun PairingQr(value: String, description: String) {
    val image = remember(value) {
        runCatching {
            val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 512, 512)
            val pixels = IntArray(matrix.width * matrix.height) { index ->
                if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
            }
            Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.getOrNull()
    }
    if (image == null) Text("Couldn’t render this pairing code. Use Nod on another device.")
    else Image(image, description, Modifier.fillMaxWidth().height(224.dp))
}
