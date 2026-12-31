package io.github.ichiro786.nodandroid.data

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.ichiro786.nodandroid.MainActivity
import io.github.ichiro786.nodandroid.R
import java.util.UUID

/** A process-local lease. Neither a stale notification nor a process restart can start a mic. */
internal class CallService : Service() {
    class Lease(
        val toggle: () -> Unit,
        val end: () -> Unit,
        val unavailable: () -> Unit,
    ) {
        val token = UUID.randomUUID().toString()
        var muted = false

        fun start(context: Context) {
            current = this
            try {
                val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Voice calls", NotificationManager.IMPORTANCE_LOW))
                check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE)
                checkNotNull(context.startForegroundService(Intent(context, CallService::class.java).putExtra(TOKEN, token)))
            } catch (_: RuntimeException) {
                failed()
            }
        }

        fun update(value: Boolean) {
            muted = value
            if (current === this) service?.promote(this)
        }

        fun stop(context: Context) {
            if (current !== this) return
            val promoted = service != null
            current = null
            service = null
            // Stopping a service before startForeground crashes the app. A launch still in flight
            // promotes itself, finds no lease and leaves.
            if (promoted) context.stopService(Intent(context, CallService::class.java))
        }

        fun failed() {
            if (current !== this) return
            current = null
            service = null
            unavailable()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val lease = current
        if (lease == null) {
            settle()
            stopSelf(startId)
        } else if (intent?.getStringExtra(TOKEN) == lease.token) {
            when (intent.action) {
                MUTE -> lease.toggle()
                END -> lease.end()
                else -> promote(lease)
            }
        }
        return START_NOT_STICKY
    }

    /** The call ended before this launch arrived. Android still requires the promised promotion. */
    private fun settle() {
        try {
            startForeground(ID, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.nod_status)
                .setContentTitle("Nod voice call").setContentText("Call ended").build())
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: RuntimeException) {
            // A stale notification action cannot promote from the background. Nothing is owed then.
        }
    }

    private fun promote(lease: Lease) {
        try {
            val immutable = PendingIntent.FLAG_IMMUTABLE
            fun action(label: String, id: String): Notification.Action {
                val intent = Intent(this, CallService::class.java).setAction(id).putExtra(TOKEN, lease.token)
                val tap = PendingIntent.getService(this, lease.token.hashCode(), intent, immutable)
                return Notification.Action.Builder(null, label, tap).build()
            }
            val open = PendingIntent.getActivity(this, ID,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), immutable)
            val notification = Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.nod_status).setContentTitle("Nod voice call")
                .setContentText(if (lease.muted) "Microphone muted" else "Call in progress")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(action(if (lease.muted) "Unmute" else "Mute", MUTE))
                .addAction(action("End", END))
            if (Build.VERSION.SDK_INT >= 31) notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            startForeground(ID, notification.build())
            service = this
        } catch (_: RuntimeException) {
            stopSelf()
            lease.failed()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        current?.end?.invoke()
        stopSelf()
    }

    override fun onDestroy() {
        if (service === this) current?.failed()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "nod_voice_calls"
        private const val ID = 736
        private const val TOKEN = "call"
        private const val MUTE = "mute"
        private const val END = "end"
        // Service entry points and the call owner both run exclusively on the main thread.
        private var current: Lease? = null
        private var service: CallService? = null
    }
}
