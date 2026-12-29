package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The month's model spend, in the words the card uses. [amount] is null when the host has no dollar figure to give:
 * a flat-rate plan or an unpriced model is said as such, never as $0.00.
 */
internal data class Spend(val amount: String?, val headline: String, val under: String, val counts: String, val part: Float?, val notes: List<String>)

internal fun spend(view: TrustView, tasks: List<Task>, schedules: List<Schedule>, zone: ZoneId = ZoneId.systemDefault()): Spend? {
    val month = view.month ?: return null
    val limit = view.limit?.monthlyUsd?.takeIf { it > 0 }
    val start = month.start?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val hostZone = month.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
    val resets = start?.atZone(hostZone)?.plusMonths(1)?.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
    val begun = start?.let { from -> tasks.count { task -> runCatching { Instant.parse(task.createdAt) }.getOrNull()?.let { it >= from } == true } }
    fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"
    val counts = listOfNotNull(resets?.let { "Resets $it" }, begun?.takeIf { it > 0 }?.let { count(it, "task") },
        schedules.count { it.enabled }.takeIf { it > 0 }?.let { count(it, "schedule") }).joinToString(" · ")
    val nothing = month.spentUsd <= 0
    return when {
        nothing && month.planUsage -> Spend(null, "On your plan", "Covered by your model subscription. It reports no price, so there is no dollar figure.", counts, null, spendNotes(view))
        nothing && month.unpriced -> Spend(null, "No price known", "Your model provider doesn’t report what this usage costs.", counts, null, spendNotes(view))
        else -> dollars(month.spentUsd).let { Spend(it, it, limit?.let { max -> "of your ${dollars(max).removeSuffix(".00")} monthly limit" } ?: "No monthly limit set",
            counts, limit?.let { max -> (month.spentUsd / max).toFloat() }, spendNotes(view)) }
    }
}

/** What the month's figure covers, split and hedged the way the server reports it. */
internal fun spendNotes(view: TrustView): List<String> {
    val month = view.month ?: return emptyList()
    val proactive = month.proactiveUsd?.takeIf { it > 0 }
    return listOfNotNull(
        proactive?.let { "${dollars((month.spentUsd - it).coerceAtLeast(0.0))} your requests and schedules · ${dollars(it)} proactive work" },
        month.forecastUsd?.takeIf { it > month.spentUsd }?.let { "Heading for about ${dollars(it)} by the end of the month" },
        when {
            view.preparation?.exhausted == true -> "Proactive work is paused until next month."
            view.preparation?.reached == true -> "Some proactive work is paused because it doesn’t fit what’s left this month."
            else -> null
        },
        if (month.unpriced) "Doesn’t include usage Nod can’t price. Your provider may still charge for it."
        else "Usage on your plan has no recorded API cost.".takeIf { month.planUsage && month.spentUsd > 0 },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpendCard(view: TrustView, home: Home, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val spend = remember(view, home.tasks, home.schedules) { spend(view, home.tasks, home.schedules) } ?: return SpendUnavailable(false)
    val reached = view.limit?.reached == true
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Model spend this month", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                spend.part?.let { part ->
                    val shown by animateFloatAsState(part.coerceIn(0f, 1f), MaterialTheme.motionScheme.slowSpatialSpec(), label = "Spend")
                    val stroke = with(LocalDensity.current) { Stroke(7.dp.toPx(), cap = StrokeCap.Round) }
                    Box(Modifier.size(108.dp).clearAndSetSemantics { contentDescription = "${(part * 100).roundToInt()} percent of your monthly limit" }, contentAlignment = Alignment.Center) {
                        CircularWavyProgressIndicator({ shown.coerceIn(0f, 1f) }, Modifier.fillMaxSize(), color = if (reached) colors.error else colors.primary,
                            trackColor = colors.secondaryContainer, stroke = stroke, trackStroke = stroke, gapSize = 0.dp, wavelength = 22.dp)
                        Text("${(part * 100).roundToInt()}%", style = MaterialTheme.typography.titleMedium)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(spend.headline, style = if (spend.amount != null) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall)
                    Text(spend.under, color = colors.onSurfaceVariant)
                    if (reached) Text("Monthly limit reached", color = colors.error, style = MaterialTheme.typography.labelLarge)
                    if (spend.counts.isNotEmpty()) Text(spend.counts, Modifier.padding(top = 2.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("What AI models charged to do Nod’s work. Things you bought are not in it: card uses are listed below with their own amounts.",
                style = MaterialTheme.typography.bodyMedium)
            var open by rememberSaveable { mutableStateOf(false) }
            AnimatedVisibility(open && spend.notes.isNotEmpty(), enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    spend.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(edit, enabled = home.online, shapes = pressMorph()) { Text("Spending limits") }
                if (spend.notes.isNotEmpty()) TextButton({ open = !open }, shapes = pressMorph()) { Text(if (open) "Hide breakdown" else "Breakdown") }
            }
        }
    }
}

/** The log still works without it, so this says what is missing and nothing more. */
@Composable
internal fun SpendUnavailable(failed: Boolean, retry: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Model spend this month", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text("Spend unavailable from your Nod", style = MaterialTheme.typography.headlineSmall)
            Text(if (failed) "Your computer didn’t answer. No figure is shown until it does." else "This version of Nod keeps no spending record. Update Nod on your computer to see one.",
                color = colors.onSurfaceVariant)
            if (retry != null) FilledTonalButton(retry, shapes = pressMorph()) { Text("Try again") }
        }
    }
}
