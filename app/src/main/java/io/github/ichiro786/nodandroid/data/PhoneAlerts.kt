package io.github.ichiro786.nodandroid.data

import android.app.*
import android.app.job.*
import android.content.*
import io.github.ichiro786.nodandroid.MainActivity
import android.os.Build
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val NEEDS = "nod_needs_you"
internal const val DONE = "nod_task_done"
internal const val ERRORS = "nod_errors"
internal const val ONGOING = "nod_ongoing"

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
    /** On with alerts unless the owner turns it off. */
    val liveChosen get() = prefs.getBoolean("ongoing", true)
    val liveEnabled get() = enabled && liveChosen
    val promotionAllowed get() = Build.VERSION.SDK_INT >= 36 && runCatching { manager.canPostPromotedNotifications() }.getOrDefault(false)
    private fun liveKey() = manager.activeNotifications.firstOrNull { it.id == LiveId && it.tag == null }
        ?.notification?.extras?.getString(LiveKey)?.takeUnless { it == "transfer" }

    fun setLive(enabled: Boolean) {
        prefs.edit().putBoolean("ongoing", enabled).apply()
        if (!enabled && liveKey() != null) manager.cancel(LiveId)
    }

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
        val items = alerts(home.tasks, home.messages, liveChosen)
        // Mark the exact reply, not its turn: the same turn may still finish with another message.
        val replies = home.messages.filter { it.role == "assistant" }.takeLast(50).map { "reply:${it.id}" }
        val keys = (items.map { it.key } + replies).toSet()
        remember(keys)
        if (liveKey() in keys) manager.cancel(LiveId)
        manager.activeNotifications.filter { posted ->
            val tag = posted.tag ?: return@filter false
            tag in keys || home.tasks.any { tag.startsWith("task:${it.id}:") } ||
                home.messages.any { tag == "question:${it.id}" || tag == "approval:${it.interaction?.id ?: it.approval?.id}" }
        }.forEach { manager.cancel(it.tag, it.id) }
    }

    private fun seen() = prefs.getString("seen", "").orEmpty().lines().filter(String::isNotEmpty)
    private fun remember(keys: Collection<String>) =
        prefs.edit().putString("seen", (keys + seen()).distinct().take(800).joinToString("\n")).apply()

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
        val pages = linkedMapOf<String?, List<Message>>(null to state.alertPage(null, state.messages))
        for (bot in state.bots.distinctBy { it.id }) {
            if (!wireUuid.matches(bot.id)) continue
            pages[bot.id] = state.alertPage(bot.id, client.get<Page>("bots/${bot.id}/messages").messages)
        }
        val since = Instant.ofEpochMilli(prefs.getLong("since", Long.MAX_VALUE))
        val items = alerts(tasks.filter {
            it.status !in listOf("done", "failed", "error") ||
                runCatching { Instant.parse(it.updatedAt) >= since }.getOrDefault(false)
        }, pages.values.flatten(), liveChosen) +
            pages.mapNotNull { (bot, page) -> state.completedReply(bot, page, since) }
        if (generation != session || !enabled || !allowed) return
        val repository = (context.applicationContext as NodApplication).repository
        val quiet = settings.quiet(Instant.now())
        // A reply stays posted while it is still the newest message in its chat.
        val latest = pages.values.mapNotNull { page -> page.lastOrNull()?.let { "reply:${it.id}" } }
        reconcile(items, latest, quiet, repository, state)
    }

    private fun reconcile(items: List<Alert>, latest: List<String>, silent: Boolean, repository: NodRepository, state: Snapshot) {
        val current = items.flatMap { it.keys }.toSet() + latest
        val stale = manager.activeNotifications.filter { it.tag != null && it.tag !in current }
        val seen = seen().toMutableSet()
        val added = mutableListOf<String>()
        val active = liveKey()
        if (active != null && active !in current) manager.cancel(LiveId)
        val canUseSlot = !repository.home.value.syncReply
        var slotFree = canUseSlot && (active == null || active !in current)
        for (item in items.preferredAlerts().take(200)) {
            // A task and its reply share identifiers, so whichever arrives first is the only alert.
            val known = item.keys.any { it in seen }
            seen += item.keys
            added += item.keys
            if (silent || (repository.isVisible && repository.home.value.botId == item.bot)) continue
            if (item.channel == ONGOING) {
                if (liveEnabled && (slotFree || (canUseSlot && active == item.key))) {
                    post(item, state, LivePhase("Working", 1))
                    slotFree = false
                }
            } else if (!known || upgrade(item) || revised(item)) {
                if (active == item.key && canUseSlot && liveEnabled) transition(item, state)
                else if (slotFree && liveEnabled && (item.channel == NEEDS || item.task != null && active?.startsWith("task:${item.task}:") == true)) {
                    transition(item, state)
                    slotFree = false
                } else post(item, state)
            }
        }
        stale.forEach { manager.cancel(it.tag, it.id) }
        remember(added)
    }

    /** A reply that finished while the app was in the background, from the snapshot that ended it. */
    fun completed(state: Snapshot, old: Home, current: Home) {
        if (!enabled || !allowed) return
        val item = state.terminalAlert(old, current) ?: return
        val known = seen().toSet()
        if (item.keys.any { it in known } && !upgrade(item)) return
        val linked = current.tasks.filter { item.message != null && it.status == "done" && it.botId == item.bot && it.finishMessageId == item.message }
            .map { "task:${it.id}:done" }
        remember(item.keys + linked)
        if (liveEnabled) transition(item, state) else post(item, state)
    }

    // A late message may enrich a still-visible placeholder, but must never resurrect a dismissed one.
    private fun upgrade(item: Alert): Boolean {
        if (!item.messaging) return false
        val stale = manager.activeNotifications.firstOrNull {
            it.id == 1 && it.notification.extras.getBoolean("nod.placeholder") &&
                (it.tag in item.keys || item.turn != null && item.turn == it.notification.extras.getString("nod.turn"))
        } ?: return false
        if (stale.tag != item.key) manager.cancel(stale.tag, stale.id)
        return true
    }

    /** A request edited in place leaves buttons that no longer verify, so a still visible alert is posted again. */
    private fun revised(item: Alert): Boolean {
        if (item.channel != NEEDS) return false
        val posted = manager.activeNotifications.firstOrNull { it.tag == item.key && it.id == 1 || it.id == LiveId && liveKey() == item.key }
        return posted != null && posted.notification.extras.getString("nod.revision") != item.revision
    }

    private fun transition(item: Alert, state: Snapshot) {
        val phase = when (item.channel) {
            NEEDS -> LivePhase("Needs you")
            ERRORS -> LivePhase("Error")
            else -> LivePhase(if (item.task != null) "Done" else "Replied")
        }
        // The saved alert goes up at once. Deferring it would lose the reply if Android froze the process here.
        post(item, state, phase)
        if (item.channel != NEEDS) post(item, state)
    }

    fun isPosted(key: String) = liveKey() == key || manager.activeNotifications.any { it.tag == key && it.id == 1 }
    fun dismiss(key: String) {
        if (liveKey() == key) manager.cancel(LiveId)
        manager.cancel(key, 1)
    }

    /** Replaces a used Reply button. Direct reply keeps its spinner until the notification is updated. */
    fun status(target: AlertTarget, text: String) {
        if (!enabled || !allowed || generation != target.generation) return
        if (liveKey() == target.key) manager.cancel(LiveId)
        val channel = if (target.key.startsWith("question:")) NEEDS else DONE
        val item = Alert(target.key, channel, target.task, target.bot, target.message, body = text)
        val notification = context.alertNotification(item, tap(item)) { null }
        notification.flags = notification.flags or Notification.FLAG_ONLY_ALERT_ONCE
        manager.notify(item.key, 1, notification)
    }

    private fun tap(item: Alert): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("nod.alert." + item.key)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("generation", generation).putExtra("task", item.task).putExtra("bot", item.bot)
        return PendingIntent.getActivity(context, item.key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun post(item: Alert, state: Snapshot, phase: LivePhase? = null) {
        val session = generation ?: return
        val notification = context.alertNotification(item, tap(item), phase) { action ->
            item.target(state, session, action)?.let(context::alertAction)
        }
        notification.extras.putString("nod.revision", item.revision)
        if (item.channel == DONE && !item.messaging) {
            notification.extras.putBoolean("nod.placeholder", true)
            notification.extras.putString("nod.turn", item.turn)
        }
        if (phase == null) manager.notify(item.key, 1, notification) else manager.notify(LiveId, notification)
    }
}

/** Routing lives in the action, which RemoteInput's mutable fill-in cannot replace. */
internal fun Context.alertAction(target: AlertTarget): PendingIntent =
    if (target.action == AlertAction.Reply) {
        val mutable = if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        PendingIntent.getBroadcast(this, 0, Intent(this, AlertReplyReceiver::class.java).setAction(target.intentAction),
            PendingIntent.FLAG_ONE_SHOT or mutable)
    } else {
        PendingIntent.getActivity(this, 0, Intent(this, AlertActionActivity::class.java).setAction(target.intentAction),
            PendingIntent.FLAG_IMMUTABLE)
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
