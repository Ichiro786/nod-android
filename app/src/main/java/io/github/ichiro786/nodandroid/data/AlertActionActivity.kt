package io.github.ichiro786.nodandroid.data

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.ui.theme.NodTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Non-exported. Opens an approval review. Only a tap here, after a fresh check, can submit the decision. */
class AlertActionActivity : ComponentActivity() {
    private val local by lazy { PhoneAlerts(applicationContext) }
    private val target by lazy { AlertTarget.parse(intent.action)?.takeIf { it.action != AlertAction.Reply } }

    private fun current() = local.enabled && local.allowed && target?.let { it.generation == local.generation } == true

    private suspend fun NodApi.submit(target: AlertTarget, review: AlertReview) {
        submitAlert(target, reviewed = review.card, current = { current() })
        if (current()) {
            local.dismiss(target.key)
            (application as NodApplication).repository.refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val target = target
        if (target == null || !current()) return finish()
        setContent {
            NodTheme(Appearance(), isSystemInDarkTheme()) {
                var review by remember { mutableStateOf<AlertReview?>(null) }
                var client by remember { mutableStateOf<NodApi?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var sending by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                LaunchedEffect(Unit) {
                    try {
                        val api = NodApi(checkNotNull(PairingStore(applicationContext).load()).first)
                        val loaded = api.loadAlert(target)
                        check(current())
                        review = loaded
                        client = api
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = "Can’t verify this request. Check the latest chat."
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                        .padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Review with Nod", style = MaterialTheme.typography.headlineMedium)
                        val preview = review
                        if (error != null) Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        else if (preview == null) CircularProgressIndicator()
                        else {
                            val card = preview.card
                            Text(listOfNotNull(preview.speaker, card.speakerName, card.approval?.app?.ifBlank { null }).joinToString(" · "),
                                style = MaterialTheme.typography.titleMedium)
                            Surface(shape = MaterialTheme.shapes.extraLarge,
                                color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val approval = card.approval
                                    if (approval != null) {
                                        Text(approval.title, style = MaterialTheme.typography.titleLarge)
                                        approval.cardQuestion?.let { Text(it) }
                                        approval.fields.orEmpty().forEach { Text("${it.label} · ${it.value}") }
                                        approval.body?.let { Text(it) }
                                        // Tool questions can arrive with nothing but this text.
                                        card.text.takeIf { it.isNotBlank() && it != approval.body && it != approval.cardQuestion }?.let { Text(it) }
                                    }
                                }
                            }
                            if (card.approval?.questionOnly == true) Text(io.github.ichiro786.nodandroid.ui.screens.questionDisclosure,
                                style = MaterialTheme.typography.bodySmall)
                            Button(onClick = {
                                sending = true
                                scope.launch {
                                    try {
                                        checkNotNull(client).submit(target, preview)
                                        finish()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        error = "Couldn’t confirm the result. Check the chat before trying again."
                                    }
                                }
                            }, enabled = !sending,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text(if (sending) "Checking…" else card.approval?.label(target.action == AlertAction.Approve).orEmpty())
                            }
                        }
                        TextButton({ finish() }, Modifier.heightIn(min = 48.dp)) { Text("Close") }
                    }
                }
            }
        }
    }
}
