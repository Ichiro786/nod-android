@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Add
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import io.github.ichiro786.nodandroid.ui.springUp
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonObject

@Composable
internal fun VaultActions(trust: TrustRepository, enabled: Boolean, chat: Boolean = false, reload: () -> Unit) {
    var show by remember(trust) { mutableStateOf(false) }
    var importing by remember(trust) { mutableStateOf(false) }
    var card by remember(trust) { mutableStateOf(false) }
    var result by remember(trust) { mutableStateOf<String?>(null) }
    if (chat) DropdownMenuItem({ Text("Save login to vault") }, { show = true }, enabled = enabled)
    else {
        var more by remember { mutableStateOf(false) }
        Box {
            SplitButtonLayout(
                leadingButton = { SplitButtonDefaults.LeadingButton({ show = true; result = null; importing = false }, enabled = enabled) {
                    Icon(Icons.Default.Add, null, Modifier.size(SplitButtonDefaults.LeadingIconSize)); Spacer(Modifier.size(8.dp)); Text("Add login") } },
                trailingButton = { SplitButtonDefaults.TrailingButton(more, { more = it }, enabled = enabled) { Icon(Icons.Default.KeyboardArrowDown, "More ways to add") } })
            DropdownMenu(more, { more = false }, shape = MaterialTheme.shapes.large) {
                DropdownMenuItem({ Text("Import from a file") }, { more = false; result = null; importing = true; show = true })
                DropdownMenuItem({ Text("Payment card") }, { more = false; result = null; card = true })
            }
        }
    }
    result?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    if (card) VaultCardForm(trust, enabled, { card = false }) { result = "Saved to vault"; reload() }
    if (!show) return
    val action = rememberWorkAction()
    val resolver = LocalContext.current.contentResolver
    var label by remember { mutableStateOf("") }
    var site by remember { mutableStateOf("https://") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var authenticator by remember { mutableStateOf("") }
    var batch by remember { mutableStateOf<JsonObject?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) action.perform("Choose a Nod login JSON file under 5 MB with valid HTTPS sites.") {
            batch = withContext(Dispatchers.IO) {
                val bytes = checkNotNull(resolver.openInputStream(uri)).use { stream ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(output.size() + n <= 5_000_000)
                        output.write(buffer, 0, n)
                    }
                    output.toByteArray()
                }
                checkNotNull(loginImport(bytes.decodeToString(throwOnInvalidSequence = true)))
            }
        }
    }
    val close = { show = false }
    LaunchedEffect(Unit) {
        if (importing) {
            importing = false
            runCatching { picker.launch(arrayOf("application/json")) }.onFailure { action.error = "No file picker available." }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        password = ""
        authenticator = ""
        user = ""
        batch = null
    }
    ConnectionForm("Save to your vault", close, secure = true) {
        ModelHint("Sent directly to your paired computer. Never sent in a message.")
        val imported = batch
        if (imported == null) {
            ModelInput("Login name", label, !action.busy) { label = it.take(100) }
            ModelInput("Website", site, !action.busy) { site = it }
            ModelInput("Username", user, !action.busy) { user = it }
            ConnectionSecret(password, { password = it }, "Password", !action.busy)
            ConnectionSecret(authenticator, { authenticator = it.take(2048) }, "Authenticator key (optional)", !action.busy)
            val login = loginPayload(label, site, user, password, authenticator)
            if (authenticator.isNotBlank() && !isValidAuthenticatorKey(authenticator)) {
                ModelHint("Enter a valid setup key or otpauth://totp/ link.")
            } else if (login == null) {
                ModelHint("Enter a name, an HTTPS origin without a path and the password.")
            }
            BiometricButton("Save login", enabled && !action.busy && login != null) {
                if (login != null) {
                    password = ""
                    authenticator = ""
                    action.perform("Couldn’t confirm the save. Check the vault before trying again.") {
                        trust.saveLogin(login)
                        result = "Saved to vault"
                        close()
                        reload()
                    }
                }
            }
            OutlinedButton({
                runCatching { picker.launch(arrayOf("application/json")) }
                    .onFailure { action.error = "No file picker available." }
            }, enabled = !action.busy && password.isEmpty() && authenticator.isEmpty()) { Text("Import login JSON") }
        } else {
            val rows = imported.objects("logins")
            Text("${rows.size} logins", style = MaterialTheme.typography.titleLarge)
            ModelHint(rows.mapNotNull { it.text("origin") }.distinct().take(4).joinToString(" · "))
            BiometricButton("Import logins", enabled && !action.busy) {
                action.perform("Couldn’t confirm import. Refresh your vault.") {
                    val report = trust.importLogins(imported)
                    result = buildString {
                        append("${report.imported} added · ${report.existing} existing · ${report.skipped} skipped")
                        if (report.authenticatorKeys > 0) append(" · ${report.authenticatorKeys} authenticator keys")
                    }
                    close()
                    reload()
                }
            }
        }
        WorkError(action.error)
        TextButton(close) { Text("Cancel") }
    }
}

