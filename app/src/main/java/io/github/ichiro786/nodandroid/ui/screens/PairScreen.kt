package io.github.ichiro786.nodandroid.ui.screens

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodAvatar

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PairScreen(home: Home, repository: NodRepository) {
    var pairing by rememberSaveable { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val enabled = !home.pairing
    fun readLink(link: String?) {
        val pair = link?.let { Pairing.parse(it) }
        if (pair == null) {
            error = "That isn’t a valid Nod pairing link."
        } else {
            url = pair.origin
            token = pair.token
            error = null
        }
    }
    fun back() {
        if (enabled) {
            token = ""
            error = null
            pairing = false
        }
    }
    BackHandler(pairing) { back() }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                Modifier.safeDrawingPadding().widthIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (!pairing) {
                    Box(Modifier.fillMaxWidth().height(220.dp).background(colors.surfaceContainer, MaterialTheme.shapes.extraLarge)) {
                        Box(Modifier.align(Alignment.TopStart).size(100.dp).background(colors.tertiaryContainer, MaterialShapes.Sunny.toShape()))
                        Box(Modifier.align(Alignment.BottomEnd).size(90.dp).background(colors.primary, MaterialShapes.SoftBurst.toShape()))
                        NodAvatar(NodState.Idle, Modifier.align(Alignment.Center).size(146.dp))
                    }
                    Text("No nod,\nno action.", style = MaterialTheme.typography.displayMedium)
                    Text("Nod runs errands on your computer. Check progress, answer questions and approve steps from here.")
                    Text("Payments, sign-ins and vault access stay on your computer.", color = colors.onSurfaceVariant)
                    Button({ pairing = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Pair with my computer") }
                } else {
                    TextButton(::back, enabled = enabled) { Text("Back") }
                    Text("Pair with your computer", style = MaterialTheme.typography.headlineLarge)
                    Text("Scan a pairing QR code from your computer, paste a pairing link or enter your Nod server details.")
                    FilledTonalButton({
                        runCatching {
                            GmsBarcodeScanning.getClient(context).startScan()
                                .addOnSuccessListener { readLink(it.rawValue) }
                                .addOnFailureListener { error = "Scanner unavailable. Paste a link or enter details below." }
                        }.onFailure { error = "Scanner unavailable. Try manual entry." }
                    }, Modifier.fillMaxWidth().heightIn(min = 64.dp), enabled) { Text("Scan QR code") }
                    OutlinedButton({
                        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                        readLink(clip?.getItemAt(0)?.text?.toString())
                    }, Modifier.fillMaxWidth(), enabled) { Text("Paste pairing link") }
                    ServerAddress(url, enabled) { url = it }
                    OutlinedTextField(
                        token, { token = it }, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
                        label = { Text("Server token") }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    Text("Only connect to a server you trust. The token gives full access to Nod.", style = MaterialTheme.typography.bodySmall)
                    Button({
                        error = null
                        repository.pair(url, token)
                    }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled) {
                        Text(if (enabled) "Connect" else "Checking connection…")
                    }
                }
                (error ?: home.pairError)?.let { Text(it, color = colors.error) }
            }
        }
    }
}

@Composable
internal fun ServerAddress(value: String, enabled: Boolean, change: (String) -> Unit) {
    OutlinedTextField(
        value, { if (!it.contains("nodpair:", true)) change(it) }, Modifier.fillMaxWidth(),
        enabled = enabled, singleLine = true, label = { Text("HTTPS server address") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
}
