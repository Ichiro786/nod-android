package io.github.ichiro786.nodandroid.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onPlaced
import io.github.ichiro786.nodandroid.ui.GrowSpot
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.ichiro786.nodandroid.data.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityScreen(
    home: Home, repository: NodRepository, work: WorkRepository, padding: PaddingValues,
    /** The home rails, or null on the full history page, which lists every record. */
    rails: ActivityRails?, openChat: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.All) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var exportOptions by remember { mutableStateOf(false) }
    var dateRange by remember { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val trust = workRead(work, home.refreshCount, keep = "trust") { work.trust() }
    val vault = workRead(work, home.refreshCount, keep = "vaultActivity") { work.vault() }
    val view = trust.value
    var older by remember(work, view?.next) { mutableStateOf<LedgerPage?>(null) }
    var olderVault by remember(work, vault.value?.next) { mutableStateOf<VaultPage?>(null) }
    val action = rememberWorkAction()
    val context = LocalContext.current
    val ledger = (view?.entries.orEmpty() + older?.entries.orEmpty()).distinctBy { it.id }
    val uses = (vault.value?.entries.orEmpty() + olderVault?.entries.orEmpty()).distinctBy { it.id }
    val ledgerCursor = if (older == null) view?.next else older?.next
    val vaultCursor = if (olderVault == null) vault.value?.next else olderVault?.next
    val includeLedger = filter == ActivityFilter.All || filter == ActivityFilter.Apps
    val includeVault = filter != ActivityFilter.Apps
    val records = buildList {
        if (includeLedger) ledger.filter { filter != ActivityFilter.Apps || it.actions.isNotEmpty() }
            .forEach { add(ActivityRecord(it.at, "statement:${it.id}", statement = it)) }
        if (includeVault) uses.filter { filter == ActivityFilter.All || it.filter == filter }
            .forEach { add(ActivityRecord(it.at, "vault:${it.id}", use = it)) }
    }.sortedByDescending { instant(it.at) }
    val selected = ledger.find { it.id == picked }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val canShare = home.online && home.verification.isEmpty() && !action.busy
    fun share(from: LocalDate? = null, to: LocalDate? = null) {
        action.perform("Couldn’t prepare the activity CSV.") {
            val file = withContext(Dispatchers.IO) {
                val folder = File(context.cacheDir, "activity-exports").apply { mkdirs() }
                val retention = System.currentTimeMillis() - 86_400_000L
                folder.listFiles().orEmpty().filter { it.lastModified() < retention }.forEach { it.delete() }
                File.createTempFile("nod-activity-", ".csv", folder)
            }
            try {
                work.export(file, from?.toString(), to?.toString())
                check(repository.home.value.verification.isEmpty())
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.activity-export", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Nod activity CSV", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Nod activity"))
                dateRange = false
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        }
    }
    WorkRefresh(home.refreshing, repository::refresh, padding, Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding.workContent(8),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                val colors = MaterialTheme.colorScheme
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Activity", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    Surface(shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { share() }, enabled = canShare,
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSecondaryContainer)) {
                                Text("Export")
                            }
                            VerticalDivider(Modifier.height(32.dp), color = colors.background)
                            Box {
                                IconButton({ exportOptions = true }, enabled = canShare) {
                                    Icon(Icons.Default.ArrowDropDown, "Export options")
                                }
                                DropdownMenu(exportOptions, { exportOptions = false }) {
                                    DropdownMenuItem({ Text("Choose date range") }, {
                                        exportOptions = false
                                        dateRange = true
                                    })
                                }
                            }
                        }
                    }
                }
            }
            if (rails != null) {
                item(key = "inbox") { Inbox(home, repository, rails.openTask, openChat) }
            }
            if (view != null) item { SpendCard(view, home.online) { editing = true } }
            if (rails != null) activityRails(home, rails)
            if (trust.error) item { WorkError("Couldn’t load spending and the trust statement.") { trust.retry++ } }
            if (vault.error && includeVault) item { WorkError("Couldn’t load sign-ins and card uses.") { vault.retry++ } }
            if (action.error != null) item { WorkError(action.error) }
            if (view == null && !trust.error) item { WorkLoading() }
            if (rails != null) item(key = "latest") { SectionTitle("Latest", all = rails.openHistory) }
            item {
                LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ActivityFilter.entries) { item ->
                        FilterChip(filter == item, { filter = item }, { Text(item.label) },
                            leadingIcon = if (filter == item) {
                                { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                            } else null, shape = MaterialTheme.shapes.extraSmall,
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer))
                    }
                }
            }
            if (rails == null && filter == ActivityFilter.All && home.activity.isNotEmpty()) item {
                Panel {
                    Text("Recent activity", style = MaterialTheme.typography.titleMedium)
                    val turns = remember(home.activity) { home.activity.distinctBy { it.turnId } }
                    var expanded by rememberSaveable(home.botId) { mutableStateOf(false) }
                    (if (expanded) turns else turns.take(4)).forEach { Text(it.displayLabel) }
                    if (turns.size > 4) TextButton({ expanded = !expanded }) {
                        Text(if (expanded) "Show less" else "View all (${turns.size})")
                    }
                }
            }
            if (records.isEmpty() && (!includeLedger || view != null) && (!includeVault || vault.value != null)) item {
                EmptyPanel("No activity matches this filter.")
            }
            (if (rails == null) records else records.take(LatestCount)).groupBy { instant(it.at)?.atZone(zone)?.toLocalDate() }.forEach { (day, rows) ->
                item {
                    val label = when (day) {
                        today -> "Today"
                        today.minusDays(1) -> "Yesterday"
                        null -> "Date unavailable"
                        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    }
                    Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                }
                items(rows, key = { it.key }) { row ->
                    if (row.statement != null) StatementRow(row.statement, home) { picked = row.statement.id }
                    row.use?.let { VaultRow(it, home) }
                }
            }
            if (rails == null && ((includeLedger && ledgerCursor != null) || (includeVault && vaultCursor != null))) item {
                FilledTonalButton({
                    action.perform("Couldn’t load earlier activity.") {
                        if (includeLedger && ledgerCursor != null) {
                            val page = work.statements(ledgerCursor)
                            older = page.copy(entries = (older?.entries.orEmpty() + page.entries).distinctBy { it.id })
                        }
                        if (includeVault && vaultCursor != null) {
                            val page = work.vault(vaultCursor)
                            olderVault = page.copy(entries = (olderVault?.entries.orEmpty() + page.entries).distinctBy { it.id })
                        }
                    }
                }, enabled = home.online && !action.busy) { Text("Earlier activity") }
            }
        }
    }
    if (selected != null) key(selected.id) { StatementSheet(selected, home, work) { picked = null } }
    if (editing && view != null) LimitsSheet(view, home.online, work, { trust.retry++ }) { editing = false }
    if (dateRange) {
        var start by remember { mutableStateOf(today.withDayOfMonth(1).toString()) }
        var end by remember { mutableStateOf(today.toString()) }
        val from = runCatching { LocalDate.parse(start) }.getOrNull()
        val to = runCatching { LocalDate.parse(end) }.getOrNull()
        WorkSheet("Export activity", { if (!action.busy) dateRange = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WorkField(start, { start = it }, "From (YYYY-MM-DD)", !action.busy)
                WorkField(end, { end = it }, "Through (YYYY-MM-DD)", !action.busy)
                WorkError(action.error)
                Button({ share(from, to) }, Modifier.fillMaxWidth(),
                    enabled = canShare && from != null && to != null && from <= to) { Text("Share CSV") }
            }
        }
    }
}

