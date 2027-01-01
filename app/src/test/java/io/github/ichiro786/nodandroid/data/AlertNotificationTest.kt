package io.github.ichiro786.nodandroid.data

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Build
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AlertNotificationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun token(name: String, flags: Int = PendingIntent.FLAG_IMMUTABLE) =
        PendingIntent.getBroadcast(context, 0, Intent(name).setPackage(context.packageName), flags)

    private val review = Alert("key", NEEDS, title = "Private sender", body = "Private details",
        actions = listOf(AlertAction.Approve, AlertAction.Decline),
        approveLabel = "Allow once", declineLabel = "Skip this step")

    private fun assertPrivate(notification: Notification) {
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        val publicVersion = requireNotNull(notification.publicVersion)
        assertEquals("Nod", publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertEquals("Open Nod for an update", publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertFalse(publicVersion.extras.containsKey(Notification.EXTRA_BIG_TEXT))
        assertFalse(publicVersion.extras.containsKey(Notification.EXTRA_MESSAGES))
        assertTrue(publicVersion.actions.isNullOrEmpty())
        assertNull(publicVersion.contentIntent)
        if (Build.VERSION.SDK_INT >= 29) {
            assertFalse(publicVersion.allowSystemGeneratedContextualActions)
            assertFalse(notification.allowSystemGeneratedContextualActions)
        }
    }

    @Test fun reviewUsesActualLabelsAndBoundIntents() {
        val tap = token("tap")
        val notification = context.alertNotification(review, tap) { token(it.name) }
        assertPrivate(notification)
        assertEquals(tap, notification.contentIntent)
        assertEquals(NEEDS, notification.channelId)
        assertEquals(review.title, notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertEquals(review.body, notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertEquals(listOf("Allow once", "Skip this step"), notification.actions.map { it.title })
        assertEquals(review.actions.map { token(it.name) }, notification.actions.map { it.actionIntent })
        notification.actions.forEach {
            assertTrue(it.isAuthenticationRequired)
            assertFalse(it.allowGeneratedReplies)
            assertTrue(it.remoteInputs.isNullOrEmpty())
        }
    }

    @Test fun unavailableActionsAreOmitted() {
        val notification = context.alertNotification(review, token("tap")) {
            if (it == AlertAction.Decline) token("decline") else null
        }
        assertEquals(review.declineLabel, notification.actions.single().title)
        assertTrue(context.alertNotification(review, token("tap")) { null }.actions.isNullOrEmpty())
    }

    @Test fun terminalPreviewUsesOngoingBigTextThenNormalMessaging() {
        val item = Alert("reply:$messageUuid", DONE, body = "Here is the list", messaging = true)
        val live = context.alertNotification(item, token("tap"), LivePhase("Replied")) { null }
        assertPrivate(live)
        assertEquals(ONGOING, live.channelId)
        assertTrue(live.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(item.key, live.extras.getString(LiveKey))
        assertFalse(live.extras.containsKey(PromotionExtra))
        assertTrue(live.timeoutAfter in 1..5_000)
        val needs = context.alertNotification(review, token("tap"), LivePhase("Needs you")) { token(it.name) }
        assertEquals(0, needs.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertEquals(0L, needs.timeoutAfter)
        assertEquals(2, needs.actions.size)
        assertEquals(item.body, live.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        val final = context.alertNotification(item, token("tap")) { null }
        assertEquals(DONE, final.channelId)
        assertEquals(0, final.flags and Notification.FLAG_ONGOING_EVENT)
        assertTrue(final.extras.containsKey(Notification.EXTRA_MESSAGES))
    }

    @Test fun singleChoiceQuestionsOfferTheirOwnWords() {
        val ask = review.copy(actions = listOf(AlertAction.Reply), choices = listOf("Now", "Later"))
        val input = context.alertNotification(ask, token("tap")) { token("reply", PendingIntent.FLAG_MUTABLE) }.actions.single().remoteInputs.single()
        assertEquals(listOf("Now", "Later"), input.choices.map { it.toString() })
        assertTrue(input.allowFreeFormInput)
    }

    @Suppress("DEPRECATION")
    @Test @Config(sdk = [26, 33])
    fun messageHasSenderAndFreeFormReplyOnly() {
        val item = review.copy(messaging = true, actions = listOf(AlertAction.Reply))
        val reply = token("reply", if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val notification = context.alertNotification(item, token("tap")) { reply }
        assertPrivate(notification)
        val message = notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES)!!.single() as Bundle
        assertEquals(item.title, message.getCharSequence("sender"))
        assertEquals(item.body, message.getCharSequence("text"))
        val action = notification.actions.single()
        assertEquals(reply, action.actionIntent)
        assertEquals("Reply", action.title)
        assertFalse(action.allowGeneratedReplies)
        if (Build.VERSION.SDK_INT >= 31) assertTrue(action.isAuthenticationRequired)
        val input = requireNotNull(action.remoteInputs).single()
        assertEquals("nod.reply", input.resultKey)
        assertTrue(input.allowFreeFormInput)
        assertTrue(input.choices.isNullOrEmpty())
        val result = Intent()
        RemoteInput.addResultsToIntent(arrayOf(input), result, Bundle().apply { putCharSequence(AlertReplyText, "Yes") })
        assertEquals("Yes", RemoteInput.getResultsFromIntent(result)?.getCharSequence(AlertReplyText))
    }
}
