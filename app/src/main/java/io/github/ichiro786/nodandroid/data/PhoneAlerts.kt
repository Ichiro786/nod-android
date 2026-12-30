package io.github.ichiro786.nodandroid.data

import android.app.*
import android.app.job.*
import android.content.*
import io.github.ichiro786.nodandroid.MainActivity
import io.github.ichiro786.nodandroid.R
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val NEEDS = "nod_needs_you"
internal const val DONE = "nod_task_done"
internal const val ERRORS = "nod_errors"
internal const val ONGOING = "nod_ongoing"

internal enum class AlertAction { Approve, Decline, Reply }

internal fun String.safeAlertReply() = length <= MessageTextLimit && !trimStart { it.isWhitespace() || it == '\uFEFF' }.startsWith("/") &&
    safeApprovalText(this) && !paymentCodeLike(this)

internal data class Alert(
    val key: String, val channel: String, val task: String? = null, val bot: String? = null,
    val message: String? = null, val actions: List<AlertAction> = emptyList(),
)

internal fun Snapshot.pendingCards(bot: String?, page: List<Message>): List<Message> {
    val pending = pendingAnswerChoiceMessageIds?.toSet()
    return page.mapNotNull { message ->
        if (message.botId != bot || message.id in hiddenMessageIds || message.role != "assistant") return@mapNotNull null
        val current = if (pending != null && message.answerChoices != null)
            message.copy(answerChoicesPending = message.id in pending) else message
        current.takeIf { it.pending }
    }
}

internal fun Snapshot.reviewCard(
    bot: String?, page: List<Message>, id: String?, key: String?, action: AlertAction,
): Message? {
    if (verificationRequests.isNotEmpty()) return null
    val card = pendingCards(bot, page).singleOrNull { it.id == id } ?: return null
    val item = alerts(emptyList(), listOf(card), false).singleOrNull() ?: return null
    return card.takeIf { item.key == key && action in item.actions }
}

internal fun Message.alertActions(): List<AlertAction> = when {
    role != "assistant" || unsupported || computerOnly || id.isBlank() ||
        (interaction != null && interaction.status != "open") -> emptyList()
    approval != null && approval.state == "pending" && answerChoices == null ->
        listOf(AlertAction.Approve, AlertAction.Decline)
    approval == null && openQuestion && safeApprovalText(text) && answerChoices != null &&
        answerChoices.options.all { safeApprovalText(it.caption) } -> listOf(AlertAction.Reply)
    else -> emptyList()
}

internal fun alerts(tasks: List<Task>, messages: List<Message>, ongoing: Boolean): List<Alert> {
    val cards = messages.mapNotNull {
        val key = when {
            it.approval?.state == "pending" -> "approval:${it.interaction?.id ?: it.approval.id}"
            it.openQuestion && it.answerChoices != null -> "question:${it.id}"
            else -> return@mapNotNull null
        }
        Alert(key, NEEDS, bot = it.botId, message = it.id, actions = it.alertActions())
    }
    return (cards + tasks.mapNotNull {
        val channel = when (it.status) {
            "done" -> DONE
            "failed", "error" -> ERRORS
            "needs_you" -> NEEDS
            "working" -> if (ongoing) ONGOING else return@mapNotNull null
            else -> return@mapNotNull null
        }
        Alert("task:${it.id}:${it.status}", channel, it.id, it.botId)
    }).distinctBy { it.key }
}

internal fun PhonePreferences.quiet(now: Instant): Boolean {
    if (!quietHoursEnabled || quietStart == quietEnd) return false
    return runCatching {
        val time = now.atZone(ZoneId.of(timeZone?.takeIf(String::isNotBlank) ?: "UTC")).toLocalTime()
        val from = LocalTime.parse(quietStart)
        val until = LocalTime.parse(quietEnd)
        if (from < until) time >= from && time < until else time >= from || time < until
    }.getOrDefault(true)
}

internal class PhoneAlerts(private val context: Context) {
    private val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
    private val jobs = checkNotNull(context.getSystemService(JobScheduler::class.java))
    val prefs = context.getSharedPreferences("local_alerts", Context.MODE_PRIVATE)
    val enabled get() = prefs.getBoolean("enabled", false)
    val allowed get() = manager.areNotificationsEnabled()
    val generation get() = prefs.getString("generation", null)

    fun disableRemote() = PushConfig.enable(context, false)

    fun clear() {
        jobs.cancel(734)
        prefs.edit().clear().apply()
        manager.cancelAll()
        PushConfig.enable(context, false)
    }