private const val LatestCount = 5
private const val RailCount = 8

internal class ActivityRails(
    val artifacts: WorkRead<ArtifactPage>, val openTask: (String, TransformOrigin?) -> Unit, val openTasks: (TaskSegment) -> Unit,
    val openArtifacts: () -> Unit, val openHistory: () -> Unit,
)

/** Tasks worth a glance: what is moving first, then what finished last. The ones waiting on the owner have their own rail. */
internal fun railTasks(tasks: List<Task>): List<Task> {
    val order = listOf("working", "queued", "waiting", "scheduled")
    return tasks.filter { it.status != "needs_you" }
        .sortedWith(compareBy<Task> { order.indexOf(it.status).takeIf { rank -> rank >= 0 } ?: order.size }.thenByDescending { instant(it.updatedAt) })
}

/** Schedules by when they next run; paused ones last. */
internal fun railSchedules(schedules: List<Schedule>): List<Schedule> =
    schedules.sortedWith(compareBy({ it.activeRun == null }, { !it.enabled }, { it.nextRun?.let(::instant) ?: Instant.MAX }))

private fun LazyListScope.activityRails(home: Home, rails: ActivityRails) {
    val tasks = railTasks(home.tasks)
    if (tasks.isNotEmpty()) item(key = "tasks") {
        Rail("Tasks", tasks.take(RailCount), { it.id }, tasks.size, { rails.openTasks(TaskSegment.All) }) { task ->
            val spot = remember { GrowSpot() }
            RailCard(task.title, task.headline, task.status.statusLabel(), Modifier.onPlaced(spot::place),
                mark = { WorkShape(task.status) }) { rails.openTask(task.id, spot.origin()) }
        }
    }
    if (home.schedules.isNotEmpty()) item(key = "schedules") {
        Rail("Schedules", railSchedules(home.schedules).take(RailCount), { it.id }, home.schedules.size,
            { rails.openTasks(TaskSegment.Scheduled) }) { schedule ->
            RailCard(schedule.title, scheduleStatus(schedule), schedule.monthlyUsd?.let { "${dollars(it)}/mo" },
                mark = { WorkShape(if (schedule.activeRun == null) "scheduled" else "working", flower = true) }) { rails.openTasks(TaskSegment.Scheduled) }
        }
    }
    val made = rails.artifacts.value?.artifacts.orEmpty()
    if (made.isNotEmpty()) item(key = "artifacts") {
        Rail("Artifacts", made.take(RailCount), { it.id }, all = rails.openArtifacts) { file ->
            RailCard(file.title, file.artifact.name, moment(file.createdAt), mark = { ArtifactMark(file.type) }, open = rails.openArtifacts)
        }
    } else if (rails.artifacts.error) item(key = "artifacts") {
        WorkError("Couldn’t load artifacts.") { rails.artifacts.retry++ }
    }
}

