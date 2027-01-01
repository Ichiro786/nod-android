package io.github.ichiro786.nodandroid.data

import android.app.KeyguardManager
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.*

/** Non-exported. Sends one inline reply after checking its exact target against the paired computer again. */
class AlertReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val target = AlertTarget.parse(intent.action)?.takeIf { it.action == AlertAction.Reply } ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(AlertReplyText)?.toString() ?: return
        val app = context.applicationContext
        val local = PhoneAlerts(app)
        fun current() = local.enabled && local.allowed && local.generation == target.generation
        if (!current() || !local.isPosted(target.key)) return
        // Android 12+ enforces this on the action itself. Older versions can offer Reply on the lock screen.
        if (app.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false)
            return local.status(target, "Unlock your phone and open Nod to reply")
        if (!text.safeAlertReply()) return local.status(target, "That reply wasn’t sent. Open Nod to answer.")
        local.status(target, "Sending your reply…")
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        // Requests block their thread, so wait on them from outside. Cancelling still stops a send that has not begun.
        val send = scope.async {
            val pair = checkNotNull(PairingStore(app).load()).first
            NodApi(pair).submitAlert(target, text, current = ::current)
        }
        scope.launch {
            try {
                withTimeout(40_000) { send.await() }
                if (current()) {
                    local.status(target, "Reply sent")
                    (app as? NodApplication)?.repository?.refresh()
                    // Let the shade settle its reply field before the notification goes away.
                    delay(2_000)
                    if (current()) local.dismiss(target.key)
                }
            } catch (_: Exception) {
                // The request may have reached the computer. Never offer an automatic resend.
                local.status(target, "Couldn’t confirm your reply. Check the chat before trying again.")
            } finally {
                send.cancel()
                pending.finish()
            }
        }
    }
}
