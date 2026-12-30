package io.github.ichiro786.nodandroid.data

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import kotlin.coroutines.resume
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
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
    override fun onNewToken(token: String) {
        val local = PhoneAlerts(this)
        if (local.remoteDevice != null) local.prefs.edit().putBoolean("refreshToken", true).apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val local = PhoneAlerts(this)
        if (!PushConfig.available(this) || !local.enabled || !local.allowed || message.notification != null ||
            !wakeAllowed(local.remoteDevice, message.data)) return
        val job = JobInfo.Builder(PushConfig.refreshJob, ComponentName(this, AlertJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(0).build()
        getSystemService(JobScheduler::class.java)?.schedule(job)
    }
}

internal val PhoneAlerts.remoteDevice get() = prefs.getString("remoteDevice", null)?.takeIf { it == generation }
internal fun wakeAllowed(device: String?, data: Map<String, String>) = device != null && wireUuid.matches(device) &&
    data == mapOf("wake" to "refresh", "deviceId" to device)

internal suspend fun PhoneAlerts.register(client: HostExtensions) {
    val device = checkNotNull(generation)
    check(enabled && allowed)
    val messaging = FirebaseMessaging.getInstance()
    val token = suspendCancellableCoroutine<String> { continuation ->
        messaging.token.addOnCompleteListener {
            if (it.isSuccessful) continuation.resume(it.result)
            else continuation.resumeWithException(IllegalStateException("Firebase token unavailable"))
        }
    }
    check(generation == device && enabled && allowed)
    client.bind(device, token)
    check(generation == device && enabled && allowed)
    prefs.edit().putString("remoteDevice", device).remove("refreshToken").apply()
    messaging.isAutoInitEnabled = true
}

internal suspend fun PhoneAlerts.revoke(client: HostExtensions) {
    val device = checkNotNull(remoteDevice)
    client.bind(device, null)
    if (generation != device) return
    prefs.edit().remove("remoteDevice").remove("refreshToken").apply()
    disableRemote()
}

/** Always invalidate the local receiver, even when the old host cannot confirm revocation. */
internal suspend fun PhoneAlerts.stopDelivery(repository: NodRepository): Boolean {
    val session = generation
    return try {
        if (remoteDevice == null) true else withTimeoutOrNull(5000L) {
            val api = checkNotNull(repository.remote)
            revoke(HostExtensions(api) { repository.home.value })
            true
        } == true
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    } finally {
        if (session == generation) clear()
    }
}
