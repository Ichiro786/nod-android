package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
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

internal fun spendCostText(value: Double) = if (value > 0.0 && value < 0.01) "<$0.01" else dollars(value)

internal fun formatTokens(value: Double): String {
    if (!value.isFinite() || value <= 0.0) return "0"
    return when {
        value >= 1_000_000.0 -> "${String.format(Locale.US, "%.1f", value / 1_000_000.0).removeSuffix(".0")}M"
        value >= 1_000.0 -> "${String.format(Locale.US, "%.1f", value / 1_000.0).removeSuffix(".0")}k"
        else -> value.roundToInt().toString()
    }
}

internal fun weekSummaryText(week: SpendWeek?): String? {
    week ?: return null
    val things = "${week.things} ${if (week.things == 1) "thing" else "things"}"
    val actions = week.actions.takeIf { it > 0 }?.let { "$it app ${if (it == 1) "action" else "actions"}" }
    val spent = when {
        week.spentUsd > 0.0 && week.planUsd > 0.0 -> "${spendCostText(week.spentUsd)} (+ ~${spendCostText(week.planUsd)} on plan)"
        week.spentUsd > 0.0 -> spendCostText(week.spentUsd)
        week.planUsd > 0.0 -> "~${spendCostText(week.planUsd)} on plan"
        else -> "$0.00"
    }
    return "Last 7 days: " + listOfNotNull(things, actions, spent).joinToString(" · ")
}

internal fun preparationSummaryText(preparation: PreparationLimit?): String? {
    preparation ?: return null
    val reserved = preparation.reservedUsd?.takeIf { it > 0.0 }?.let { "${spendCostText(it)} reserved" }
    val parts = listOfNotNull("${spendCostText(preparation.spentUsd)} spent", reserved)
    return "Proactive budget: ${parts.joinToString(" · ")} of ${dollars(preparation.monthlyUsd).removeSuffix(".00")}"
}

internal fun preparationPauseText(preparation: PreparationLimit?): String? = when {
    preparation?.exhausted == true -> "Proactive work is paused until next month."
    preparation?.reached == true -> "Some proactive work is paused because it doesn’t fit what’s left this month."
    else -> null
}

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
    val dayProgress = if (month.days != null && month.days > 0 && month.elapsedDays != null && month.elapsedDays.isFinite()) {
        val current = month.elapsedDays.roundToInt().coerceIn(1, month.days)
        "Day $current of ${month.days}"
    } else null
    val planEstimate = month.planUsd?.takeIf { it > 0.0 }?.let {
        "Plan usage covered about ${spendCostText(it)} at API prices."
    }
    return listOfNotNull(
        proactive?.let { "${dollars((month.spentUsd - it).coerceAtLeast(0.0))} your requests and schedules · ${dollars(it)} proactive work" },
        dayProgress,
        month.forecastUsd?.takeIf { it > month.spentUsd }?.let { "Heading for about ${dollars(it)} by the end of the month" },
        planEstimate,
        preparationSummaryText(view.preparation?.takeIf { it.reservedUsd != null }),
        preparationPauseText(view.preparation),
        if (month.unpriced) "Doesn’t include usage Nod can’t price. Your provider may still charge for it."
        else "Usage on your plan has no recorded API cost.".takeIf { month.planUsage && month.spentUsd > 0 },
        weekSummaryText(view.week),
    )
}

internal fun workLaneLabel(kind: String) = when (kind) {
    "chat" -> "Chat"
    "schedule" -> "Schedules"
    "background" -> "Background"
    else -> kind.statusLabel()
}

internal fun workUsageLine(cost: WorkCost): String = workUsageLine(
    cost.agentUsd, cost.otherUsd, cost.input, cost.output, cost.cacheRead, cost.cacheWrite, cost.cacheWrite1h, cost.unpriced,
)

internal fun workUsageLine(
    agentUsd: Double, otherUsd: Double, input: Double, output: Double,
    cacheRead: Double, cacheWrite: Double, cacheWrite1h: Double, unpriced: Boolean,
): String {
    val total = agentUsd + otherUsd
    val costPart = when {
        unpriced -> "no price"
        total > 0.0 -> spendCostText(total)
        else -> null
    }
    val tokens = listOfNotNull(
        "${formatTokens(input + cacheRead + cacheWrite)} in".takeIf { input + cacheRead + cacheWrite > 0.0 },
        "${formatTokens(output)} out".takeIf { output > 0.0 },
        "${formatTokens(cacheRead)} cached".takeIf { cacheRead > 0.0 },
        "${formatTokens(cacheWrite)} write".takeIf { cacheWrite > 0.0 },
        "${formatTokens(cacheWrite1h)} 1h write".takeIf { cacheWrite1h > 0.0 },
    ).joinToString(" · ").ifEmpty { null }
    return listOfNotNull(costPart, tokens).joinToString(" · ")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SpendCard(
    view: TrustView,
    home: Home,
    usage: WorkUsage? = null,
    usageError: Boolean = false,
    retryUsage: (() -> Unit)? = null,
    edit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spend = remember(view, home.tasks, home.schedules) { spend(view, home.tasks, home.schedules) } ?: return SpendUnavailable(false)
    val reached = view.limit?.reached == true
    val hasDaily = view.month?.daily.orEmpty().isNotEmpty()
    val hasUsage = usage != null && (
        usage.lanes.values.any { it.total > 0.0 || it.hasTokens } ||
            usage.own.any { it.total > 0.0 || it.hasTokens }
        )
    val budget = preparationSummaryText(view.preparation?.takeIf { it.reservedUsd == null })
    val hasBreakdown = budget != null || spend.notes.isNotEmpty() || hasDaily || hasUsage || usageError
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
            AnimatedVisibility(open && hasBreakdown, enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasDaily) {
                        DailySpendChart(view.month?.daily.orEmpty(), view.month?.days, reached)
                    }
                    budget?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (spend.notes.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            spend.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
                        }
                    }
                    if (hasUsage && usage != null) {
                        HorizontalDivider(color = colors.outlineVariant)
                        WorkUsageBreakdown(usage)
                    } else if (usageError) {
                        WorkError("Couldn’t load 30-day usage breakdown.", retryUsage)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(edit, enabled = home.online, shapes = pressMorph()) { Text("Spending limits") }
                if (hasBreakdown) TextButton({ open = !open }, shapes = pressMorph()) { Text(if (open) "Hide breakdown" else "Breakdown") }
            }
        }
    }
}