private data class ActivityRecord(val at: String, val key: String, val statement: LedgerEntry? = null, val use: VaultUse? = null)
private fun instant(text: String) = runCatching { Instant.parse(text) }.getOrNull()

/** What the month's figure covers, split and hedged the way the server reports it. */
internal fun spendNotes(view: TrustView): List<String> {
    val month = view.month
    val proactive = month.proactiveUsd?.takeIf { it > 0 }
    return listOfNotNull(
        proactive?.let { "${dollars((month.spentUsd - it).coerceAtLeast(0.0))} your requests and schedules · ${dollars(it)} proactive work" },
        when {
            view.preparation?.exhausted == true -> "Proactive work is paused until next month."
            view.preparation?.reached == true -> "Some proactive work is paused because it doesn’t fit what’s left this month."
            else -> null
        },
        if (month.unpriced) "Doesn’t include usage Nod can’t price. Your provider may still charge for it."
        else "Usage on your plan has no recorded API cost.".takeIf { month.planUsage },
    )
}

@Composable
private fun SpendCard(view: TrustView, enabled: Boolean, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val limit = view.limit?.monthlyUsd?.takeIf { it > 0 }
    val percent = limit?.let { view.month.spentUsd / it }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val ink = if (view.limit?.reached == true) colors.error else colors.primary
            val track = colors.secondaryContainer
            Box(Modifier.size(98.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val width = 7.dp.toPx()
                    val radius = size.minDimension / 2 - width
                    drawCircle(track, radius, style = Stroke(width))
                    val fraction = percent?.coerceIn(0.0, 1.0) ?: return@Canvas
                    val count = ceil(fraction * 180).toInt()
                    if (count == 0) return@Canvas
                    val path = Path()
                    for (i in 0..count) {
                        val angle = fraction * i / count * 2 * PI
                        val wobble = (radius + (sin(angle * 12) * width * 0.34).toFloat())
                        val point = Offset(center.x + (sin(angle) * wobble).toFloat(), center.y - (cos(angle) * wobble).toFloat())
                        if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                    }
                    drawPath(path, ink, style = Stroke(width, cap = StrokeCap.Round))
                }
                Text(percent?.let { "${(it * 100).roundToInt()}%" } ?: "No limit", style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(dollars(view.month.spentUsd), style = MaterialTheme.typography.displaySmall)
                Text(limit?.let { "of your ${dollars(it)} monthly limit" } ?: "Model spend this month",
                    color = colors.onSurfaceVariant)
                if (view.limit?.reached == true) Text("Monthly limit reached", color = colors.error)
                view.month.forecastUsd?.let { Text("${dollars(it)} projected this month", style = MaterialTheme.typography.bodySmall) }
            }
        }
        spendNotes(view).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        FilledTonalButton(edit, enabled = enabled) { Text("Spending limits") }
    }
}

