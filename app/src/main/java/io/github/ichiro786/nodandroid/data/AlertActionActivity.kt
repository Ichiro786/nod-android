package io.github.ichiro786.nodandroid.data

import android.app.NotificationManager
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
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** Non-exported. A notification can open a review, never submit an answer. */
class AlertActionActivity : ComponentActivity() {
    private val local by lazy { PhoneAlerts(applicationContext) }

    private fun current() = local.enabled && local.allowed && PushConfig.available(this) &&
        local.generation?.let { it == intent.getStringExtra("generation") } == true

    private data class Review(val thread: String, val cleared: String?, val card: Message, val name: String)

    private suspend fun NodApi.loadReview(action: AlertAction): Review {
        check(current())
        val bot = intent.getStringExtra("bot")
        val state = get<Snapshot>("state")
        val target = bot?.let { id ->
            require(wireUuid.matches(id))
            state.bots.single { it.id == id }
        }
        val page = if (bot == null) state.messages else get<Page>("bots/$bot/messages").messages
        val card = checkNotNull(state.reviewCard(bot, page, intent.getStringExtra("message"),
            intent.getStringExtra("key"), action))
        check(current())
        return Review(state.threadId, state.chatClearedAt, card, target?.name ?: "Nod")
    }

    private suspend fun NodApi.submit(review: Review, action: AlertAction, text: String) {
        check(review == loadReview(action))
        val card = review.card
        val home = Home(botId = card.botId, thread = review.thread, cleared = review.cleared)
        val payload = if (action == AlertAction.Reply) {
            require(text.safeAlertReply())
            home.payload(text.trim(), UUID.randomUUID().toString(), card.id) {
                putJsonObject("questionAnswer") { put("custom", true) }
            }
        } else {
            val approval = checkNotNull(card.approval)
            val yes = action == AlertAction.Approve
            home.payload(approval.label(yes), approval.clientId(card.id, yes), card.id) {
                putJsonObject("approvalAnswer") {
                    put("approvalId", approval.id)
                    put("approved", yes)
                }
            }
        }
        check(current() && pair.safeInput(payload.toString()))
        request("messages", payload)
        if (current()) {
            getSystemService(NotificationManager::class.java)?.cancel(intent.getStringExtra("key"), 1)
            (application as NodApplication).repository.refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val action = AlertAction.entries.find { it.name == intent.getStringExtra("choice") }
        if (action == null || !current()) return finish()
        setContent {
            NodTheme(Appearance(), isSystemInDarkTheme()) {
                var review by remember { mutableStateOf<Review?>(null) }
                var client by remember { mutableStateOf<NodApi?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var sending by remember { mutableStateOf(false) }
                var text by remember { mutableStateOf("") }
                val scope = rememberCoroutineScope()
                LaunchedEffect(Unit) {
                    try {
                        val api = NodApi(checkNotNull(PairingStore(applicationContext).load()).first)
                        review = api.loadReview(action)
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
                            Text(listOfNotNull(preview.name, card.speakerName, card.approval?.app).joinToString(" · "),
                                style = MaterialTheme.typography.titleMedium)
                            Surface(shape = MaterialTheme.shapes.extraLarge,
                                color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val approval = card.approval
                                    if (approval != null) {
                                        Text(approval.title, style = MaterialTheme.typography.titleLarge)
                                        approval.cardQuestion?.let { Text(it) }
                                        approval.fields.orEmpty().forEach { Text("${it.label} · ${it.value}") }
                                        Text(approval.body.orEmpty())
                                    } else {
                                        Text(card.text)
                                        card.answerChoices?.options?.forEach { Text(it.caption) }
                                    }
                                }
                            }
                            if (action == AlertAction.Reply) {
                                OutlinedTextField(text, { text = it }, enabled = !sending,
                                    label = { Text("Your reply") }, modifier = Modifier.fillMaxWidth())
                                Text("Keep passwords, payments and codes on your computer.")
                            }
                            Button(onClick = {
                                sending = true
                                scope.launch {
                                    try {
                                        checkNotNull(client).submit(preview, action, text)
                                        finish()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        error = "Couldn’t confirm the result. Check the chat before trying again."
                                    }
                                }
                            }, enabled = !sending && (action != AlertAction.Reply || text.safeAlertReply()),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text(if (sending) "Checking…" else if (action == AlertAction.Reply) "Send reply" else action.name)
                            }
                        }
                        TextButton({ finish() }, Modifier.heightIn(min = 48.dp)) { Text("Close") }
                    }
                }
            }
        }
    }
}
