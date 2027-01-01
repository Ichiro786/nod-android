package io.github.ichiro786.nodandroid.data

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.Context
import android.os.Build
import io.github.ichiro786.nodandroid.R

internal const val AlertReplyText = "nod.reply"
private const val HandoffMillis = 2_500L

internal fun Context.alertNotification(
    item: Alert,
    tap: PendingIntent,
    livePhase: LivePhase? = null,
    actionIntent: (AlertAction) -> PendingIntent?,
): Notification {
    val handoff = livePhase != null && item.channel in listOf(DONE, ERRORS)
    fun builder() = Notification.Builder(this, if (handoff) ONGOING else item.channel)
        .setSmallIcon(R.drawable.nod_status)
        .apply { if (Build.VERSION.SDK_INT >= 29) setAllowSystemGeneratedContextualActions(false) }

    val publicVersion = builder().setContentTitle("Nod").setContentText("Open Nod for an update").build()
    val notification = builder()
        .setContentTitle(item.title).setContentText(item.body)
        .setContentIntent(tap).setAutoCancel(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicVersion)
        .setStyle(if (item.messaging && livePhase == null) item.messageStyle() else Notification.BigTextStyle().bigText(item.body))

    if (livePhase != null) notification.live(this, item.key, livePhase)
    if (handoff) {
        // Android removes this brief state itself, so nothing is left behind if the process is frozen.
        notification.setTimeoutAfter(HandoffMillis)
    }
    if (!handoff) for (action in item.actions) {
        val intent = actionIntent(action) ?: continue
        val label = when (action) {
            AlertAction.Approve -> item.approveLabel
            AlertAction.Decline -> item.declineLabel
            AlertAction.Reply -> "Reply"
        }
        val button = Notification.Action.Builder(null, label, intent).setAllowGeneratedReplies(false)
        if (Build.VERSION.SDK_INT >= 31) button.setAuthenticationRequired(true)
        if (action == AlertAction.Reply) {
            button.addRemoteInput(RemoteInput.Builder(AlertReplyText).setLabel(label).setAllowFreeFormInput(true)
                .apply { if (item.choices.isNotEmpty()) setChoices(item.choices.toTypedArray()) }.build())
            if (Build.VERSION.SDK_INT >= 28) button.setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
        }
        notification.addAction(button.build())
    }
    return notification.build()
}

@Suppress("DEPRECATION")
private fun Alert.messageStyle(): Notification.MessagingStyle {
    val now = System.currentTimeMillis()
    return if (Build.VERSION.SDK_INT >= 28) {
        Notification.MessagingStyle(Person.Builder().setName("You").build())
            .addMessage(body, now, Person.Builder().setName(title).build())
    } else {
        Notification.MessagingStyle("You").addMessage(body, now, title)
    }
}