@Composable
private fun StatementRow(entry: LedgerEntry, home: Home, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(open, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Color.Transparent) {
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(colors.tertiaryContainer, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.List, null, tint = colors.onTertiaryContainer, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(entry.actions.singleOrNull()?.label ?: entry.title, style = MaterialTheme.typography.bodyLarge)
                Text("${clock(entry.at)} · ${entry.source.statusLabel()}", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            entry.costUsd?.let { Caption(dollars(it)) }
        }
    }
}

@Composable
internal fun VaultRow(use: VaultUse, home: Home, dated: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val label = when (use.action) {
        "card" -> "Card used"
        "sign_in" -> "Signed in"
        "session" -> "Used a saved session"
        "code" -> "Used a code"
        "held" -> "Held for review"
        "asked" -> "Asked for permission"
        "permission" -> "Permission changed"
        "reveal" -> "Viewed on computer"
        "uncertain" -> "Access needs checking"
        else -> "Vault activity"
    }
    val origin = use.origin.orEmpty()
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(colors.secondaryContainer, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
            Icon(if (use.filter == ActivityFilter.Cards) Icons.Default.AccountBox else Icons.Default.Lock,
                null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (origin.isBlank()) label else "$label · $origin", style = MaterialTheme.typography.bodyLarge)
            Text("${if (dated) local(use.at) else clock(use.at)} · ${reasonText(use.because, use.reason, home)}", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
        use.amount?.let { amount ->
            val money = runCatching {
                val currency = java.util.Currency.getInstance(amount.currency.uppercase())
                val digits = currency.defaultFractionDigits.coerceAtLeast(0)
                java.text.NumberFormat.getCurrencyInstance().apply {
                    this.currency = currency
                    minimumFractionDigits = digits
                    maximumFractionDigits = digits
                }.format(java.math.BigDecimal.valueOf(amount.minor, digits))
            }.getOrNull()
            money?.let { Caption(it) }
        }
    }
}

private fun reasonText(reason: LedgerReason?, fallback: String, home: Home): String = when (reason?.kind) {
    "approved" -> "You approved it"
    "scheduleApproval" -> "You approved this schedule"
    "message" -> if (reason.whole) "You asked for it" else reason.text?.let { it } ?: "Your message"
    "rule", "standing", "schedule" -> reason.text?.let { it } ?: reason.kind.statusLabel()
    else -> when (fallback) {
        "said_yes" -> "You approved it"
        "owner" -> "Requested by you"
        "check_failed" -> "The check failed"
        "answer_rejected" -> "The check gave no usable answer"
        else -> fallback.statusLabel()
    }
}

@Composable
private fun StatementSheet(entry: LedgerEntry, home: Home, work: WorkRepository, close: () -> Unit) {
    val data = workRead(work to entry.id, home.refreshCount) { work.steps(entry.id) }
    val action = rememberWorkAction()
    val first = data.value
    var more by remember(entry.id, first) { mutableStateOf<List<LedgerStep>>(emptyList()) }
    val steps = first?.steps.orEmpty() + more
    WorkSheet("Trust statement", close) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 620.dp), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                    Caption(listOfNotNull(local(entry.at), entry.source.statusLabel(), entry.costUsd?.let(::dollars),
                        entry.pricing?.statusLabel()).joinToString(" · "))
                    entry.error?.let { Text(it) }
                    entry.actions.forEach { action ->
                        Text(listOfNotNull(action.label, action.target).joinToString(" · "))
                        action.because?.let { Caption(reasonText(it, "", home)) }
                    }
                }
            }
            if (data.error) item { WorkError("Couldn’t load statement steps.") { data.retry++ } }
            if (first == null && !data.error) item { WorkLoading() }
            if (first?.steps?.isEmpty() == true) item { Text("No steps recorded for this activity.") }
            items(steps) { step ->
                var expanded by remember { mutableStateOf(false) }
                Surface({ expanded = !expanded }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(step.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.Default.ArrowDropDown, if (expanded) "Collapse step" else "Expand step")
                        }
                        Caption(listOfNotNull(step.kind.statusLabel(), local(step.at), step.costUsd?.let(::dollars),
                            "Failed".takeIf { step.failed }).joinToString(" · "))
                        if (expanded) {
                            step.detail?.let { Text(it) }
                            step.because?.let { Caption(reasonText(it, "", home)) }
                            step.command?.let { command ->
                                Caption(command.command)
                                Text(listOfNotNull(command.state.statusLabel(), command.exitCode?.let { code -> "Exit $code" }).joinToString(" · "))
                                val full = workRead(work to command.id, home.refreshCount) { work.statementCommand(command.id) }
                                WorkError("Couldn’t load command output.".takeIf { full.error }) { full.retry++ }
                                val output = full.value?.command?.output
                                if (!output.isNullOrBlank()) Caption(output)
                                else if (full.value == null && !full.error) Text("Loading command output…")
                            }
                        }
                    }
                }
            }
            if (steps.size < (first?.total ?: 0)) item {
                WorkError(action.error)
                FilledTonalButton({
                    action.perform("Couldn’t load more steps.") {
                        more = more + work.steps(entry.id, steps.size).steps
                    }
                }, enabled = home.online && !action.busy) { Text("More steps") }
            }
        }
    }
}

