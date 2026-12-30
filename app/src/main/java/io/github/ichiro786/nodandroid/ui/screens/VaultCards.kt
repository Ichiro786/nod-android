@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.delay

private const val RevealMs = 30_000L
private const val ClipLabel = "Nod vault"

/** Marked sensitive, so the keyboard and clipboard preview hide it, and taken back after a minute if it is still ours. */
private fun copySecret(context: Context, value: String) {
    val board = context.applicationContext.getSystemService(ClipboardManager::class.java) ?: return
    board.setPrimaryClip(ClipData.newPlainText(ClipLabel, value).apply {
        description.extras = PersistableBundle().apply {
            putBoolean(if (android.os.Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
    })
    Handler(Looper.getMainLooper()).postDelayed({
        if (android.os.Build.VERSION.SDK_INT >= 28 && board.primaryClipDescription?.label == ClipLabel) board.clearPrimaryClip()
    }, 60_000)
}

/** One saved login or card. Everything private is masked until the owner's fingerprint, and gone again when they look away. */
@Composable
internal fun VaultItem(
    entry: VaultStatus,
    trust: TrustRepository,
    online: Boolean,
    changed: () -> Unit,
    close: () -> Unit,
    icon: ByteArray? = null,
) {
    val context = LocalContext.current
    val action = rememberWorkAction()
    val read = workRead(trust to entry.id, online) { trust.vaultDetails(entry.id) }
    var secret by remember(entry.id) { mutableStateOf<VaultSecret?>(null) }
    var editing by remember(entry.id) { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val card = entry.kind == "card"
    val details = read.value
    var session by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session++; secret = null; editing = false; removing = false }
    LaunchedEffect(secret) { if (secret != null) { delay(RevealMs); secret = null } }
    if (editing && details != null) {
        VaultEdit(details, trust, online, { editing = false }) { editing = false; read.retry++; changed() }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (card) CardFace(entry, details, secret) else LoginFace(entry, details, secret, icon)
        vaultWarning(entry.kind, details?.expiryMonth, details?.expiryYear, details?.updatedAt)?.let { warning ->
            val urgent = warning == VaultWarning.Expired
            Text(warning.words(), Modifier.fillMaxWidth().background(if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                MaterialTheme.shapes.large).padding(16.dp), color = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer)
        }
        if (read.error && details == null) WorkError("Couldn’t open this entry.") { read.retry++ }
        WorkError(action.error)
        val shown = secret
        if (shown != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ copySecret(context, shown.value) }) { Text(if (card) "Copy number" else "Copy password") }
                TextButton({ secret = null }) { Text("Hide") }
            }
            Text("Hides by itself after 30 seconds, or when you leave the app.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        } else if (details != null && (card || details.hasPassword)) {
            BiometricButton(if (card) "Show card number" else "Show password", online && !action.busy, cancelledText = "Verification cancelled. Nothing was shown.") {
                val authorized = session
                action.perform("Couldn’t show it. Check the connection and try again.") {
                    val result = if (card) trust.cardNumber(entry.id) else trust.password(entry.id)
                    if (session == authorized) secret = result
                }
            }
            Text("Your computer records each time it is shown.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ secret = null; editing = true }, enabled = online && details != null && !action.busy) { Text("Edit") }
            TextButton({ removing = true }, enabled = online && !action.busy) { Text("Remove", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (removing) TrustConfirm("Remove ${entry.displayTitle}?", "Nod can’t use it any more. This can’t be undone.", "Remove", { removing = false }) {
        removing = false
        action.perform("Couldn’t confirm the removal. Refresh the vault to check.") { trust.removeVault(entry.id); changed(); close() }
    }
}

@Composable
private fun Hidden(text: String?, secret: VaultSecret?, mask: String) {
    // Mask synchronously. No outgoing animation or accessibility node retains the value.
    Text(if (secret == null) mask else text ?: secret.value, Modifier.clearAndSetSemantics {
        contentDescription = if (secret == null) "Hidden" else "Revealed"
    }, style = NodMono.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize))
}

@Composable
private fun Field(label: String, value: String?, ink: Color) {
    if (value.isNullOrBlank()) return
    Column { Text(label, color = ink.copy(alpha = .75f), style = MaterialTheme.typography.labelMedium); Text(value, color = ink, style = MaterialTheme.typography.bodyLarge) }
}

/** A card looks like one: its number, name and expiry where a real card has them. */
@Composable
private fun CardFace(entry: VaultStatus, details: VaultDetails?, secret: VaultSecret?) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onPrimaryContainer
    Surface(Modifier.fillMaxWidth().aspectRatio(1.7f), shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer, contentColor = ink) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(entry.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(entry.brand.orEmpty(), style = MaterialTheme.typography.titleMedium)
            }
            Hidden(secret?.let { groupedCard(it.value) }, secret, "•••• •••• •••• ${entry.last4 ?: "••••"}")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Field("Name", details?.cardholder, ink)
                Field("Expires", details?.expiryMonth?.let { "%02d/%02d".format(it, (details.expiryYear ?: 0) % 100) }, ink)
            }
        }
    }
}

@Composable
private fun LoginFace(entry: VaultStatus, details: VaultDetails?, secret: VaultSecret?, icon: ByteArray? = null) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSecondaryContainer
    val bitmap = rememberVaultIconBitmap(icon)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.secondaryContainer, contentColor = ink) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.size(24.dp))
                else Icon(NodIcons.Key, null)
                Text((details?.origin ?: entry.origin).orEmpty().removePrefix("https://"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
            Field(details?.identifierLabel ?: "Username", details?.username, ink)
            Column {
                Text("Password", color = ink.copy(alpha = .75f), style = MaterialTheme.typography.labelMedium)
                if (details?.hasPassword == false) Text("None saved", style = MaterialTheme.typography.bodyLarge) else Hidden(null, secret, "••••••••••")
            }
            if (details?.hasAuthenticator == true) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lock, null, Modifier.size(18.dp))
                Text("Nod can also enter its one-time codes", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun VaultEdit(details: VaultDetails, trust: TrustRepository, online: Boolean, cancel: () -> Unit, saved: () -> Unit) {
    val action = rememberWorkAction()
    var label by remember { mutableStateOf(details.label) }
    var username by remember { mutableStateOf(details.username.orEmpty()) }
    var holder by remember { mutableStateOf(details.cardholder.orEmpty()) }
    var expiry by remember { mutableStateOf(details.expiryMonth?.let { "%02d/%02d".format(it, (details.expiryYear ?: 0) % 100) }.orEmpty()) }
    var private by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var clearAuthenticator by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        private = ""
        code = ""
    }
    val card = details.kind == "card"
    val body = if (card) cardPayload(label, holder, private, expiry, existing = true)
        else loginUpdate(label, username, private, code, clearAuthenticator)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModelInput("Name", label, !action.busy) { label = it.take(100) }
        if (card) {
            ModelInput("Name on card", holder, !action.busy) { holder = it.take(200) }
            ModelInput("Expires, MM/YY", expiry, !action.busy) { expiry = it.take(7) }
            ConnectionSecret(private, { private = it.take(40) }, "New card number, blank keeps the old one", !action.busy)
        } else {
            ModelInput(details.identifierLabel ?: "Username", username, !action.busy) { username = it }
            ConnectionSecret(private, { private = it }, "New password, blank keeps the old one", !action.busy)
            if (!clearAuthenticator) {
                ConnectionSecret(code, { code = it.take(2048) }, "Authenticator key, blank keeps the old one", !action.busy)
                if (code.isNotBlank() && !isValidAuthenticatorKey(code)) {
                    ModelHint("Enter a valid setup key or otpauth://totp/ link.")
                }
            }
            if (details.hasAuthenticator) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(clearAuthenticator, {
                        clearAuthenticator = it
                        if (it) code = ""
                    }, enabled = !action.busy)
                    Text("Remove saved authenticator key", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        BiometricButton("Save changes", online && !action.busy && body != null) {
            if (body != null) {
                private = ""
                code = ""
                action.perform("Couldn’t confirm the change. Check the entry before trying again.") { trust.updateVault(details.id, body); saved() }
            }
        }
        WorkError(action.error)
        TextButton(cancel) { Text("Cancel") }
    }
}

/** Adding a payment card. The security code is never asked for: the host doesn't keep one. */
@Composable
internal fun VaultCardForm(trust: TrustRepository, enabled: Boolean, close: () -> Unit, saved: () -> Unit) {
    val action = rememberWorkAction()
    var label by remember { mutableStateOf("") }
    var holder by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { number = "" }
    ConnectionForm("Add a payment card", close, secure = true) {
        ModelHint("Sent directly to your paired computer. Never sent in a message. Nod asks before each payment and never saves the security code.")
        ModelInput("Card name", label, !action.busy) { label = it.take(100) }
        ConnectionSecret(number, { number = it.take(40) }, "Card number", !action.busy)
        ModelInput("Name on card", holder, !action.busy) { holder = it.take(200) }
        ModelInput("Expires, MM/YY", expiry, !action.busy) { expiry = it.take(7) }
        val body = cardPayload(label, holder, number, expiry, existing = false)
        if (body == null) ModelHint("Enter a name, a valid card number, the name on the card and a date that hasn’t passed.")
        BiometricButton("Save card", enabled && !action.busy && body != null) {
            if (body != null) {
                number = ""
                action.perform("Couldn’t confirm the save. Check the vault before trying again.") { trust.saveCard(body); close(); saved() }
            }
        }
        WorkError(action.error)
        TextButton(close) { Text("Cancel") }
    }
}