@Composable
private fun DailySpendChart(daily: List<Double>, totalDays: Int?, reached: Boolean) {
    val colors = MaterialTheme.colorScheme
    val barColor = if (reached) colors.error else colors.primary
    val trackColor = colors.surfaceContainerHighest
    val peak = daily.filter { it.isFinite() && it > 0.0 }.maxOrNull() ?: 0.0
    val peakIndex = if (peak > 0.0) daily.indexOfFirst { it == peak } + 1 else 0
    val activeDays = daily.count { it.isFinite() && it > 0.0 }
    val slotCount = maxOf(daily.size, totalDays ?: 0, 1)
    val summary = if (peak > 0.0) {
        "Daily spend across $activeDays active ${if (activeDays == 1) "day" else "days"}. Peak ${spendCostText(peak)} on day $peakIndex."
    } else {
        "No billed daily spend recorded yet this month."
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Daily spend", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
        Canvas(
            Modifier.fillMaxWidth().height(52.dp).clearAndSetSemantics { contentDescription = summary },
        ) {
            val gap = if (slotCount > 24) 2.dp.toPx() else 3.dp.toPx()
            val barWidth = ((size.width - gap * (slotCount - 1)) / slotCount).coerceAtLeast(2f)
            val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
            for (index in 0 until slotCount) {
                val x = index * (barWidth + gap)
                val value = daily.getOrNull(index)?.takeIf { it.isFinite() } ?: 0.0
                drawRoundRect(trackColor, Offset(x, 0f), Size(barWidth, size.height), corner)
                if (peak > 0.0 && value > 0.0) {
                    val ratio = (value / peak).toFloat().coerceIn(0.08f, 1f)
                    val height = size.height * ratio
                    val color = if (index + 1 == peakIndex) barColor else barColor.copy(alpha = 0.72f)
                    drawRoundRect(color, Offset(x, size.height - height), Size(barWidth, height), corner)
                }
            }
        }
        Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun WorkUsageBreakdown(usage: WorkUsage) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Last 30 days by work type", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
        listOf("chat", "schedule", "background").forEach { kind ->
            val lane = usage.lanes[kind] ?: return@forEach
            if (lane.total <= 0.0 && !lane.hasTokens) return@forEach
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(workLaneLabel(kind), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                Text(workUsageLine(lane), style = NodMono, color = colors.onSurfaceVariant)
                if (lane.models.isNotEmpty()) {
                    Text(lane.models.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (lane.otherUsd > 0.0 && lane.agentUsd > 0.0) {
                    Text("${spendCostText(lane.agentUsd)} model · ${spendCostText(lane.otherUsd)} speech & checks",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                val activeBands = lane.tokenBands.filter { it.input + it.output + it.cacheRead + it.cacheWrite > 0.0 }
                if (activeBands.isNotEmpty()) {
                    activeBands.forEach { band ->
                        Text("Above ${formatTokens(band.threshold)} in: ${formatTokens(band.input + band.cacheRead + band.cacheWrite)} in · ${formatTokens(band.output)} out",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        val activeOwn = usage.own.filter { it.total > 0.0 || it.hasTokens }
        if (activeOwn.isNotEmpty()) {
            Text("Custom model overrides", style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
            activeOwn.forEach { entry ->
                val choice = entry.task ?: entry.schedule
                val target = if (entry.task != null) "Task" else if (entry.schedule != null) "Schedule" else workLaneLabel(entry.kind)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        listOfNotNull(target, choice?.let { "${it.modelId} (${it.effort})" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurface,
                    )
                    Text(
                        workUsageLine(entry.agentUsd, entry.otherUsd, entry.input, entry.output,
                            entry.cacheRead, entry.cacheWrite, entry.cacheWrite1h, entry.unpriced),
                        style = NodMono, color = colors.onSurfaceVariant,
                    )
                }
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