@Composable
private fun LimitsSheet(view: TrustView, online: Boolean, work: WorkRepository, updated: () -> Unit, close: () -> Unit) {
    val base = remember { view }
    fun raw(value: Double?) = value?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty()
    var monthly by remember { mutableStateOf(raw(base.limit?.monthlyUsd)) }
    var task by remember { mutableStateOf(raw(base.taskUsd)) }
    var preparation by remember { mutableStateOf(raw(base.preparation?.monthlyUsd)) }
    val monthValue = limitValue(monthly)
    val taskValue = limitValue(task)
    val preparationValue = limitValue(preparation)
    val action = rememberWorkAction()
    val changed = buildJsonObject {
        if (monthly.trim() != raw(base.limit?.monthlyUsd)) monthValue?.let { put("monthlyUsd", it) }
        if (task.trim() != raw(base.taskUsd)) taskValue?.let { put("taskUsd", it) }
        if (base.preparation != null && preparation.trim() != raw(base.preparation.monthlyUsd)) {
            preparationValue?.takeUnless { it == JsonNull }?.let { put("preparationUsd", it) }
        }
    }
    val valid = monthValue != null && taskValue != null &&
        (base.preparation == null || (preparationValue != null && preparationValue != JsonNull))
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    WorkSheet("Spending limits", { if (!action.busy) close() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Model spending in USD. Leave the monthly or task limit blank to turn it off.")
            WorkField(monthly, { monthly = it }, "Monthly limit (USD)", !action.busy, keyboard = keyboard)
            WorkField(task, { task = it }, "Per-task check-in (USD)", !action.busy, keyboard = keyboard)
            if (base.preparation != null) WorkField(preparation, { preparation = it }, "Proactive work limit (USD)", !action.busy, keyboard = keyboard)
            if (!valid) Text("Enter a dollar amount of at least $1 with up to two decimal places.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            WorkError(action.error)
            Button({
                action.perform("Couldn’t save spending limits.") {
                    work.limits(changed)
                    updated()
                    close()
                }
            }, Modifier.fillMaxWidth(), enabled = online && valid && changed.isNotEmpty() && !action.busy) {
                Text("Save limits")
            }
        }
    }
}
