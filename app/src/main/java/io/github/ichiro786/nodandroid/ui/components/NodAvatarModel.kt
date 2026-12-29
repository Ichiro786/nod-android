package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.runtime.*
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.NodState.*

internal val NodState.description get() = if (this == NeedsYou) "needs you" else name.lowercase()

/** A resting mark, a success pop and an error shake don't need a perpetual frame clock. */
internal fun NodState.needsClock() = this != Idle && this != Done && this != NodState.Error

/** Local audio takes precedence over the run while it owns the microphone or speaker. */
@Stable
internal class VoicePose {
    var recording by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    fun over(run: NodState) = when {
        recording -> Listening
        speaking -> Speaking
        else -> run
    }
}

internal val LocalVoicePose = staticCompositionLocalOf<VoicePose> { error("No voice owner") }
