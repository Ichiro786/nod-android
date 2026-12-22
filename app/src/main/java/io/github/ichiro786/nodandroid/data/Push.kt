package io.github.ichiro786.nodandroid.data

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

internal object PushConfig {
    const val refreshJob = 735
    fun available(context: Context) = FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }

    fun enable(context: Context, enabled: Boolean) {
        if (available(context)) FirebaseMessaging.getInstance().isAutoInitEnabled = enabled
        if (!enabled) context.getSystemService(JobScheduler::class.java)?.cancel(refreshJob)
    }
}

/** FCM data is an untrusted wake-up hint. Never read destinations, actions or notification text from it. */
class NodPushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val local = PhoneAlerts(this)
        if (!PushConfig.available(this) || !local.enabled || !local.allowed) return
        val job = JobInfo.Builder(PushConfig.refreshJob, ComponentName(this, AlertJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(0).build()
        getSystemService(JobScheduler::class.java)?.schedule(job)
    }
}
