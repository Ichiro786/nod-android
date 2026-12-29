package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.nodShape
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ichiro786.nodandroid.ui.components.serverName
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodAvatar
import io.github.ichiro786.nodandroid.ui.components.SetupProgress
import io.github.ichiro786.nodandroid.ui.theme.NodMono

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PairScreen(home: Home, repository: NodRepository) {
    var pairing by rememberSaveable { mutableStateOf(false) }
    var showScanner by rememberSaveable { mutableStateOf(true) }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val enabled = !home.pairing && !home.scanning
    val addressField = remember { BringIntoViewRequester() }
    val tokenField = remember { BringIntoViewRequester() }
    val connectionError = remember { BringIntoViewRequester() }
    val scroll = key(pairing, showScanner) { rememberScrollState() }
    // Opened from a nodpair: link: the form below is filled in and waits for Connect.
    var fromLink by rememberSaveable { mutableStateOf<String?>(null) }
    val pairLink by repository.pairLink.collectAsStateWithLifecycle()
    var appliedLink by remember { mutableStateOf<PairLinkOffer.New?>(null) }
    LaunchedEffect(pairLink, enabled) {
        val offer = pairLink as? PairLinkOffer.New ?: return@LaunchedEffect
        // Don't swap the fields under a connection check that's already running.
        if (!enabled || offer === appliedLink) return@LaunchedEffect
        appliedLink = offer
        error = null
        repository.updatePairScan(false)
        url = offer.pair.origin
        token = offer.pair.token
        fromLink = offer.pair.origin
        showScanner = false
        pairing = true

    }
    LaunchedEffect(pairing, home.pairErrors) {
        if (!pairing) return@LaunchedEffect
        when {
            home.pairErrors.address != null -> addressField.bringIntoView()
            home.pairErrors.token != null -> tokenField.bringIntoView()
            home.pairErrors.connection != null -> connectionError.bringIntoView()
        }
    }

    fun readLink(link: String?, connect: Boolean) {
        val pair = link?.let { Pairing.parse(it) }
        if (pair == null) {
            val message = "That isn’t a valid Nod pairing link."
            if (connect) repository.updatePairScan(false, message) else error = message
            return
        }
        url = pair.origin
        token = pair.token
        if (connect) repository.pair(pair.origin, pair.token)
    }

    fun scannerFailed(cause: Exception) {
        val message = when ((cause as? MlKitException)?.errorCode) {
            MlKitException.CODE_SCANNER_UNAVAILABLE ->
                "Google Play services hasn’t installed the QR scanner yet. Try again after it downloads, paste a link or enter the server details."
            else -> "Couldn’t open the QR scanner through Google Play services. Try again, paste a link or enter the server details."
        }
        repository.updatePairScan(false, message)
    }

    fun scan() {
        repository.clearPairErrors()
        error = null
        repository.updatePairScan(true)
        try {
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            GmsBarcodeScanning.getClient(context, options).startScan()
                .addOnSuccessListener {
                    repository.updatePairScan(false)
                    readLink(it.rawValue, connect = true)
                }
                .addOnFailureListener(::scannerFailed)
                .addOnCanceledListener { repository.updatePairScan(false) }
        } catch (cause: Exception) {
            scannerFailed(cause)
        }
    }

    fun back() {
        if (enabled) {
            token = ""
            fromLink = null
            if (pairLink is PairLinkOffer.New) repository.dismissPairLink()
            error = null
            repository.updatePairScan(false)
            repository.clearPairErrors()
            pairing = false
        }
    }

    BackHandler(pairing) { back() }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().safeDrawingPadding().imePadding()) {
                if (pairing) {
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
                        color = colors.surfaceContainerLow,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(::back, enabled = enabled) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                            Spacer(Modifier.weight(1f))
                            Text("Step 1 of 2", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    SetupProgress(1)
                }
                Column(
                    Modifier.verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (!pairing) {
                        Box(
                            Modifier.fillMaxWidth().height(264.dp).clip(MaterialTheme.shapes.extraLarge)
                                .background(colors.surfaceContainer),
                        ) {
                            Box(Modifier.align(Alignment.CenterStart).offset(x = (-24).dp, y = (-32).dp)
                                .size(124.dp).background(colors.tertiaryContainer, MaterialShapes.Clover4Leaf.toShape()))
                            Box(Modifier.align(Alignment.TopEnd).offset(x = 24.dp, y = (-28).dp)
                                .size(126.dp).background(colors.secondaryContainer, MaterialShapes.Sunny.toShape()))
                            Box(Modifier.align(Alignment.BottomEnd).offset(y = 20.dp)
                                .size(124.dp).background(colors.primary, MaterialShapes.SoftBurst.toShape()))
                            NodAvatar(NodState.Idle, Modifier.align(Alignment.Center).size(154.dp))
                        }
                        Text("No nod,\nno action.", style = MaterialTheme.typography.displayMedium)
                        Text(
                            "Nod runs errands on your computer, in your apps and on real websites. Your phone is where you nod them through.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            WelcomeBenefit(Icons.Default.Check, "Approve or skip ordinary steps from anywhere", colors.secondaryContainer, colors.onSecondaryContainer)
                            WelcomeBenefit(Icons.Default.DateRange, "Watch running tasks and schedules", colors.tertiaryContainer, colors.onTertiaryContainer)
                            WelcomeBenefit(Icons.Default.Lock, "Secrets stay in the vault on your computer", colors.surfaceContainerHigh, colors.onSurface)
                        }
                        Button({
                            showScanner = true
                            pairing = true
                        }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                            Text("Start nodding", style = MaterialTheme.typography.titleMedium)
                        }
                        FilledTonalButton({
                            showScanner = false
                            pairing = true
                        }, Modifier.fillMaxWidth()) { Text("Connect to a Nod server") }
                        home.pairErrors.connection?.let { PairConnectionError(it) }
                    } else {
                        Text(
                            if (showScanner) "Pair with your computer" else "Connect to a Nod server",
                            style = MaterialTheme.typography.headlineLarge,
                        )
                        Text(
                            if (showScanner) "Scan a Nod pairing QR code, paste a pairing link or enter your Nod server details."
                            else "Paste a pairing link or enter your Nod server’s HTTPS address and token.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                        fromLink?.takeIf { it == url && token.isNotEmpty() }?.let { origin ->
                            PairLinkNote(serverName(origin) ?: origin)
                        }
                        if (showScanner) Surface(
                            onClick = ::scan, enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ) {
                            Column(
                                Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ScanViewfinder()
                                Text(if (home.scanning) "Opening QR scanner…" else "Scan QR code", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        (home.scanError ?: error)?.let { PairConnectionError(it) }
                        home.pairErrors.connection?.let {
                            PairConnectionError(it, Modifier.bringIntoViewRequester(connectionError))
                        }
                        OutlinedButton({
                            repository.updatePairScan(false)
                            repository.clearPairErrors()
                            error = null
                            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                            readLink(clip?.getItemAt(0)?.text?.toString(), connect = false)
                        }, Modifier.fillMaxWidth(), enabled) { Text("Paste pairing link") }
                        ServerAddress(url, enabled, home.pairErrors.address, Modifier.bringIntoViewRequester(addressField)) {
                            url = it
                            repository.clearPairErrors(token = false)
                        }
                        val tokenError = home.pairErrors.token
                        OutlinedTextField(
                            token, {
                                token = it
                                repository.clearPairErrors(address = false)
                            }, Modifier.bringIntoViewRequester(tokenField).fillMaxWidth(), enabled = enabled, singleLine = true,
                            label = { Text("Server token") },
                            isError = tokenError != null,
                            supportingText = tokenError?.let { message -> { Text(message) } },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            textStyle = NodMono,
                            shape = MaterialTheme.shapes.small,
                        )
                        Text("Only connect to a server you trust. The token gives full access to Nod.", style = MaterialTheme.typography.bodySmall)
                        Button({
                            repository.updatePairScan(false)
                            error = null
                            repository.pair(url, token)
                        }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled) {
                            Text(if (home.pairing) "Checking connection…" else "Connect", style = MaterialTheme.typography.titleMedium)
                        }
                        if (!showScanner) {
                            FilledTonalButton({ showScanner = true }, Modifier.fillMaxWidth(), enabled) { Text("Use a pairing QR code") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PairLinkNote(host: String) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Lock, null)
            Text("A pairing link filled in $host. Check it’s your server, then tap Connect.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * A pairing link opened while this phone is already paired, or one that can't be used. Replacing the
 * server needs a tap; the check runs like any pairing and its errors show here. Never shows the token.
 */
@Composable
internal fun PairLinkPrompt(offer: PairLinkOffer, home: Home, repository: NodRepository) {
    val close = { if (!home.pairing) repository.dismissPairLink() }
    when (offer) {
        is PairLinkOffer.Replace -> {
            val next = serverName(offer.pair.origin) ?: offer.pair.origin
            val current = serverName(offer.current) ?: offer.current
            val sameServer = offer.current == offer.pair.origin
            val errors = home.pairErrors
            AlertDialog(
                onDismissRequest = close,
                shape = MaterialTheme.shapes.extraLarge,
                title = { Text(if (sameServer) "Update the token for $next?" else "Switch to $next?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (sameServer) "This pairing link has a different token for the server this phone uses. Nod checks it before saving."
                            else "This phone is paired with $current. Replacing it forgets that server here. Nod checks $next before switching.",
                        )
                        Text(offer.pair.origin, style = NodMono)
                        Text("Only connect to a server you trust. The token gives full access to Nod.",
                            style = MaterialTheme.typography.bodySmall)
                        listOfNotNull(errors.address, errors.token, errors.connection).forEach { PairConnectionError(it) }
                    }
                },
                confirmButton = {
                    TextButton(repository::confirmPairLink, enabled = !home.pairing) {
                        Text(when {
                            home.pairing -> "Checking connection…"
                            sameServer -> "Update token"
                            else -> "Replace server"
                        })
                    }
                },
                dismissButton = { TextButton(close, enabled = !home.pairing) { Text("Cancel") } },
            )
        }
        is PairLinkOffer.Same -> AlertDialog(
            onDismissRequest = close,
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text("Already paired") },
            text = { Text("This phone is already paired with ${serverName(offer.origin) ?: offer.origin} using this link.") },
            confirmButton = { TextButton(close) { Text("OK") } },
        )
        PairLinkOffer.Invalid -> AlertDialog(
            onDismissRequest = close,
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text("Can’t use this link") },
            text = { Text("That isn’t a valid Nod pairing link. Open Nod on your computer and share a new one.") },
            confirmButton = { TextButton(close) { Text("OK") } },
        )
        // Unpaired: PairScreen fills in its form instead.
        is PairLinkOffer.New -> Unit
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun WelcomeBenefit(icon: ImageVector, text: String, container: Color, ink: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(container, nodShape()), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = ink)
        }
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ScanViewfinder() {
    val frame = MaterialTheme.colorScheme.inversePrimary
    val dots = MaterialTheme.colorScheme.inverseOnSurface
    Canvas(Modifier.size(124.dp)) {
        val square = 36.dp.toPx()
        val radius = CornerRadius(11.dp.toPx())
        val edge = 3.dp.toPx()
        val far = size.width - square - edge
        for (x in listOf(edge, far)) for (y in listOf(edge, far)) {
            drawRoundRect(frame, Offset(x, y), Size(square, square), radius, style = Stroke(edge))
        }
        val cell = 5.dp.toPx()
        for (y in 0..4) for (x in 0..4) {
            val filled = when (y) {
                0, 1 -> x != 2
                2 -> false
                3 -> x in listOf(0, 1, 3)
                else -> x != 2
            }
            if (filled) drawRect(dots, Offset(center.x + (x - 2.5f) * cell, center.y + (y - 2.5f) * cell), Size(cell * .82f, cell * .82f))
        }
    }
}

@Composable
internal fun PairConnectionError(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun ServerAddress(value: String, enabled: Boolean, error: String?, modifier: Modifier = Modifier, change: (String) -> Unit) {
    OutlinedTextField(
        value, { if (!it.contains("nodpair:", true)) change(it) }, modifier.fillMaxWidth(),
        enabled = enabled, singleLine = true, label = { Text("HTTPS server address") },
        isError = error != null,
        supportingText = error?.let { message -> { Text(message) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        shape = MaterialTheme.shapes.small,
    )
}
