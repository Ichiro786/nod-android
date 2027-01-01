package io.github.ichiro786.nodandroid.ui.screens

internal enum class BarAction(val label: String, val radius: Int = 20) {
    Live("Start voice call"), Send("Send message"), Stop("Stop reply", 12),
    Confirm("Send voice message", 14), EndCall("End call")
}

internal data class BarState(val action: BarAction, val mic: Boolean, val recording: Boolean = false)

internal fun composerMorph(
    inCall: Boolean, recording: Boolean, text: Boolean, files: Boolean, stoppable: Boolean,
    multiline: Boolean, fitsWithMic: Boolean, fontScale: Float,
): BarState = when {
    inCall -> BarState(BarAction.EndCall, !text && !files)
    recording -> BarState(BarAction.Confirm, false, recording = true)
    text || files -> BarState(BarAction.Send, !files && !multiline && fitsWithMic && fontScale < 1.5f)
    stoppable -> BarState(BarAction.Stop, true)
    else -> BarState(BarAction.Live, true)
}
