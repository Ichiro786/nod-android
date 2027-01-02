package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onPlaced
import io.github.ichiro786.nodandroid.ui.GrowSpot
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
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
    var pendingSaveRequest by remember { mutableStateOf<ActivityExportRequest?>(null) }
    var pickedUse by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val trust = workRead(work, home.refreshCount, keep = "trust") { work.trust() }
    val vault = workRead(work, home.refreshCount, keep = "vaultActivity") { work.vault() }
    val usage = workRead(work, home.refreshCount, keep = "workUsage") { work.costs() }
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
    // The Inbox below lives in a lazy item, which comes and goes while scrolling.
    if (rails != null) phonePreferences()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val hostZone = view?.month?.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
    val monthStart = view?.month?.start?.let { runCatching { Instant.parse(it).atZone(hostZone).toLocalDate() }.getOrNull() }
        ?: today.withDayOfMonth(1)
    val canShare = home.online && home.verification.isEmpty() && !action.busy
    suspend fun writeExport(request: ActivityExportRequest): File {
        val file = withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "activity-exports").apply { mkdirs() }
            val retention = System.currentTimeMillis() - 86_400_000L
            folder.listFiles().orEmpty().filter { it.lastModified() < retention }.forEach { it.delete() }
            File.createTempFile("nod-activity-", ".csv", folder)
        }
        try {
            work.export(file, request.from, request.to, request.session)
            check(repository.home.value.verification.isEmpty())
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
    fun share(request: ActivityExportRequest = ActivityExportRequest()) {
        action.perform("Couldn’t prepare the activity CSV.", explain = { (it as? HttpFailure)?.serverMessage() }) {
            val file = writeExport(request)
            try {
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
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val request = pendingSaveRequest
        pendingSaveRequest = null
        if (uri == null || request == null) return@rememberLauncherForActivityResult
        action.perform("Couldn’t save the activity CSV.", explain = { (it as? HttpFailure)?.serverMessage() }) {
            val file = writeExport(request)
            try {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri) ?: error("Couldn’t open the destination file.")
                    out.use { output -> file.inputStream().use { input -> input.copyTo(output) } }
                }
                dateRange = false
            } finally {
                file.delete()
            }
        }
    }
    fun saveToDevice(request: ActivityExportRequest) {
        if (!canShare) return
        pendingSaveRequest = request
        saveLauncher.launch("nod-activity-$today.csv")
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
                                Icon(NodIcons.Download, null, Modifier.size(18.dp))
                                Text("Export", Modifier.padding(start = 6.dp))
                            }
                            VerticalDivider(Modifier.height(32.dp), color = colors.background)
                            Box {
                                IconButton({ exportOptions = true }, enabled = canShare) {
                                    Icon(Icons.Default.ArrowDropDown, "Export options")
                                }
                                DropdownMenu(exportOptions, { exportOptions = false }) {
                                    DropdownMenuItem({ Text("This month (CSV)") }, {
                                        exportOptions = false
                                        exportRange(ExportRangeMode.ThisMonth, today, monthStart)?.let(::share)
                                    })
                                    DropdownMenuItem({ Text("Last 7 days (CSV)") }, {
                                        exportOptions = false
                                        exportRange(ExportRangeMode.Last7Days, today)?.let(::share)
                                    })
                                    DropdownMenuItem({ Text("Last 30 days (CSV)") }, {
                                        exportOptions = false
                                        exportRange(ExportRangeMode.Last30Days, today)?.let(::share)
                                    })
                                    HorizontalDivider()
                                    DropdownMenuItem({ Text("Custom range & options…") }, {
                                        exportOptions = false
                                        dateRange = true
                                    })
                                }
                            }
                        }
                    }
                }
            }
            if (rails != null && home.inboxItems().any { it.pending }) item(key = "inbox") {
                Inbox(home, repository, rails.openTask, openChat, rails.openPrepared, { rails.openTasks(TaskSegment.Scheduled) }, work, view?.preparation)
            }
            if (view != null) item(key = "spend") {
                SpendCard(view, home, usage = usage.value, usageError = usage.error, retryUsage = { usage.retry++ }) { editing = true }
            }
            else if (trust.error) item(key = "spend") { SpendUnavailable(true) { trust.retry++ } }
            if (vault.error && includeVault) item { WorkError("Couldn’t load sign-ins and card uses.") { vault.retry++ } }
            if (action.error != null) item { WorkError(action.error) }
            if (view == null && !trust.error) item { WorkLoading() }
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
            if (includeVault) {
                vaultWeekSummary(vault.value?.week)?.let { summary ->
                    item(key = "vaultWeek") { Caption(summary) }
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
                EmptyPanel(when (filter) {
                    ActivityFilter.All -> "Nothing logged yet"
                    ActivityFilter.Apps -> "No app actions yet"
                    ActivityFilter.SignIns -> "No sign-ins yet"
                    ActivityFilter.Cards -> "No card uses yet"
                }, when (filter) {
                    ActivityFilter.SignIns -> "Every time Nod uses a login from your vault, it is written here."
                    ActivityFilter.Cards -> "Every time Nod uses a card, it is written here with the amount."
                    else -> "Everything Nod does for you gets a line here, with what it cost."
                })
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
                    row.use?.let { use -> VaultRow(use, home) { pickedUse = use.id } }
                }
            }
            if (rails != null) {
                if (records.size > LatestCount || ledgerCursor != null || vaultCursor != null) item(key = "more") {
                    FilledTonalButton(rails.openHistory, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shapes = pressMorph()) { Text("View all activity") }
                }
                activityRails(home, rails)
                if (home.inboxItems().none { it.pending }) item(key = "inbox") {
                    Inbox(home, repository, rails.openTask, openChat, rails.openPrepared, { rails.openTasks(TaskSegment.Scheduled) }, work, view?.preparation)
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
    if (selected != null) key(selected.id) {
        StatementSheet(selected, home, work, { id -> action.perform("This message is no longer available.") { repository.jumpTo(id); picked = null; openChat() } }) { picked = null }
    }
    uses.find { it.id == pickedUse }?.let { use -> key(use.id) { VaultSheet(use, home, rails?.openTask) { pickedUse = null } } }
    if (editing && view != null) LimitsSheet(view, home.online, work, { trust.retry++ }) { editing = false }
    if (dateRange) ExportActivitySheet(
        today = today,
        monthStart = monthStart,
        canShare = canShare,
        busy = action.busy,
        error = action.error,
        onShare = ::share,
        onSave = ::saveToDevice,
        close = { if (!action.busy) dateRange = false },
    )
}

private const val LatestCount = 12
private const val RailCount = 8

internal class ActivityRails(
    val artifacts: WorkRead<ArtifactPage>, val openTask: (String, Rect?) -> Unit, val openTasks: (TaskSegment) -> Unit,
    val openArtifacts: () -> Unit, val openHistory: () -> Unit,
    val openPrepared: ((String) -> Unit)? = null,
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

/** One line of the log: what happened, when and why, and what it cost where the host knows. */
@Composable
private fun LogRow(icon: ImageVector, container: Color, title: String, detail: String, cost: String?, open: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().then(if (open == null) Modifier else Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = open)).heightIn(min = 60.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(container, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.contentColorFor(container).takeIf { it != Color.Unspecified } ?: colors.onSurface, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        cost?.let { Caption(it) }
    }
}

/** The mark for a piece of work: where it happened if that is known, otherwise what started it. */
internal fun LedgerEntry.icon(): ImageVector {
    val what = (actions.firstOrNull()?.let { "${it.label} ${it.target.orEmpty()}" } ?: title).lowercase()
    return when {
        Regex("e-?mails?|gmail|outlook|inbox").containsMatchIn(what) -> Icons.Default.Email
        Regex("slack|telegram|whatsapp|posted a reply").containsMatchIn(what) -> NodIcons.Chat
        Regex("calendar|event|invite").containsMatchIn(what) -> Icons.Default.DateRange
        Regex("""\b(site|sites|page|pages|web)\b|\b[a-z0-9-]+\.(com|org|net|io|dev|app)\b""").containsMatchIn(what) -> NodIcons.Globe
        source == "schedule" -> NodIcons.Clock
        source == "chat" || source == "started" -> NodIcons.Chat
        source == "check" || source == "event" -> NodIcons.Spark
        else -> Icons.Default.Check
    }
}

/** Why there is no dollar figure, or the figure. */
internal fun LedgerEntry.cost() = costUsd?.takeIf { it > 0 || pricing == null }?.let { if (it > 0 && it < .01) "<$0.01" else dollars(it) }
    ?: when (pricing) { "plan" -> "on plan"; "unpriced" -> "no price"; else -> null }

internal fun String.sourceLabel() = when (this) {
    "chat" -> "from chat"
    "started" -> "Nod started it"
    "schedule" -> "on a schedule"
    "event" -> "from an app"
    "check" -> "a check-in"
    "resume" -> "carried on"
    "task" -> "a task"
    else -> statusLabel().lowercase()
}

/** "claude-sonnet · $0.42 · 14 steps": only the parts the host reported. */
internal fun LedgerEntry.receipt(steps: Int? = null) = listOfNotNull(models.mapNotNull { it.model?.ifBlank { null } }.distinct().joinToString(", ").ifEmpty { null },
    cost(), steps?.takeIf { it > 0 }?.let { "$it step${if (it == 1) "" else "s"}" }).joinToString(" · ")

internal fun LedgerEntry.channelLabel(): String? = channel?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
    when (raw.lowercase()) {
        "web" -> "web"
        "api" -> "API"
        "telegram" -> "Telegram"
        "whatsapp" -> "WhatsApp"
        else -> raw.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

internal fun vaultWeekSummary(week: VaultWeek?): String? {
    week ?: return null
    val parts = listOfNotNull(
        week.signIns.takeIf { it > 0 }?.let { "$it ${if (it == 1) "sign-in" else "sign-ins"}" },
        week.payments.takeIf { it > 0 }?.let { "$it ${if (it == 1) "card use" else "card uses"}" },
        week.held.takeIf { it > 0 }?.let { "$it held" },
    )
    return if (parts.isEmpty()) null else "Vault this week: ${parts.joinToString(" · ")}"
}

internal fun reasonText(reason: LedgerReason?, fallback: String): String = when (reason?.kind) {
    "approved" -> "You approved it"
    "scheduleApproval" -> "You approved this schedule"
    "message" -> if (reason.whole) "You asked for it" else reason.text?.let { "You said “$it”" } ?: "Your message"
    "schedule" -> reason.text?.let { "Your schedule says “$it”" } ?: "Schedule"
    "standing" -> reason.text?.let { "Your standing instruction says “$it”" } ?: "Standing instruction"
    "rule" -> reason.text?.let { "Your rule says “$it”" } ?: "Your rule"
    else -> when (fallback) {
        "said_yes", "payment", "code_typed" -> "You approved it"
        "owner" -> "Requested by you"
        "asked" -> "You asked"
        "schedule" -> "Schedule"
        "always" -> "Always for this site"
        "allowed" -> "You allowed it"
        "revoked" -> "You removed access"
        "entered" -> "You entered it"
        "picked" -> "You chose it"
        "mailbox" -> "From your email"
        "readonly" -> "Read-only work"
        "background" -> "Background work"
        "injection" -> "A page had instructions"
        "unrequested" -> "You didn’t mention it"
        "rule" -> "Your rule"
        "check_failed" -> "The check failed"
        "answer_rejected" -> "The check gave no usable answer"
        else -> fallback.statusLabel()
    }
}

@Composable
private fun StatementRow(entry: LedgerEntry, home: Home, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val single = entry.actions.singleOrNull()
    val approved = entry.actions.any { it.because?.kind == "approved" }
    val readOnly = entry.actions.isNotEmpty() && entry.actions.all { it.read }
    val via = entry.channelLabel()?.takeIf { it != "web" }?.let { "via $it" }
    LogRow(entry.icon(), if (entry.error != null) colors.errorContainer else if (approved) colors.tertiaryContainer else colors.surfaceContainerHighest,
        single?.let { listOfNotNull(it.label, it.target).joinToString(" · ") } ?: entry.title,
        listOfNotNull(clock(entry.at), if (approved) "you approved it" else entry.source.sourceLabel(), via,
            "read only".takeIf { readOnly },
            entry.actions.size.takeIf { it > 1 }?.let { "$it app actions" }, "failed".takeIf { entry.error != null }).joinToString(" · "), entry.cost(), open)
}

internal fun VaultUse.title(): String {
    val label = when (action) {
        "card" -> "Card used"
        "sign_in" -> "Signed in to"
        "session" -> "Used a saved session"
        "code" -> "Used a code"
        "held" -> "Held for review"
        "asked" -> "Asked for permission"
        "permission" -> "Permission changed"
        "reveal" -> "Viewed on computer"
        "uncertain" -> "Access needs checking"
        else -> "Vault activity"
    }
    return when {
        origin.isBlank() -> label.removeSuffix(" to")
        action == "sign_in" -> "$label $origin"
        action == "card" -> "$label at $origin"
        else -> "$label · $origin"
    }
}

internal fun VaultUse.money() = amount?.let { amount ->
    runCatching {
        val currency = java.util.Currency.getInstance(amount.currency.uppercase())
        val digits = currency.defaultFractionDigits.coerceAtLeast(0)
        java.text.NumberFormat.getCurrencyInstance().apply {
            this.currency = currency
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }.format(java.math.BigDecimal.valueOf(amount.minor, digits))
    }.getOrNull()
}

/** A card's amount sits in the sentence, not in the cost column: it is the owner's purchase, not what Nod's work cost. */
@Composable
internal fun VaultRow(use: VaultUse, home: Home, dated: Boolean = false, open: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    LogRow(if (use.filter == ActivityFilter.Cards) NodIcons.Wallet else NodIcons.Key, colors.secondaryContainer, use.title(),
        listOfNotNull(if (dated) local(use.at) else clock(use.at), use.money()?.let { "$it, your purchase" }, reasonText(use.because, use.reason).replaceFirstChar { it.lowercase() })
            .joinToString(" · "), null, open)
}

@Composable
private fun VaultSheet(use: VaultUse, home: Home, openTask: ((String, Rect?) -> Unit)?, close: () -> Unit) {
    val task = home.tasks.firstOrNull { it.title == use.task || it.id == use.task }
    val itemKindLabel = when (use.itemKind) {
        "card" -> "Saved card"
        "login" -> "Saved login"
        "session" -> "Saved session"
        else -> null
    }
    WorkSheet(use.title(), close) {
        Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel {
                use.money()?.let {
                    Text(it, style = MaterialTheme.typography.headlineSmall)
                    Text("Your purchase, paid with your card. Not part of model spend.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemKindLabel?.let { Caption(it) }
                Text(reasonText(use.because, use.reason))
                if (use.origin.isNotBlank()) Caption(use.origin)
                if (use.task.isNotBlank()) Text("For “${task?.title ?: use.task}”")
                Caption(local(use.at))
            }
            if (task != null && openTask != null) Button({ close(); openTask(task.id, null) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Open task") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExportActivitySheet(
    today: LocalDate,
    monthStart: LocalDate,
    canShare: Boolean,
    busy: Boolean,
    error: String?,
    onShare: (ActivityExportRequest) -> Unit,
    onSave: (ActivityExportRequest) -> Unit,
    close: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(ExportRangeMode.ThisMonth) }
    var start by rememberSaveable { mutableStateOf(monthStart.toString()) }
    var end by rememberSaveable { mutableStateOf(today.toString()) }
    var showSession by rememberSaveable { mutableStateOf(false) }
    var session by rememberSaveable { mutableStateOf("") }
    val request = exportRange(mode, today, monthStart, start, end, if (showSession) session else "")
    val sessionInvalid = showSession && session.trim().isNotEmpty() && !wireUuid.matches(session.trim())
    val datesInvalid = mode == ExportRangeMode.Custom &&
        exportRange(ExportRangeMode.Custom, today, monthStart, start, end) == null
    WorkSheet("Export activity", close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Exports a UTF-8 CSV with times, requests, steps, actions, costs, and workspace command outputs.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ExportRangeMode.entries) { option ->
                    FilterChip(mode == option, { mode = option }, { Text(option.label) },
                        enabled = !busy, shape = MaterialTheme.shapes.extraSmall)
                }
            }
            if (mode == ExportRangeMode.Custom) {
                WorkField(start, { start = it }, "From (YYYY-MM-DD)", !busy)
                WorkField(end, { end = it }, "Through (YYYY-MM-DD)", !busy)
                if (datesInvalid) Text("Enter valid YYYY-MM-DD dates with From on or before Through.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            TextButton({ showSession = !showSession }, enabled = !busy) {
                Text(if (showSession) "Hide session filter" else "Filter by session ID")
            }
            if (showSession) {
                WorkField(session, { session = it }, "Session ID (UUID)", !busy)
                if (sessionInvalid) Text("Enter a valid UUID or leave blank for all sessions.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            WorkError(error)
            Button({ request?.let(onShare) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = canShare && request != null, shapes = pressMorph()) { Text("Share CSV") }
            OutlinedButton({ request?.let(onSave) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = canShare && request != null, shapes = pressMorph()) { Text("Save CSV to device") }
        }
    }
}

@Composable
private fun StatementSheet(entry: LedgerEntry, home: Home, work: WorkRepository, show: (String) -> Unit, close: () -> Unit) {
    val data = workRead(work to entry.id, home.refreshCount) { work.steps(entry.id) }
    val action = rememberWorkAction()
    val first = data.value
    var more by remember(entry.id, first) { mutableStateOf<List<LedgerStep>>(emptyList()) }
    val steps = first?.steps.orEmpty() + more
    val colors = MaterialTheme.colorScheme
    WorkSheet("Receipt", close) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 620.dp), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                    entry.receipt(first?.total).ifEmpty { null }?.let { Caption(it) }
                    Text(listOfNotNull(local(entry.at), entry.source.sourceLabel(), entry.channelLabel()?.let { "via $it" }).joinToString(" · "),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (entry.models.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            entry.models.forEach { used ->
                                val billing = when (used.billing) { "plan" -> "Plan"; "api" -> "API"; else -> used.billing?.statusLabel() }
                                val line = listOfNotNull(used.provider?.ifBlank { null }, used.model?.ifBlank { null }, billing).joinToString(" · ")
                                if (line.isNotEmpty()) Caption(line)
                            }
                        }
                    }
                    entry.error?.let { Text(it, color = colors.error) }
                    entry.actions.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(listOfNotNull(item.label, item.target).joinToString(" · "), Modifier.weight(1f))
                            if (item.read) StatusPill("Read only", quiet = true)
                        }
                        item.because?.let { Caption(reasonText(it, "")) }
                    }
                    entry.messageId?.let { id -> FilledTonalButton({ show(id) }, enabled = home.online, shapes = pressMorph()) { Text("Show in chat") } }
                }
            }
            if (data.error) item { WorkError("Couldn’t load statement steps.") { data.retry++ } }
            if (first == null && !data.error) item { WorkLoading() }
            if (first?.steps?.isEmpty() == true) item { Text("No steps recorded for this activity.") }
            items(steps) { step ->
                var expanded by remember { mutableStateOf(false) }
                Surface({ expanded = !expanded }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                    color = colors.surfaceContainerHigh) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(step.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (step.helper) StatusPill("Helper", quiet = true)
                            Icon(Icons.Default.ArrowDropDown, if (expanded) "Collapse step" else "Expand step")
                        }
                        Caption(listOfNotNull(step.kind.statusLabel(), local(step.at), step.costUsd?.let(::spendCostText),
                            "Failed".takeIf { step.failed }).joinToString(" · "))
                        if (expanded) {
                            step.detail?.let { Text(it) }
                            step.because?.let { Caption(reasonText(it, "")) }
                            step.command?.let { command ->
                                SelectionContainer { Text(command.command, style = NodMono) }
                                val full = workRead(work to command.id, home.refreshCount) { work.statementCommand(command.id) }
                                val loaded = full.value?.command
                                val exitCode = loaded?.exitCode ?: command.exitCode
                                val state = loaded?.state ?: command.state
                                val isHelper = loaded?.helper == true || command.helper
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(listOfNotNull(state.statusLabel(), exitCode?.let { code -> "Exit $code" }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall)
                                    if (isHelper) StatusPill("Helper", quiet = true)
                                }
                                val times = listOfNotNull(loaded?.startedAt?.let { "Started ${local(it)}" }, loaded?.finishedAt?.let { "Finished ${local(it)}" })
                                if (times.isNotEmpty()) Caption(times.joinToString(" · "))
                                WorkError("Couldn’t load command output.".takeIf { full.error }) { full.retry++ }
                                val output = loaded?.output
                                if (!output.isNullOrBlank()) SelectionContainer { Text(output, style = NodMono, color = colors.onSurfaceVariant) }
                                else if (loaded != null && !full.error) Caption("No output recorded.")
                                else if (loaded == null && !full.error) Text("Loading command output…")
                            }
                        }
                    }
                }
            }
            if (steps.size < (first?.total ?: 0)) item {
                WorkError(action.error)
                FilledTonalButton({
                    action.perform("Couldn’t load more steps.", explain = { (it as? HttpFailure)?.serverMessage() }) {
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
            base.month?.let { month ->
                val spent = if (month.spentUsd <= 0.0 && month.planUsage) "on your plan" else spendCostText(month.spentUsd)
                Caption("Spent so far this month: $spent")
            }
            WorkField(monthly, { monthly = it }, "Monthly limit (USD)", !action.busy, keyboard = keyboard)
            WorkField(task, { task = it }, "Per-task check-in (USD)", !action.busy, keyboard = keyboard)
            if (base.preparation != null) {
                WorkField(preparation, { preparation = it }, "Proactive work limit (USD)", !action.busy, keyboard = keyboard)
                preparationSummaryText(base.preparation)?.let { Caption(it) }
                if (base.preparation.exhausted) Text("Proactive work is paused until next month.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                else if (base.preparation.reached) Text("Some proactive work is paused because it doesn’t fit what’s left this month.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (!valid) Text("Enter a dollar amount of at least $1 with up to two decimal places.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            WorkError(action.error)
            Button({
                action.perform("Couldn’t save spending limits.", explain = { (it as? HttpFailure)?.serverMessage() }) {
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
