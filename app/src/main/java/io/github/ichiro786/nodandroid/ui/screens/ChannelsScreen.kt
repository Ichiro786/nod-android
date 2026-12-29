package io.github.ichiro786.nodandroid.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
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
            Surface(color = if (status == "On" || status == "Connected" || status == "Linked")
                MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium) {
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
    val summary = status.value?.channels?.find { it.provider == provider }
    var edit by rememberSaveable { mutableStateOf(false) }
    var unlink by rememberSaveable { mutableStateOf(false) }
    var pairing by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<ChannelLink?>(null) }
    var qrError by remember { mutableStateOf(false) }
    var browserError by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    val linkedMode = summary?.enabled == true && summary.mode == "linked"
    val setupPending = pairing != null || (linkedMode && link?.state != "connected")
    val freshPairing = pairing?.takeIf {
        runCatching { Instant.parse(summary?.pairingExpiresAt).isAfter(now) }.getOrDefault(false)
    }

    if (link?.activeQr(now) != null || freshPairing != null) ProtectConnectionForm()

    fun accept(result: ChannelResult) {
        val current = status.value ?: ChannelSettings()
        status.value = current.copy(channels = current.channels.filter { it.provider != provider } + result.channel)
        pairing = channelPairingUrl(provider, result.pairingUrl)
        now = Instant.now()
        refresh++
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
                            if (link?.state == "connected") status.value = library.channelSettings()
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
        WorkError(if (status.error) "Couldn’t load $title settings." else null) { status.retry++ }
        WorkError(action.error ?: when {
            browserError -> "Couldn’t open the link."
            qrError -> "Couldn’t check pairing. Nod will retry while this screen is open."
            else -> null
        })
        if (status.value == null && !status.error) WorkLoading()
        if (status.value?.ready == false && summary?.managed != true) Text("Channel setup requires a secure key store on your Nod server.")
        if (summary?.managed == true) {
            Panel {
                Text("Managed on the server", style = MaterialTheme.typography.titleMedium)
                Text(if (summary.enabled) "This channel is enabled in your server configuration." else "This channel is disabled in your server configuration.")
            }
        } else if (summary?.enabled == true) {
            val accountDetail = summary.accountHandle ?: when {
                telegram -> "Telegram bot"
                linkedMode -> "Linked device"
                else -> "Cloud API"
            }
            ChannelRow(summary.accountName ?: title, accountDetail, summary.status, provider)
            if (telegram) {
                Panel {
                    Text(if (summary.allowedUserId != null) "Paired with your Telegram account" else "Pair with your Telegram account",
                        style = MaterialTheme.typography.titleMedium)
                    Text(summary.pairedUser ?: "Open the bot and tap Start. A pairing link works for 15 minutes.")
                    freshPairing?.let { url ->
                        Button({ launch(url, true) }, Modifier.fillMaxWidth()) { Text("Open Telegram") }
                    }
                    if (freshPairing == null || summary.allowedUserId != null) OutlinedButton({
                        action.perform("Couldn’t create a Telegram pairing link.", ::connectBlocker) {
                            accept(library.channelAction(provider, "pairing"))
                        }
                    }, Modifier.fillMaxWidth(), enabled = !action.busy) {
                        Text(if (summary.allowedUserId != null) "Pair again" else "Create pairing link")
                    }
                }
            } else if (linkedMode) {
                val state = link?.state ?: summary.connectionState
                if (state != "connected") {
                    Panel {
                        Text("Link a WhatsApp device", style = MaterialTheme.typography.titleMedium)
                        Text("On the phone that runs WhatsApp, open Linked devices → Link a device. Scan the code from this screen on a second device. If this is your WhatsApp phone, show the code in Nod on your computer instead.")
                        link?.activeQr(now)?.let { PairingQr(it, "WhatsApp linked-device QR code") }
                            ?: Text(when (state) {
                                "expired", "failed", "logged_out" -> "The QR session ended."
                                "awaiting_scan" -> "Waiting for a fresh QR code…"
                                else -> "Waiting for WhatsApp…"
                            })
                        link?.pairingId?.takeIf { state == "awaiting_scan" }?.let { current ->
                            FilledTonalButton({
                                action.perform("Couldn’t cancel linking.") {
                                    library.cancelWhatsApp(current)
                                    link = null
                                }
                            }, enabled = !action.busy) { Text("Cancel QR linking") }
                        }
                        if (link?.activeQr(now) == null) {
                            val pairingId = link?.pairingId
                            OutlinedButton({
                                action.perform("Couldn’t restart WhatsApp linking.", ::connectBlocker) {
                                    if (pairingId != null) link = library.restartWhatsApp(pairingId)
                                    else {
                                        accept(library.channelAction(provider, "reconnect"))
                                        link = null
                                    }
                                }
                            }, Modifier.fillMaxWidth(), enabled = !action.busy && state in setOf("failed", "expired", "logged_out", "disconnected")) {
                                Text("Restart linking")
                            }
                        }
                    }
                } else {
                    Panel {
                        Text("Write from another number", style = MaterialTheme.typography.titleMedium)
                        Text(summary.pairedUser?.let { "Paired number · $it" }
                            ?: "Send the generated message from the number you want Nod to accept. The link works for 15 minutes.")
                        freshPairing?.let { url ->
                            PairingQr(url, "WhatsApp phone pairing QR code")
                            Button({ launch(url, true) }, Modifier.fillMaxWidth()) { Text("Open WhatsApp pairing message") }
                        } ?: OutlinedButton({
                            action.perform("Couldn’t create a WhatsApp pairing message.", ::connectBlocker) {
                                accept(library.channelAction(provider, "phone"))
                            }
                        }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text("Pair another phone") }
                    }
                }
            } else {
                Panel {
                    Text("Register the Meta webhook", style = MaterialTheme.typography.titleMedium)
                    Text("In the Meta app, set this callback and the verification token you chose. Subscribe to messages, then send a message from the allowed number.")
                    androidx.compose.foundation.text.selection.SelectionContainer {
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
                Text(if (telegram) "Create a bot with BotFather, then pair it with your Telegram account."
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
    var openError by remember { mutableStateOf(false) }
    ConnectionForm(if (telegram) "Set up Telegram" else "Set up WhatsApp", { if (!action.busy) close() }, secure = true) {
        WorkError(action.error ?: if (openError) "Couldn’t open the link." else null)
        if (telegram && stage == 0) {
            Panel {
                Text("Create your bot", style = MaterialTheme.typography.titleMedium)
                Text("Open BotFather, send /newbot and follow the prompts. Copy the bot token you receive.")
                OutlinedButton({ openError = !openModelLink(context, "https://t.me/BotFather") }) { Text("Open BotFather") }
            }
            Button({ stage = 1 }, Modifier.fillMaxWidth()) { Text("I have a bot token") }
        } else {
            if (telegram) {
                Text("Verify your bot", style = MaterialTheme.typography.titleMedium)
                Text("Nod checks the bot token before saving it on your server.")
                ConnectionSecret(token, { token = it.take(8192) }, "Bot token", !action.busy)
            } else {
                NodSegments(listOf("Linked device", "Cloud API"), if (cloud) 1 else 0) {
                    if (!action.busy) { cloud = it == 1; terms = false }
                }
                Text(if (cloud) "Use a Meta app with WhatsApp enabled and a business sender number. Replies are available for 24 hours after a message."
                    else "WhatsApp will show Nod as a linked device. You’ll need another screen to display the linking QR code.")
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
                    ConnectionSecret(verification, { verification = it.take(256) }, "Choose a webhook verification token", !action.busy)
                    Text("Use 16–256 letters, numbers, hyphens or underscores. You’ll enter the same token in Meta.", style = MaterialTheme.typography.bodySmall)
                }
            }
            val valid = when {
                telegram -> token.isNotBlank()
                !cloud -> terms
                else -> terms && phoneId.matches(Regex("[0-9]{1,30}")) && number.matches(Regex("[0-9]{7,15}")) &&
                    token.trim().length >= 10 && secret.matches(Regex("[0-9a-fA-F]{32}")) && verification.matches(Regex("[A-Za-z0-9_-]{16,256}"))
            }
            Button({
                action.perform("Couldn’t verify $provider setup. Check the account details and server configuration.") {
                    val body = when {
                        telegram -> buildJsonObject { put("botToken", token.trim()) }
                        cloud -> whatsappCloud(phoneId, number, token, secret, verification, library.origin + "/api/webhooks/whatsapp")
                        else -> buildJsonObject {
                            put("mode", "linked")
                            put("policyConfirmed", true)
                        }
                    }
                    val result = library.configureChannel(provider, body)
                    token = ""
                    secret = ""
                    verification = ""
                    saved(result)
                }
            }, Modifier.fillMaxWidth(), enabled = valid && !action.busy) {
                Text(when {
                    telegram -> "Verify bot"
                    cloud -> "Verify Cloud setup"
                    else -> "Show linking QR code"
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
