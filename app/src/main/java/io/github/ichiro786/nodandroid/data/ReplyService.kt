package io.github.ichiro786.nodandroid.data

import android.app.*
import android.content.Context
import android.content.Intent
import io.github.ichiro786.nodandroid.MainActivity
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The repository owns the socket. This service protects only an owner-initiated transfer. */
internal class ReplyService : Service() {
    private val scope = MainScope()
    private var monitor: Job? = null
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        monitor?.cancel()
        try {
            val repository = (application as NodApplication).repository
            val alerts = PhoneAlerts(applicationContext)
            val manager = checkNotNull(getSystemService(NotificationManager::class.java))
            manager.createNotificationChannel(NotificationChannel(ONGOING, "Work in progress", NotificationManager.IMPORTANCE_LOW))
            val tap = PendingIntent.getActivity(this, LiveId, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
            fun update(home: Home) = home.workingAlert(alerts.liveEnabled)
            var shown = update(repository.home.value)
            startForeground(LiveId, notification(shown, tap))
            active = this
            monitor = scope.launch {
                var last = SystemClock.elapsedRealtime()
                val updates = launch {
                    repository.home.map(::update).distinctUntilChanged().conflate().collect {
                        delay((last + 2_000 - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                        val home = repository.home.value
                        val next = update(home)
                        if (home.syncReply && next != shown) {
                            runCatching { manager.notify(LiveId, notification(next, tap)) }
                            shown = next
                            last = SystemClock.elapsedRealtime()
                        }
                    }
                }
                repository.home.first { !it.syncReply }
                updates.cancel()
                finishTransfer()
                stopSelf(startId)
            }
        } catch (_: RuntimeException) {
            // Some devices deny promotion even after accepting the launch.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun notification(update: Pair<Alert, LivePhase?>, tap: PendingIntent): Notification {
        val (item, phase) = update
        val notice = alertNotification(item, tap, phase) { null }
        notice.flags = (notice.flags or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_ONLY_ALERT_ONCE) and
            Notification.FLAG_AUTO_CANCEL.inv()
        return notice
    }

    private fun finishTransfer() {
        if (active !== this) return
        active = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()
    override fun onDestroy() {
        finishTransfer()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        // Main-thread only. Release the service slot before posting a snapshot-backed terminal update.
        private var active: ReplyService? = null

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, ReplyService::class.java)) }
        }

        fun completed(context: Context, state: Snapshot, old: Home, current: Home) {
            active?.finishTransfer()
            runCatching { PhoneAlerts(context.applicationContext).completed(state, old, current) }
        }
    }
}

// A quiet or disconnected host is not evidence that work ended. The background lease is bounded separately.
internal val Home.syncReply get() = !syncExpired && !stopped && connection != Connection.Unauthorized &&
    connection != Connection.Unpaired && (replying || phase == RunPhase.TimedOut || awaitingTurns.isNotEmpty() || delegated.isNotEmpty())
