package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.GrowSpot
import io.github.ichiro786.nodandroid.ui.components.*

internal data class InboxItem(val id: String, val title: String, val detail: String, val at: String, val message: Message? = null, val task: Task? = null) {
    val pending get() = task != null || message?.pending == true
}

internal enum class DigestTab(val label: String) {
    All("All"),
    Waiting("Waiting"),
    Digests("Digests"),
    Runs("Runs"),
    Prepared("Prepared"),
}

internal fun Home.inboxItems(): List<InboxItem> {
    val rows = inbox()
    val name = bot?.name ?: "Nod"
    val asked = rows.map { it.id }.toSet()
    val runByMessage = runs.mapNotNull { run -> run.messageId?.let { it to run } }.toMap()
    val scheduleTitles = schedules.associate { it.id to it.title }
    val messages = rows.map { message ->
        val run = runByMessage[message.id]
        val title = when {
            message.approval != null -> message.approval.title.ifBlank { "Approval requested" }
            message.openQuestion -> message.replyText.lineSequence().firstOrNull { line -> line.isNotBlank() }?.trim() ?: "Waiting for your answer"
            message.answerChoices != null && message.pending -> "Question for your computer"
            run?.title?.isNotBlank() == true -> run.title
            run != null && scheduleTitles[run.scheduleId]?.isNotBlank() == true -> scheduleTitles.getValue(run.scheduleId)
            message.id in firstBriefIds -> "Morning brief"
            else -> "Schedule delivery"
        }
        val detail = listOfNotNull(
            message.approval?.app?.ifBlank { null },
            run?.delivery?.label(),
            "Quiet check".takeIf { run?.quiet == true },
            "Model failed".takeIf { run?.modelFailed == true },
            message.speakerName ?: name,
        ).distinct().joinToString(" · ")
        InboxItem(message.id, title, detail, message.createdAt, message = message)
    }
    val waiting = tasks.filter { it.status == "needs_you" && it.questionMessageId !in asked }
        .map { InboxItem(it.id, it.title, it.question ?: it.now, it.updatedAt, task = it) }
    return (messages.filter { it.pending } + waiting) + messages.filterNot { it.pending }
}

