package io.github.ichiro786.nodandroid.data

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import io.github.ichiro786.nodandroid.R

internal const val LiveId = 735
internal const val LiveKey = "nod.live.key"
internal const val PromotionExtra = "android.requestPromotedOngoing"

internal data class LivePhase(val chip: String, val stage: Int? = null)

internal fun RunPhase.livePhaseInfo() = when (this) {
    RunPhase.Thinking -> LivePhase("Working", 0)
    RunPhase.Tool -> LivePhase("Working", 1)
    RunPhase.Streaming -> LivePhase("Working", 2)
    RunPhase.Waiting -> LivePhase("Needs you")
    RunPhase.Done -> LivePhase("Replied")
    RunPhase.Failed -> LivePhase("Error")
    else -> LivePhase("Working")
}

internal fun Notification.Builder.live(context: Context, key: String, phase: LivePhase) {
    // Work updates stay quiet. A request for the owner must sound even when it replaces one in the same slot.
    setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(phase.chip != "Needs you")
    extras.putString(LiveKey, key)
    if (Build.VERSION.SDK_INT < 36) return
    // The builder setter requires 36.1. The platform extra also works on base 36.
    extras.putBoolean(PromotionExtra, true)
    setShortCriticalText(phase.chip)
    if (phase.chip != "Working") return
    val style = Notification.ProgressStyle().setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.nod_status))
    if (phase.stage == null) style.setProgressIndeterminate(true) else {
        // Ordinal milestones only. No estimates of time or fraction of work remaining.
        repeat(3) { style.addProgressSegment(Notification.ProgressStyle.Segment(1)) }
        for (i in 1..2) style.addProgressPoint(Notification.ProgressStyle.Point(i))
        style.setProgress(phase.stage)
    }
    setStyle(style)
}

internal fun Home.workingAlert(live: Boolean): Pair<Alert, LivePhase?> {
    val label = when {
        !live -> "Working"
        phase == RunPhase.Streaming -> "Answering"
        phase == RunPhase.TimedOut -> "Waiting for your computer"
        else -> step.takeIf { it.previewable() } ?: "Working"
    }
    return Alert("transfer", ONGOING, body = label) to phase.livePhaseInfo().takeIf { live }
}