/** What the host says happened to a payment, for the owner. Only a pending one still has its details. */
internal fun paymentState(state: String?, notEntered: Boolean = false): Pair<String, String>? = when {
    notEntered -> "Payment stopped" to "No card details were entered. Ask Nod to start again if you still want this."
    state == "entering" -> "Paying now" to "You confirmed on your computer. Nod is entering the details."
    state == "submitted" -> "Card submitted" to "Nod checks the result and carries on with the task."
    state == "uncertain" -> "The result isn’t known" to "The card may have reached the shop. Ask Nod to check the order before trying again."
    state == "expired" -> "This check-in expired" to "Nothing was paid. Ask Nod to go through the checkout again."
    else -> null
}

/**
 * A payment waiting for the owner. This phone shows it and can turn it down, and that is all: the security code is typed
 * on the computer, so there is no pay button here to promise otherwise. The host sends a total, not the items behind it.
 */
@Composable
internal fun PaymentCard(request: Verification, api: NodApi, refresh: Int, spend: TrustView?, enabled: Boolean, skip: () -> Unit, stop: () -> Unit) {
    val id = request.id?.takeIf(wireUuid::matches)
    if (id == null || request.kind != "payment") {
        ChatNotice(paymentNotice)
        return
    }
    val read = workRead(api to id, refresh) {
        val path = "payment-requests/$id"
        val answer = api.get<JsonObject>("$path/status")
        val status = answer.text("status")
        Triple(status, answer.text("notEntered") == "true", if (status == "pending") api.get<PaymentDetails>(path) else null)
    }
    val context = LocalContext.current
    val strongBiometric = remember(context) { canUseStrongBiometric(context) }
    var approving by remember(id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val settled = read.value?.let { paymentState(it.first, it.second) }
    val details = read.value?.third
    val safeDetails = details?.isSafeForApproval() == true
    if (approving && safeDetails) {
        PaymentApprovalDialog(request, api, onSettled = { read.retry++ }) { approving = false }
    }
    Surface(Modifier.fillMaxWidth().springUp("payment:$id"), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(colors.primaryContainer, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                    Icon(NodIcons.Card, null, tint = colors.onPrimaryContainer)
                }
                Column {
                    Text("Spending check-in", color = colors.primary, style = MaterialTheme.typography.titleSmall)
                    Text(when {
                        settled != null -> "Payment"
                        strongBiometric && safeDetails -> "Review before approving"
                        else -> "Finish this one on your computer"
                    }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (settled != null) {
                Text(settled.first, style = MaterialTheme.typography.headlineSmall)
                Text(settled.second, color = colors.onSurfaceVariant)
            } else if (details == null) {
                if (read.error) WorkError("Payment status unavailable.") { read.retry++ } else WorkLoading()
            } else {
                val shop = details.origin.host()
                Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                    Text("Pay ${details.amount}?", style = MaterialTheme.typography.headlineLarge)
                    Text("at $shop", style = MaterialTheme.typography.titleLarge)
                }
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row { Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(details.amount, style = NodMono.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize)) }
                        Text(details.origin, color = colors.onSurfaceVariant, style = NodMono)
                        details.destinations.filter { it != details.origin }.distinct().takeIf { it.isNotEmpty() }
                            ?.let { Text("Card details go to ${it.joinToString(", ")}", color = colors.error, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                Row(Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant, MaterialTheme.shapes.large).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Lock, null, Modifier.size(20.dp), tint = colors.tertiary)
                    Text("${details.card}, from your vault", Modifier.weight(1f))
                }
                if (strongBiometric && safeDetails) {
                    Button({ approving = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled) {
                        Icon(Icons.Default.Lock, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Approve on this phone")
                    }
                    Text("Checks your fingerprint, blocks screenshots, and never saves or copies the code. Or finish on your computer. Never type it in chat.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                } else {
                    Text(if (!safeDetails) "This payment destination can’t be approved on this phone. Finish it on your computer. Never type the code in chat."
                        else "Set up strong biometrics to approve here, or type the security code in Nod on your computer. Never type it in chat.",
                        style = MaterialTheme.typography.bodyMedium)
                }
                spend?.month?.let { month ->
                    val limit = spend.limit?.monthlyUsd?.takeIf { it > 0 }
                    if (month.spentUsd > 0 || limit != null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row { Text("Model spend this month", Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            Caption(dollars(month.spentUsd) + limit?.let { " of ${dollars(it).removeSuffix(".00")}" }.orEmpty()) }
                        if (limit != null) LinearWavyProgressIndicator({ (month.spentUsd / limit).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                    }
                }
                ConnectedActions(listOf("Skip this step" to skip, "Stop the task" to stop), enabled)
            }
        }
    }
}

private fun String.host() = runCatching { java.net.URI(this).host }.getOrNull()?.removePrefix("www.") ?: this