@Composable
internal fun Inbox(
    home: Home,
    repository: NodRepository,
    openTask: (String, Rect?) -> Unit,
    openChat: () -> Unit,
    openPrepared: ((String) -> Unit)? = null,
    openSchedule: (() -> Unit)? = null,
    work: WorkRepository? = null,
    budget: PreparationLimit? = null,
) {
    val rows = remember(home.messages, home.tasks, home.runs, home.schedules, home.answered, home.hidden, home.verification, home.firstBriefIds) {
        home.inboxItems()
    }
    val prepared = remember(home.messages, home.runs, home.schedules, home.hidden, home.verification, home.origin) {
        home.preparedLinks()
    }
    var all by remember(home.botId) { mutableStateOf(false) }
    var tab by rememberSaveable(home.botId) { mutableStateOf(DigestTab.All) }
    val action = rememberWorkAction()
    fun open(item: InboxItem, origin: Rect?) {
        if (item.task != null) { all = false; openTask(item.task.id, origin) }
        else action.perform("This message is no longer available.") {
            repository.jumpTo(item.id)
            all = false
            openChat()
        }
    }
    fun jumpToMessage(id: String) {
        action.perform("This message is no longer available.") {
            repository.jumpTo(id)
            all = false
            openChat()
        }
    }
    @Composable fun Mark(item: InboxItem) = WorkShape(if (item.pending) "needs_you" else "done", raised = item.pending)
    val (pending, delivered) = rows.partition { it.pending }
    val needsScheduleReview = home.schedules.any { it.needsInstruction || it.lastRun?.modelFailed == true }
    val canOpenCenter = openPrepared != null || rows.isNotEmpty() || prepared.isNotEmpty() || home.runs.isNotEmpty() || home.schedules.isNotEmpty() || work != null
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pending.isEmpty()) Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.tertiaryContainer,
            contentColor = colors.onTertiaryContainer) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Check, null)
                Text(
                    if (home.online) "Nothing needs your nod" else "Nothing was waiting when Nod was last connected",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        val view: (() -> Unit)? = if (canOpenCenter) ({ all = true }) else null
        pending.singleOrNull()?.let { item ->
            val spot = remember { GrowSpot() }
            Surface({ open(item, spot.origin()) }, Modifier.fillMaxWidth().onPlaced(spot::place), enabled = !action.busy, shape = MaterialTheme.shapes.extraLarge, color = colors.secondaryContainer) {
                Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Mark(item)
                    Column(Modifier.weight(1f)) {
                        Text("Needs your nod", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        if (item.detail.isNotBlank()) Text(item.detail, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                }
            }
        }
        if (pending.size > 1) Rail("Needs your nod", pending.take(8), { it.id }, pending.size, view) { item ->
            val spot = remember { GrowSpot() }
            RailCard(item.title, item.detail, moment(item.at), Modifier.onPlaced(spot::place), urgent = true, enabled = !action.busy,
                mark = { Mark(item) }) { open(item, spot.origin()) }
        }
        SettingsGroup(null) { ProactiveWork(home.online, budget) }
        if (delivered.isNotEmpty()) Rail("Delivered", delivered.take(8), { it.id }, all = view) { item ->
            RailCard(item.title, item.detail, moment(item.at), enabled = !action.busy, mark = { Mark(item) }) { open(item, null) }
        }
        if (prepared.isNotEmpty() && openPrepared != null) {
            Rail("Prepared work", prepared.take(8), { it.id }, prepared.size, { tab = DigestTab.Prepared; all = true }) { ref ->
                RailCard(ref.title, "Prepared draft", moment(ref.at), mark = { WorkShape("done") }) {
                    openPrepared(ref.id)
                }
            }
        }
        if (canOpenCenter && (pending.size <= 1 && delivered.isEmpty())) {
            FilledTonalButton({ all = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (needsScheduleReview) "Open digest center · Needs review" else "Open digest center")
            }
        }
        WorkError(action.error)
    }
    if (all) DigestCenterSheet(
        home = home,
        rows = rows,
        repository = repository,
        selectedTab = tab,
        onSelectTab = { tab = it },
        work = work,
        action = action,
        onOpenItem = { open(it, null) },
        onOpenMessage = ::jumpToMessage,
        onOpenPrepared = openPrepared?.let { navigate -> { id -> all = false; navigate(id) } },
        onOpenSchedule = openSchedule?.let { navigate -> { all = false; navigate() } },
        close = { all = false },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DigestCenterSheet(
    home: Home,
    rows: List<InboxItem>,
    repository: NodRepository,
    selectedTab: DigestTab,
    onSelectTab: (DigestTab) -> Unit,
    work: WorkRepository?,
    action: WorkAction,
    onOpenItem: (InboxItem) -> Unit,
    onOpenMessage: (String) -> Unit,
    onOpenPrepared: ((String) -> Unit)?,
    onOpenSchedule: (() -> Unit)?,
    close: () -> Unit,
) {
    val allRunsRead = work?.let { repo ->
        workRead(repo, home.refreshCount, keep = "digestRuns") { repo.allRuns(limit = 40) }
    }
    val firstRuns = allRunsRead?.value
    var extraRuns by remember(work, firstRuns?.nextCursor) { mutableStateOf<List<Run>>(emptyList()) }
    var nextCursor by remember(work, firstRuns?.nextCursor) { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var expandedRun by rememberSaveable { mutableStateOf<String?>(null) }
    var linkError by remember { mutableStateOf<String?>(null) }
    val remoteRuns = (firstRuns?.runs.orEmpty() + extraRuns).distinctBy { it.id.ifBlank { "${it.scheduleId}:${it.createdAt}" } }
    val scopedScheduleIds = remember(home.schedules) { home.schedules.map { it.id }.toSet() }
    val scopedMessageIds = remember(home.messages) { home.messages.map { it.id }.toSet() }
    val runs = remember(remoteRuns, home.runs, scopedScheduleIds, scopedMessageIds) {
        val merged = (remoteRuns + home.runs).distinctBy { it.id.ifBlank { "${it.scheduleId}:${it.createdAt}" } }
        merged.filter { it.scheduleId in scopedScheduleIds || (it.messageId != null && it.messageId in scopedMessageIds) || it.title == "Your first morning brief" }
            .sortedByDescending { it.createdAt }
    }
    val api = repository.remote
    val client = if (api != null && home.offers(Extension.Issues)) remember(api, home.thread) {
        HostExtensions(api) { repository.home.value }
    } else null
    val issues = client?.let { workRead(it, Unit) { it.issues() } }
    val history = if (selectedTab == DigestTab.Prepared && api != null && home.online) {
        // Bot status and order change while work runs. Only a different set of chats needs another scan.
        val chats = remember(home.bots) { home.bots.map { it.id }.toSet() }
        key(home.thread, home.botId, chats, home.hidden, home.verification) {
            workRead(api, Unit) { api.preparedHistory(home) }
        }
    } else null
    val prepared = remember(home.messages, home.runs, home.schedules, home.hidden, home.verification,
        home.origin, home.botId, remoteRuns, history?.value, issues?.value) {
        val linked = home.preparedLinks(remoteRuns) + history?.value?.links.orEmpty()
        val queue = issues?.value.orEmpty().map { PreparedLink(it.id, it.title, "") }
        (queue + linked).distinctBy { it.id }
    }
    val cursor = if (extraRuns.isEmpty()) firstRuns?.nextCursor else nextCursor
    val (waiting, delivered) = rows.partition { it.pending }
    val colors = MaterialTheme.colorScheme
    WorkSheet("Digest center", close) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (home.schedules.isNotEmpty() || onOpenSchedule != null) {
                val activeCount = home.schedules.count { it.enabled }
                val pausedCount = home.schedules.size - activeCount
                val attentionCount = home.schedules.count { it.needsInstruction || it.lastRun?.modelFailed == true || it.activeRun?.status == "waiting" }
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = if (attentionCount > 0) colors.errorContainer else colors.surfaceContainer) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                listOfNotNull(
                                    "$activeCount active".takeIf { home.schedules.isNotEmpty() },
                                    "$pausedCount paused".takeIf { pausedCount > 0 },
                                ).joinToString(" · ").ifBlank { "Schedules" },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (attentionCount > 0) colors.onErrorContainer else colors.onSurface,
                            )
                            if (attentionCount > 0) {
                                Text(
                                    "$attentionCount ${if (attentionCount == 1) "schedule needs" else "schedules need"} attention",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onErrorContainer,
                                )
                            }
                        }
                        if (onOpenSchedule != null) {
                            TextButton(onOpenSchedule, Modifier.heightIn(min = 48.dp)) { Text("Schedules") }
                        }
                    }
                }
            }
            LazyRow(Modifier.bleed(20.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DigestTab.entries) { entry ->
                    FilterChip(
                        selected = selectedTab == entry,
                        onClick = { onSelectTab(entry) },
                        label = { Text(entry.label) },
                        leadingIcon = if (selectedTab == entry) {
                            { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                        } else null,
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                }
            }
            WorkError(action.error)
            WorkError(linkError)
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 520.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val showWaiting = selectedTab == DigestTab.All || selectedTab == DigestTab.Waiting
                val showDigests = selectedTab == DigestTab.All || selectedTab == DigestTab.Digests
                val showPrepared = selectedTab == DigestTab.All || selectedTab == DigestTab.Prepared
                val showRuns = selectedTab == DigestTab.All || selectedTab == DigestTab.Runs
                if (showWaiting && waiting.isNotEmpty()) {
                    item(key = "hdr-waiting") { Text("Needs your nod", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
                    items(waiting, key = { "wait:${it.id}" }) { item ->
                        DigestRow(item, true, !action.busy) { onOpenItem(item) }
                    }
                }
                if (showDigests && delivered.isNotEmpty()) {
                    item(key = "hdr-digests") { Text("Delivered digests", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
                    items(delivered, key = { "digest:${it.id}" }) { item ->
                        DigestRow(item, false, !action.busy) { onOpenItem(item) }
                    }
                }
                if (selectedTab == DigestTab.Prepared) item(key = "prepared-status") {
                    Column {
                        when {
                            !home.online || api == null -> Text("Offline · Only loaded links are shown. Reconnect to search history.")
                            issues == null -> Text("Full queue and feedback · Needs host support (proactive-v1).")
                            issues.error -> WorkError("Couldn’t load the host queue.") { issues.retry++ }
                            issues.value == null -> Text("Checking the host queue…")
                            else -> Text("${issues.value.orEmpty().size} host check-ins · Historical links may include closed work.")
                        }
                        if (history != null) when {
                            history.error -> WorkError("Couldn’t search chat history.") { history.retry++ }
                            history.value == null -> Text("Searching main chat and bots…")
                            else -> {
                                Text("Includes links from host search results. Older or unlinked drafts may be missing.")
                                if (history.value!!.failures > 0) WorkError("Some chats couldn’t be searched.") { history.retry++ }
                            }
                        }
                    }
                }
                if (showPrepared && prepared.isNotEmpty()) {
                    item(key = "hdr-prepared") { Text("Prepared work", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
                    items(prepared, key = { "prep:${it.id}" }) { ref ->
                        Panel {
                            Text(ref.title, style = MaterialTheme.typography.titleMedium)
                            Caption(if (ref.at.isBlank()) "Host check-in" else moment(ref.at))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (onOpenPrepared != null) {
                                    FilledTonalButton({ onOpenPrepared(ref.id) }, Modifier.heightIn(min = 48.dp)) {
                                        Text("Open prepared work")
                                    }
                                }
                                if (ref.messageId != null) {
                                    OutlinedButton({ onOpenMessage(ref.messageId) }, Modifier.heightIn(min = 48.dp), enabled = home.online && !action.busy) {
                                        Text("Show in chat")
                                    }
                                }
                            }
                        }
                    }
                }
                if (showRuns) {
                    item(key = "hdr-runs") { Text("Schedule runs", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
                    if (allRunsRead?.error == true) {
                        item(key = "runs-error") { WorkError("Couldn’t load schedule runs.") { allRunsRead.retry++ } }
                    }
                    if (work != null && firstRuns == null && allRunsRead?.error != true && runs.isEmpty()) {
                        item(key = "runs-loading") { WorkLoading() }
                    }
                    val listedRuns = if (selectedTab == DigestTab.All) runs.take(8) else runs
                    items(listedRuns, key = { "run:${it.id.ifBlank { "${it.scheduleId}:${it.createdAt}" }}" }) { run ->
                        val runKey = run.id.ifBlank { "${run.scheduleId}:${run.createdAt}" }
                        RunRowCard(
                            run = run,
                            expanded = expandedRun == runKey,
                            onToggleExpand = { expandedRun = if (expandedRun == runKey) null else runKey },
                            onLinkError = { linkError = it },
                            showTitle = true,
                            origin = home.origin,
                            online = home.online && !action.busy,
                            openMessage = { id -> onOpenMessage(id) },
                            openPrepared = onOpenPrepared,
                        )
                    }
                    if (selectedTab == DigestTab.All && runs.size > 8) {
                        item(key = "runs-more-tab") {
                            TextButton({ onSelectTab(DigestTab.Runs) }, Modifier.heightIn(min = 48.dp)) {
                                Text("View all runs (${runs.size})")
                            }
                        }
                    }
                    if (selectedTab == DigestTab.Runs && cursor != null && work != null) {
                        item(key = "runs-more") {
                            FilledTonalButton({
                                loadingMore = true
                                action.perform("Couldn’t load earlier runs.") {
                                    try {
                                        val page = work.allRuns(40, cursor)
                                        extraRuns = (extraRuns + page.runs).distinctBy { it.id.ifBlank { "${it.scheduleId}:${it.createdAt}" } }
                                        nextCursor = page.nextCursor
                                    } finally {
                                        loadingMore = false
                                    }
                                }
                            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = home.online && !action.busy && !loadingMore) {
                                Text(if (loadingMore) "Loading…" else "Earlier runs")
                            }
                        }
                    }
                }
                val empty = when (selectedTab) {
                    DigestTab.All -> waiting.isEmpty() && delivered.isEmpty() && prepared.isEmpty() && runs.isEmpty()
                    DigestTab.Waiting -> waiting.isEmpty()
                    DigestTab.Digests -> delivered.isEmpty()
                    DigestTab.Prepared -> prepared.isEmpty() && (history == null || history.value != null) && (issues == null || issues.value != null)
                    DigestTab.Runs -> runs.isEmpty() && (firstRuns != null || work == null)
                }
                if (empty) {
                    item(key = "empty") {
                        EmptyPanel(
                            when (selectedTab) {
                                DigestTab.Waiting -> "Nothing is waiting on you."
                                DigestTab.Digests -> "No delivered digests yet."
                                DigestTab.Prepared -> "No prepared items found in the available results."
                                DigestTab.Runs -> "No schedule runs recorded yet."
                                DigestTab.All -> "Your digest center is quiet right now."
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DigestRow(item: InboxItem, urgent: Boolean, enabled: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        open,
        Modifier.fillMaxWidth().heightIn(min = 72.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = if (urgent) colors.secondaryContainer else colors.surfaceContainer,
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WorkShape(if (urgent) "needs_you" else "done", raised = urgent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text("${item.detail} · ${moment(item.at)}", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}
