package io.github.ichiro786.nodandroid.ui.screens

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
    var result by remember(trust) { mutableStateOf<String?>(null) }
    if (chat) DropdownMenuItem({ Text("Save login to vault") }, { show = true }, enabled = enabled)
    else FilledTonalButton({ show = true; result = null }, enabled = enabled) { Text("Add login") }
    result?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    if (!show) return
    val action = rememberWorkAction()
    val resolver = LocalContext.current.contentResolver
    var label by remember { mutableStateOf("") }
    var site by remember { mutableStateOf("https://") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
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
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        password = ""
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
            val login = loginPayload(label, site, user, password)
            if (login == null) ModelHint("Enter a name, an HTTPS origin without a path and the password.")
            BiometricButton("Save login", enabled && !action.busy && login != null) {
                if (login != null) action.perform("Couldn’t confirm the save. Check the vault before trying again.") {
                    trust.saveLogin(login)
                    result = "Saved to vault"
                    close()
                    reload()
                }
            }
            OutlinedButton({
                runCatching { picker.launch(arrayOf("application/json")) }
                    .onFailure { action.error = "No file picker available." }
            }, enabled = !action.busy && password.isEmpty()) { Text("Import login JSON") }
        } else {
            val rows = imported.objects("logins")
            Text("${rows.size} logins", style = MaterialTheme.typography.titleLarge)
            ModelHint(rows.mapNotNull { it.text("origin") }.distinct().take(4).joinToString(" · "))
            BiometricButton("Import logins", enabled && !action.busy) {
                action.perform("Couldn’t confirm import. Refresh your vault.") {
                    val report = trust.importLogins(imported)
                    result = "${report.imported} added · ${report.existing} existing · ${report.skipped} skipped"
                    close()
                    reload()
                }
            }
        }
        WorkError(action.error)
        TextButton(close) { Text("Cancel") }
    }
}

@Composable
internal fun PaymentCard(request: Verification, api: NodApi, refresh: Int) {
    val id = request.id?.takeIf(wireUuid::matches)
    if (id == null || request.kind != "payment") {
        ChatNotice(paymentNotice)
        return
    }
    val read = workRead(api to id, refresh) {
        val path = "payment-requests/$id"
        val status = api.get<JsonObject>("$path/status").text("status")
        status to if (status == "pending") api.get<PaymentDetails>(path) else null
    }
    Panel {
        Text("Spending check-in", style = MaterialTheme.typography.labelLarge)
        val state = read.value?.first
        Text(when (state) {
            "pending" -> "Waiting for your confirmation"
            "entering" -> "Nod is entering the details"
            "expired" -> "Request expired"
            null -> if (read.error) "Status unavailable" else "Checking status…"
            else -> "Review this payment on your computer"
        })
        read.value?.second?.let {
            Text(it.amount, style = MaterialTheme.typography.headlineLarge)
            Text(it.origin)
            Text(it.card, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state == "pending") Text("Confirm on your computer. Never type a card security code in chat.")
        WorkError(if (read.error) "Payment status unavailable." else null) { read.retry++ }
    }
}
