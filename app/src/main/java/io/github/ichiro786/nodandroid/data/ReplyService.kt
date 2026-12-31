package io.github.ichiro786.nodandroid.data

import android.app.*
import android.content.Context
import android.content.Intent
import io.github.ichiro786.nodandroid.MainActivity
import io.github.ichiro786.nodandroid.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** The repository owns the socket. This service protects only an owner-initiated transfer. */
internal class ReplyService : Service() {
    private val scope = MainScope()
    private var monitor: Job? = null
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        monitor?.cancel()
        try {
            startForeground(TRANSFER, notification("Receiving a reply…"))
            val repository = (application as NodApplication).repository
            monitor = scope.launch {
                repository.home.first { !it.syncReply }
                stopSelf(startId)
            }
        } catch (_: RuntimeException) {
            // Some devices deny promotion even after accepting the launch.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TRANSFER = 735

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, ReplyService::class.java)) }
        }

        fun completed(context: Context, state: Snapshot, old: Home, tasks: List<Task>) {
            runCatching { PhoneAlerts(context).completed(state, old.botId, tasks) }
        }

        private fun Context.notification(text: String): Notification {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(ONGOING, "Work in progress", NotificationManager.IMPORTANCE_LOW))
            val tap = PendingIntent.getActivity(this, TRANSFER, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(this, ONGOING).setSmallIcon(R.drawable.nod_status)
                .setContentTitle("Nod").setContentText(text).setContentIntent(tap)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true).build()
        }
    }
}

// A quiet or disconnected host is not evidence that work ended. The background lease is bounded separately.
internal val Home.syncReply get() = !syncExpired && !stopped && connection != Connection.Unauthorized &&
    connection != Connection.Unpaired && (replying || phase == RunPhase.TimedOut || awaitingTurns.isNotEmpty() || delegated.isNotEmpty())