    fun enable(): Boolean {
        if (!allowed) return false
        manager.createNotificationChannels(listOf(
            NotificationChannel(NEEDS, "Needs your nod", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(DONE, "Completed tasks", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(ERRORS, "Task errors", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(ONGOING, "Work in progress", NotificationManager.IMPORTANCE_LOW)
        ).onEach { it.lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
        val job = JobInfo.Builder(734, ComponentName(context, AlertJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(900_000L).build()
        if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) return false
        prefs.edit().putBoolean("enabled", true).putString("generation", generation ?: UUID.randomUUID().toString())
            .putLong("since", prefs.getLong("since", System.currentTimeMillis())).apply()
        return true
    }

    fun viewed(home: Home) {
        if (!enabled || !allowed || !home.online || home.refreshing) return
        val items = alerts(home.tasks, home.messages, prefs.getBoolean("ongoing", false))
        val keys = items.map { it.key }
        val seen = prefs.getString("seen", "").orEmpty().lines()
        prefs.edit().putString("seen", (keys + seen).distinct().take(200).joinToString("\n")).apply()
        manager.activeNotifications.filter { posted ->
            val tag = posted.tag ?: return@filter false
            tag in keys || home.tasks.any { tag.startsWith("task:${it.id}:") } ||
                home.messages.any { tag == "question:${it.id}" || tag == "approval:${it.interaction?.id ?: it.approval?.id}" }
        }.forEach { manager.cancel(it.tag, it.id) }
    }

    suspend fun refreshFromHost() {
        val session = generation ?: return
        if (!enabled || !allowed) return
        val client = NodApi(PairingStore(context).load()?.first ?: return)
        val settings = client.get<PhonePreferences>("preferences")
        val state = client.get<Snapshot>("state")
        if (generation == session && remoteDevice != null && prefs.getBoolean("refreshToken", false) &&
            state.configuration.offers(Extension.Push) && PushConfig.available(context)) {
            val home = Home(Connection.Connected, origin = client.pair.origin, thread = state.threadId, context = state.conversation(null))
            runCatching { register(HostExtensions(client) { home }) }
        }
        val tasks = client.get<List<Task>>("tasks")
        val cards = state.pendingCards(null, state.messages).toMutableList()
        for (bot in state.bots.distinctBy { it.id }) {
            if (!wireUuid.matches(bot.id)) continue
            val page = client.get<Page>("bots/${bot.id}/messages")
            cards += state.pendingCards(bot.id, page.messages)
        }
        val since = Instant.ofEpochMilli(prefs.getLong("since", Long.MAX_VALUE))
        val items = alerts(tasks.filter {
            it.status !in listOf("done", "failed", "error") ||
                runCatching { Instant.parse(it.updatedAt) >= since }.getOrDefault(false)
        }, cards, prefs.getBoolean("ongoing", false))
        if (generation != session || !enabled || !allowed) return
        val repository = (context.applicationContext as NodApplication).repository
        val quiet = settings.quiet(Instant.now())
        reconcile(items, quiet, repository, state.verificationRequests.isEmpty())
    }

    private fun reconcile(items: List<Alert>, silent: Boolean, repository: NodRepository, canAct: Boolean) {
        val current = items.map { it.key }.toSet()
        manager.activeNotifications.filter { it.tag != null && it.tag !in current }.forEach { manager.cancel(it.tag, it.id) }
        val seen = prefs.getString("seen", "").orEmpty().lines().filter(String::isNotEmpty).toMutableList()
        for (item in items.take(200)) {
            if (item.key in seen) continue
            seen.add(0, item.key)
            if (!silent && (!repository.isVisible || repository.home.value.botId != item.bot)) post(item, canAct)
        }
        prefs.edit().putString("seen", seen.take(200).joinToString("\n")).apply()
    }

    private fun post(item: Alert, canAct: Boolean) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("nod.alert." + item.key)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("generation", generation).putExtra("task", item.task).putExtra("bot", item.bot)
        val tap = PendingIntent.getActivity(context, item.key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun builder() = Notification.Builder(context, item.channel)
            .setSmallIcon(R.drawable.nod_status).setContentTitle("Nod")
        val text = when (item.channel) {
            NEEDS -> "Nod needs your attention"
            DONE -> "A task finished"
            ONGOING -> "A task is running"
            else -> "A task needs review"
        }
        val notification = builder().setContentText(text).setContentIntent(tap).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(builder().setContentText("Open Nod for an update").build())
        if (canAct && item.actions.isNotEmpty() && PushConfig.available(context)) {
            for (action in item.actions) {
                val review = Intent(context, AlertActionActivity::class.java)
                    .setAction("nod.alert.$generation.${item.key}.$action")
                    .putExtra("generation", generation).putExtra("bot", item.bot)
                    .putExtra("key", item.key).putExtra("message", item.message).putExtra("choice", action.name)
                val open = PendingIntent.getActivity(context, 0, review, PendingIntent.FLAG_IMMUTABLE)
                val button = Notification.Action.Builder(null, action.name, open)
                if (android.os.Build.VERSION.SDK_INT >= 31) button.setAuthenticationRequired(true)
                notification.addAction(button.build())
            }
        }
        manager.notify(item.key, 1, notification.build())
    }
}

class AlertJob : JobService() {
    private val work = mutableMapOf<Int, Job>()
    private val refresh = Mutex()
    override fun onStartJob(params: JobParameters): Boolean {
        work[params.jobId] = CoroutineScope(Dispatchers.Main).launch {
            try {
                refresh.withLock { PhoneAlerts(applicationContext).refreshFromHost() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An unreachable computer is not a task failure. Retry on the next periodic run.
            } finally {
                if (isActive) {
                    work.remove(params.jobId)
                    jobFinished(params, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work.remove(params.jobId)?.cancel()
        return false
    }
}
