package io.github.ichiro786.nodandroid.ui.picker

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import io.github.ichiro786.nodandroid.data.MediaItem
import io.github.ichiro786.nodandroid.data.PhoneMedia
import io.github.ichiro786.nodandroid.data.TrustRepository

internal enum class PickerTab(val label: String) { Photos("Photos"), Videos("Videos"), Files("Files"), Camera("Camera") }

/** What Chat hands over when plus is tapped. [origin] is the button, in root coordinates: the sheet opens out of it and folds back. */
internal class PickerRequest(
    val origin: Rect?, val caption: String, val room: Int, val online: Boolean, val trust: TrustRepository?,
    val accepts: (String) -> Boolean, val artifacts: () -> Unit, val clearChat: (() -> Unit)?, val refresh: () -> Unit,
    /** Items in the order they were chosen, whether to shrink photos, and the caption. */
    val send: (List<MediaItem>, Boolean, String) -> Unit,
    /** Closed without sending: the caption goes back to the composer. */
    val dismissed: (String) -> Unit,
    val modelName: String, val chooseModel: (() -> Unit)?,
)

/** One picker for the app. It outlives the sheet's own composition so a rotation keeps what was chosen. */
@Stable
internal class PickerState {
    var request by mutableStateOf<PickerRequest?>(null)
        private set
    val opened = Animatable(0f)
    var closing by mutableStateOf(false)
        private set
    val chosen = mutableStateListOf<MediaItem>()
    var caption by mutableStateOf("")
    var smaller by mutableStateOf(false)
    var tab by mutableStateOf(PickerTab.Photos)

    fun open(next: PickerRequest) {
        chosen.clear()
        caption = next.caption
        smaller = false
        closing = false
        request = next
    }

    /** False when the message is already full, so the tap can say so instead of doing nothing. */
    fun toggle(item: MediaItem): Boolean {
        val index = chosen.indexOfFirst { it.uri == item.uri }
        if (index >= 0) chosen.removeAt(index)
        else if (chosen.size < (request?.room ?: 0)) chosen += item
        else return false
        return true
    }

    fun order(item: MediaItem) = chosen.indexOfFirst { it.uri == item.uri } + 1

    fun close() {
        if (closing || request == null) return
        closing = true
        request?.dismissed?.invoke(caption)
    }

    fun send() {
        val current = request ?: return
        if (closing || chosen.isEmpty()) return
        closing = true
        current.send(chosen.toList(), smaller, caption)
    }

    fun gone() { request = null; closing = false; chosen.clear() }
}

internal val LocalPicker = compositionLocalOf<PickerState?> { null }

/** Tests replace the phone's library; null means the real one. */
internal val LocalPhoneMedia = compositionLocalOf<PhoneMedia?> { null }

/** Where a released sheet settles. [collapsed] and [expanded] are its top edge in pixels, [closed] is the bottom of the screen. */
internal fun settleAt(top: Float, velocity: Float, expanded: Float, collapsed: Float, closed: Float, fling: Float): Float {
    val stops = listOf(expanded, collapsed, closed)
    if (velocity > fling) return stops.firstOrNull { it > top + 1f } ?: closed
    if (velocity < -fling) return stops.lastOrNull { it < top - 1f } ?: expanded
    return stops.minBy { kotlin.math.abs(it - top) }
}
