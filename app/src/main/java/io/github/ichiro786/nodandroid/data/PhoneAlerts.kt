package io.github.ichiro786.nodandroid.data

import android.app.*
import android.app.job.*
import android.content.*
import io.github.ichiro786.nodandroid.MainActivity
import io.github.ichiro786.nodandroid.R
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*

internal const val NEEDS = "nod_needs_you"
internal const val DONE = "nod_task_done"
internal const val ERRORS = "nod_errors"
internal const val ONGOING = "nod_ongoing"

internal data class Alert(val key: String, val channel: String, val task: String? = null, val bot: String? = null)

internal fun alerts(tasks: List<Task>, messages: List<Message>, ongoing: Boolean): List<Alert> {
    val approvals = messages.filter { it.approval?.state == "pending" }.map {
        Alert("approval:${it.interaction?.id ?: it.approval?.id}", NEEDS, bot = it.botId)
    }
    return (approvals + tasks.mapNotNull {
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

    fun clear() {
        jobs.cancel(734)
        manager.cancelAll()
        prefs.edit().clear().apply()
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
                home.messages.any { tag == "approval:${it.interaction?.id ?: it.approval?.id}" }
        }.forEach { manager.cancel(it.tag, it.id) }
    }

    fun reconcile(items: List<Alert>, silent: Boolean) {
        if (!enabled || !allowed) return
        val current = items.map { it.key }.toSet()
        manager.activeNotifications.filter { it.tag !in current }.forEach { manager.cancel(it.tag, it.id) }
        val seen = prefs.getString("seen", "").orEmpty().lines().filter(String::isNotEmpty).toMutableList()
        for (item in items.take(200)) {
            if (item.key in seen) continue
            seen.add(0, item.key)
            if (!silent) post(item)
        }
        prefs.edit().putString("seen", seen.take(200).joinToString("\n")).apply()
    }

    private fun post(item: Alert) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("nod.alert." + item.key)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("generation", generation).putExtra("task", item.task).putExtra("bot", item.bot)
        val tap = PendingIntent.getActivity(context, item.key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun builder() = Notification.Builder(context, item.channel)
            .setSmallIcon(R.drawable.nod_logo).setContentTitle("Nod")
        val text = when (item.channel) {
            NEEDS -> "Nod needs your attention"
            DONE -> "A task finished"
            ONGOING -> "A task is running"
            else -> "A task needs review"
        }
        val notification = builder().setContentText(text).setContentIntent(tap).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(builder().setContentText("Open Nod for an update").build()).build()
        manager.notify(item.key, 1, notification)
    }
}

class AlertJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.Main).launch {
            try {
                val local = PhoneAlerts(applicationContext)
                val generation = local.generation ?: return@launch
                if (!local.enabled || !local.allowed) return@launch
                val pair = PairingStore(applicationContext).load()?.first ?: return@launch
                val client = NodApi(pair)
                val settings = client.get<PhonePreferences>("preferences")
                val snapshot = client.get<Snapshot>("state")
                val tasks = client.get<List<Task>>("tasks")
                val since = Instant.ofEpochMilli(local.prefs.getLong("since", Long.MAX_VALUE))
                val items = alerts(tasks.filter {
                    it.status !in listOf("done", "failed", "error") ||
                        runCatching { Instant.parse(it.updatedAt) >= since }.getOrDefault(false)
                }, snapshot.messages.filter { it.id !in snapshot.hiddenMessageIds }, local.prefs.getBoolean("ongoing", false))
                if (local.generation == generation) {
                    val visible = (application as NodApplication).repository.isVisible
                    local.reconcile(items, visible || settings.quiet(Instant.now()))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An unreachable computer is not a task failure. Retry on the next periodic run.
            } finally {
                if (isActive) jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }
}
