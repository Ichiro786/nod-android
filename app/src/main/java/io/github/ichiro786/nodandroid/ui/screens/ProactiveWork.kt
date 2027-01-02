package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.ichiro786.nodandroid.data.*
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

internal class PhoneSettings(val repository: CompanionRepository, val action: WorkAction) {
    val read = WorkRead<PhonePreferences>()
    /** Counts destination entries. Each one reloads, because another client may have changed the host. */
    var entries by mutableIntStateOf(0)
    /** A change was sent and neither its reply nor a later read has said whether the host kept it. */
    var unconfirmed by mutableStateOf(false)
        private set
    // A cancelled load may still be unwinding when its replacement starts, so count them.
    private var loads by mutableIntStateOf(0)
    val loading get() = loads > 0

    suspend fun reload() {
        loads++
        try {
            accept(repository.readPreferences())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            read.error = true
        } finally {
            loads--
        }
    }

    private fun accept(reading: PreferenceReading) {
        read.value = reading.value
        read.error = false
        if (unconfirmed && reading.pausedReported) {
            unconfirmed = false
            action.error = null
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        val saved = read.value ?: return
        read.value = saved.copy(proactivePaused = !enabled)
        try {
            read.value = repository.updatePreferences(buildJsonObject { put("proactivePaused", !enabled) })
            unconfirmed = false
        } catch (e: Exception) {
            if (!e.replyLost()) {
                restore(saved)
                throw e
            }
            settle(enabled, saved, e)
        }
    }

    private fun restore(saved: PhonePreferences) {
        read.value = read.value?.copy(proactivePaused = saved.proactivePaused)
    }

    /** The host may have saved a change whose reply was lost, so its own answer decides what the switch shows. */
    private suspend fun settle(enabled: Boolean, saved: PhonePreferences, lost: Exception) {
        val reading = try {
            repository.readPreferences()
        } catch (e: CancellationException) {
            restore(saved)
            throw e
        } catch (_: Exception) {
            null
        }
        if (reading == null || !reading.pausedReported) {
            restore(saved)
            unconfirmed = true
            if (reading == null) read.error = true
            throw PreferenceUnconfirmed()
        }
        accept(reading)
        if (reading.value.proactivePaused == enabled) throw lost
    }
}

internal class PreferenceUnconfirmed : IOException()

/** True when the request may have reached the host. 502 and above come from a proxy or tunnel in front of it. */
private fun Exception.replyLost() = when (this) {
    is HttpFailure -> code == 0 || code >= 502
    else -> this is IOException || this is SerializationException
}

internal val LocalPhoneSettings = staticCompositionLocalOf<PhoneSettings> { error("Missing phone settings") }

// Own writes above navigation and lazy list items, but defer the first GET until needed.
@Composable
internal fun rememberPhoneSettings(repository: CompanionRepository, online: Boolean): PhoneSettings {
    val action = rememberWorkAction()
    val state = remember(repository) { PhoneSettings(repository, action) }
    // Use the composed count: an entry made before this effect starts already has its own restart coming.
    val entries = state.entries
    LaunchedEffect(state, online, entries, state.read.retry) {
        if (online && entries > 0) state.reload()
    }
    return state
}

/**
 * Call once per destination, outside lazy items: each entry, and each return from the background, reloads
 * while the last known value stays on screen.
 */
@Composable
internal fun phonePreferences(): WorkRead<PhonePreferences> {
    val state = LocalPhoneSettings.current
    LifecycleStartEffect(state) {
        state.entries++
        onStopOrDispose { }
    }
    return state.read
}

internal fun proactiveBlocker(online: Boolean, loading: Boolean, failed: Boolean, busy: Boolean) = when {
    !online -> "Offline. Preferences will reload when you reconnect."
    busy -> "Saving…"
    loading -> "Loading preferences…"
    failed -> "Couldn’t load preferences."
    else -> null
}

internal fun proactiveFailure(e: Exception): String? = when {
    e is PreferenceUnconfirmed -> "Nod didn’t confirm the change. Proactive work may be on or paused."
    e is HttpFailure && e.code != 0 -> e.message?.takeIf { it.isNotBlank() }?.let { "Nod rejected the change: $it" }
        ?: when (e.code) {
            409 -> "Nod’s state changed. Review the latest update and try again."
            413 -> "This preference is too large to save."
            else -> "Nod rejected the change (HTTP ${e.code})."
        }
    e is IOException -> "Couldn’t reach Nod. Check your connection and try again."
    else -> null
}

internal fun proactiveStatus(saved: PhonePreferences?, budget: PreparationLimit?, unconfirmed: Boolean = false) = when {
    unconfirmed -> "Status unconfirmed"
    saved == null -> "Status unavailable"
    saved.proactivePaused -> "Paused"
    budget?.exhausted == true -> "Paused by budget"
    budget?.reached == true -> "On, limited by budget"
    else -> "On"
}

internal fun proactiveDetail(
    saved: PhonePreferences?, budget: PreparationLimit?, unconfirmed: Boolean = false, blocker: String? = null,
) = listOfNotNull(
    proactiveStatus(saved, budget, unconfirmed),
    saved?.let { "Quiet hours: ${quietSummary(it)}" },
    preparationSummaryText(budget) ?: "Budget unavailable",
    // The owner's own pause already explains why nothing runs.
    preparationPauseText(budget)?.trimEnd('.').takeIf { saved?.proactivePaused == false && !unconfirmed },
    blocker,
).joinToString(" · ")

@Composable
internal fun ProactiveWork(online: Boolean, budget: PreparationLimit?) {
    val state = LocalPhoneSettings.current
    val read = state.read
    val saved = read.value
    val action = state.action
    val reason = proactiveBlocker(online, state.loading || (saved == null && !read.error), read.error, action.busy)
    val detail = proactiveDetail(saved, budget, state.unconfirmed, reason)
    SwitchRow("Proactive work", detail, saved?.proactivePaused == false, { enabled ->
        action.perform("Couldn’t save proactive work.", ::proactiveFailure) { state.setEnabled(enabled) }
    }, reason == null)
    if (read.error && !state.loading) TextButton({ read.retry++ }) { Text(if (online) "Retry" else "Retry on reconnect") }
    WorkError(action.error)
}
