package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import io.github.ichiro786.nodandroid.data.*
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

internal class PhoneSettings(val repository: CompanionRepository, val action: WorkAction) {
    val read = WorkRead<PhonePreferences>()
    var requested by mutableStateOf(false)
    var loading by mutableStateOf(false)

    suspend fun setEnabled(enabled: Boolean) {
        val saved = read.value ?: return
        read.value = saved.copy(proactivePaused = !enabled)
        try {
            read.value = repository.updatePreferences(buildJsonObject { put("proactivePaused", !enabled) })
        } catch (e: Exception) {
            read.value = read.value?.copy(proactivePaused = saved.proactivePaused)
            throw e
        }
    }
}

internal val LocalPhoneSettings = staticCompositionLocalOf<PhoneSettings> { error("Missing phone settings") }

// Own writes above navigation and lazy list items, but defer the first GET until needed.
@Composable
internal fun rememberPhoneSettings(repository: CompanionRepository, online: Boolean): PhoneSettings {
    val action = rememberWorkAction()
    val state = remember(repository) { PhoneSettings(repository, action) }
    val read = state.read
    LaunchedEffect(state, online, state.requested, read.retry) {
        if (!online || !state.requested) return@LaunchedEffect
        state.loading = true
        try {
            read.value = repository.preferences()
            read.error = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            read.error = true
        } finally {
            state.loading = false
        }
    }
    return state
}

@Composable
internal fun phonePreferences(online: Boolean): WorkRead<PhonePreferences> {
    val state = LocalPhoneSettings.current
    LaunchedEffect(state, online) { state.requested = true }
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
    e is HttpFailure && e.code != 0 -> e.message?.takeIf { it.isNotBlank() }?.let { "Nod rejected the change: $it" }
        ?: when (e.code) {
            409 -> "Nod’s state changed. Review the latest update and try again."
            413 -> "This preference is too large to save."
            else -> "Nod rejected the change (HTTP ${e.code})."
        }
    e is IOException -> "Couldn’t reach Nod. Check your connection and try again."
    else -> null
}

@Composable
internal fun ProactiveWork(online: Boolean, budget: PreparationLimit?) {
    val state = LocalPhoneSettings.current
    val read = phonePreferences(online)
    val saved = read.value
    val action = state.action
    val reason = proactiveBlocker(online, state.loading || (saved == null && !read.error), read.error, action.busy)
    val detail = listOfNotNull(
        saved?.let { if (it.proactivePaused) "Paused" else "On" } ?: "Status unavailable",
        saved?.let { "Quiet hours: ${quietSummary(it)}" },
        preparationSummaryText(budget) ?: "Budget unavailable",
        "Next check unavailable globally. See individual prepared items.",
        reason,
    ).joinToString(" · ")
    SwitchRow("Proactive work", detail, saved?.proactivePaused == false, { enabled ->
        action.perform("Couldn’t save proactive work.", ::proactiveFailure) { state.setEnabled(enabled) }
    }, reason == null)
    if (read.error && !state.loading) TextButton({ read.retry++ }) { Text(if (online) "Retry" else "Retry on reconnect") }
    WorkError(action.error)
}
