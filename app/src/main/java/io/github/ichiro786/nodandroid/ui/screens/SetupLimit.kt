@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.WorkRepository
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.roundToInt

/** Limits the slider stops at. The first is no limit at all. */
internal val limitStops = listOf(null, 10, 20, 30, 40, 50, 75, 100, 150, 200)

/** The stop nearest [usd]; a limit past the last stop still shows its own amount until the slider moves. */
internal fun limitStop(usd: Double?): Int = if (usd == null || usd <= 0) 0 else
    limitStops.indices.drop(1).minBy { abs(limitStops[it]!! - usd) }

/** The monthly model limit, read from and saved to the host as the slider is let go. */
@Composable
internal fun SetupLimit(work: WorkRepository) {
    val read = workRead(work, Unit, keep = "trust") { work.trust() }
    val view = read.value ?: return
    val saved = view.limit?.monthlyUsd
    var stop by remember(saved) { mutableFloatStateOf(limitStop(saved).toFloat()) }
    val action = rememberWorkAction()
    val haptics = LocalHapticFeedback.current
    val at = stop.roundToInt()
    val chosen = limitStops[at]
    val words = when {
        at == limitStop(saved) -> saved?.takeIf { it > 0 }?.let { dollars(it).removeSuffix(".00") } ?: "No limit"
        else -> chosen?.let { "$$it" } ?: "No limit"
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Monthly limit", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(words, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall)
        }
        Slider(stop, {
            if (it.roundToInt() != at) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            stop = it
        }, Modifier.semantics { contentDescription = "Monthly model limit"; stateDescription = words }, valueRange = 0f..(limitStops.size - 1f), steps = limitStops.size - 2,
            onValueChangeFinished = {
                // Read here, not from the last composition: a tap moves and lets go in one go.
                val picked = stop.roundToInt()
                val chosen = limitStops[picked]
                if (picked != limitStop(saved)) action.perform("Couldn’t save the limit.") {
                    work.limits(buildJsonObject { if (chosen == null) put("monthlyUsd", JsonNull) else put("monthlyUsd", chosen) })
                    read.value = work.trust()
                }
            })
        Text(view.taskUsd?.takeIf { it > 0 }?.let { "Nod checks in with you when one task passes ${dollars(it).removeSuffix(".00")}." }
            ?: "This caps what AI models may charge. It is separate from anything you buy.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        WorkError(action.error)
    }
}
