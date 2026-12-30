package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.ui.components.NodIcons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments

internal enum class TrustSegment { Memory, Vault, Rules }

@Composable
internal fun TrustScreen(
    home: Home, trust: TrustRepository, work: WorkRepository, padding: PaddingValues,
    requested: TrustSegment?, requestHandled: () -> Unit, openSkills: () -> Unit, openTask: (String) -> Unit, openActivity: () -> Unit,
) {
    var segment by rememberSaveable { mutableStateOf(TrustSegment.Memory) }
    LaunchedEffect(requested) {
        if (requested != null) {
            segment = requested
            requestHandled()
        }
    }
    key(segment) {
        when (segment) {
            TrustSegment.Memory -> MemoryScreen(trust, home.online, padding, segment, { segment = it }, openSkills, openActivity)
            TrustSegment.Vault -> VaultScreen(home, trust, work, padding, { segment = it }, openTask, openActivity)
            TrustSegment.Rules -> RulesScreen(trust, home.online, padding, { segment = it }, openActivity)
        }
    }
}

@Composable
internal fun TrustPageScreen(
    segment: TrustSegment, home: Home, trust: TrustRepository, work: WorkRepository, padding: PaddingValues,
    openSkills: () -> Unit, openTask: (String) -> Unit, openUsage: () -> Unit,
) {
    when (segment) {
        TrustSegment.Memory -> MemoryScreen(trust, home.online, padding, segment, null, openSkills, openUsage)
        TrustSegment.Vault -> VaultScreen(home, trust, work, padding, null, openTask, openUsage)
        TrustSegment.Rules -> RulesScreen(trust, home.online, padding, null, openUsage)
    }
}

internal fun LazyListScope.trustHeading(segment: TrustSegment, choose: ((TrustSegment) -> Unit)?, subtitle: String? = null) {
    if (choose == null) {
        subtitle?.let { item { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        return
    }
    item {
        TrustHeading("Trust")
        subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    item {
        // Memory packs its rows 2dp apart, so the segments bring their own breathing room.
        Box(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
            NodSegments(TrustSegment.entries.map { it.name }, segment.ordinal) { choose(TrustSegment.entries[it]) }
        }
    }
}

@Composable
internal fun TrustHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
}

internal fun LazyListScope.usageLink(openActivity: () -> Unit) {
    item {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            SettingsRow("Usage and limits", "Model spending and activity", io.github.ichiro786.nodandroid.ui.components.NodIcons.Wallet, openActivity)
        }
    }
}

@Composable
internal fun <T> TrustReadStatus(read: WorkRead<T>, error: String) {
    if (read.error) WorkError(error) { read.retry++ }
    else if (read.value == null) WorkLoading()
}

@Composable
internal fun TrustSheet(title: String, action: WorkAction, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    WorkSheet(title, { if (!action.busy) close() }, secure = true) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
            WorkError(action.error)
            if (action.busy) WorkLoading()
            FilledTonalButton(close, enabled = !action.busy) { Text("Close") }
        }
    }
}

@Composable
internal fun TrustConfirm(title: String, detail: String, actionLabel: String, close: () -> Unit, perform: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(detail) },
        shape = MaterialTheme.shapes.extraLarge,
        confirmButton = { TextButton(perform) { Text(actionLabel, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VaultScreen(
    home: Home, trust: TrustRepository, work: WorkRepository, padding: PaddingValues,
    choose: ((TrustSegment) -> Unit)?, openTask: (String) -> Unit, openActivity: () -> Unit,
) {
    val status = workRead(trust, home.refreshCount, keep = "vault") { trust.vault() }
    val activity = workRead(trust, home.refreshCount, keep = "vaultActivityPage") { trust.vaultActivity() }
    var pager by remember(activity.value) { mutableStateOf(activity.value?.let(VaultActivityPager::from)) }
    val action = rememberWorkAction()
    val colors = MaterialTheme.colorScheme
    var opened by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewingPayment by remember { mutableStateOf<Verification?>(null) }
    reviewingPayment?.let { request ->
        PaymentApprovalDialog(request, trust.paymentApi(), onSettled = { activity.retry++ }) {
            reviewingPayment = null
        }
    }
    status.value?.find { it.id == picked }?.let { entry ->
        VaultEntrySheet(entry, home, trust, { status.retry++; activity.retry++ }) { picked = null }
    }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        trustHeading(TrustSegment.Vault, choose, if (home.online) null else "Your computer is asleep or offline")
        item {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(76.dp).background(colors.tertiary, MaterialShapes.Clover4Leaf.toShape()),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Lock, null, tint = colors.onTertiary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("The model only sees names.", style = MaterialTheme.typography.headlineMedium)
                        Text("Logins and cards stay encrypted on your computer. Nod types them into private forms the model can’t read.")
                    }
                }
            }
        }
        activity.value?.week?.takeIf { it.signIns > 0 || it.payments > 0 || it.held > 0 }?.let { week ->
            item(key = "week") {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        VaultWeekStat("Sign-ins", week.signIns)
                        VaultWeekStat("Payments", week.payments)
                        VaultWeekStat("Held", week.held)
                    }
                }
            }
        }
        item { TrustReadStatus(status, "Couldn’t load vault status.") }
        status.value?.let { entries ->
            val logins = entries.filter { it.kind == "login" }
            val cards = entries.filter { it.kind == "card" }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(vaultSummary(entries), Modifier.weight(1f))
                    VaultActions(trust, home.online) { status.retry++ }
                }
            }
            val uses = pager?.entries.orEmpty()
            val complete = pager != null && pager?.next == null
            listOf("Logins" to logins, "Cards" to cards).forEach { (title, group) ->
                item { Text(title, Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium) }
                if (group.isEmpty()) item { Text(if (title == "Cards") "No cards yet." else "No logins yet.", Modifier.padding(start = 4.dp), color = colors.onSurfaceVariant) }
                val whole = title in opened || group.size <= 6
                items(if (whole) group else group.take(5), key = { it.id }) { entry ->
                    VaultEntryRow(entry, trust, home.online, entry.usageFromItems(uses, complete)) { picked = entry.id }
                }
                if (!whole) item { TextButton({ opened = opened + title }) { Text("View all (${group.size})") } }
            }
        }
        val waiting = home.tasks.filter { it.browserHandoff }
        if (waiting.isNotEmpty() || home.paymentRequests.isNotEmpty()) {
            item { Text("Waiting for you", Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium) }
            items(waiting, key = { "wait:${it.id}" }) { task ->
                VaultLine(NodIcons.Key, null, task.title, "Take over the page once to sign in", colors.errorContainer, colors.onErrorContainer, needed = true) { openTask(task.id) }
            }
            items(home.paymentRequests, key = { "pay:${it.id}" }) { payment ->
                val canReview = home.online && payment.id?.let(wireUuid::matches) == true && payment.kind == "payment"
                VaultLine(
                    NodIcons.Card,
                    null,
                    "A payment",
                    if (canReview) "Review details before approving" else "Type the security code on your computer",
                    colors.errorContainer,
                    colors.onErrorContainer,
                    needed = true,
                    open = if (canReview) ({ reviewingPayment = payment }) else null,
                )
            }
        }
        item { Text("Vault activity", Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() }, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium) }
        item { TrustReadStatus(activity, "Couldn’t load vault activity.") }
        pager?.let { state ->
            if (state.entries.isEmpty()) item { EmptyPanel("No vault activity yet") }
            items(state.entries, key = { it.id }) { item -> VaultActivityRow(item) }
            state.next?.let { cursor ->
                item {
                    OutlinedButton({
                        action.perform("Couldn’t load older activity.") {
                            val nextPage = trust.vaultActivity(cursor = cursor)
                            pager = state.append(nextPage, cursor)
                        }
                    }, enabled = home.online && !action.busy) {
                        Text(if (action.busy) "Loading…" else "Load older activity")
                    }
                }
            }
            item { WorkError(action.error) }
        }
        usageLink(openActivity)
    }
}

@Composable
private fun VaultWeekStat(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun VaultActivityRow(item: VaultActivityItem) {
    val colors = MaterialTheme.colorScheme
    val container = when (item.action) {
        "uncertain", "held" -> colors.errorContainer
        "card" -> colors.primaryContainer
        else -> colors.secondaryContainer
    }
    val ink = colors.contentColorFor(container).takeIf { it != Color.Unspecified } ?: colors.onSurface
    val icon = if (item.filter == ActivityFilter.Cards || item.itemKind == "card") NodIcons.Wallet else NodIcons.Key
    val detail = listOfNotNull(
        local(item.at),
        item.money()?.let { "$it, your purchase" },
        item.reasonText().replaceFirstChar { it.lowercase() },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(container, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title(), style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun String.site() = trim().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':').removePrefix("www.").lowercase()

/** Whether a line of vault activity is about [entry]. Cards carry no id there, so only a lone card can claim them. */
internal fun VaultUse.of(entry: VaultStatus) = if (entry.kind == "card") filter == ActivityFilter.Cards else
    filter == ActivityFilter.SignIns && origin.site().let { it.isNotEmpty() && it == (entry.origin?.ifBlank { null } ?: entry.label).site() }

/** "Used 2 times · last 9:42 AM". A count only when the whole history is loaded; otherwise just the last time. */
internal fun VaultStatus.usage(uses: List<VaultUse>, complete: Boolean): String? {
    val mine = uses.filter { it.of(this) }
    val last = mine.maxByOrNull { it.at } ?: return if (complete) "Not used yet" else null
    val times = if (mine.size == 1) "Used once" else "Used ${mine.size} times"
    return if (complete) "$times · last ${moment(last.at)}" else "Last used ${moment(last.at)}"
}

internal fun VaultStatus.usageFromItems(uses: List<VaultActivityItem>, complete: Boolean): String? {
    val mine = uses.filter { it.matchesEntry(this) }
    val last = mine.maxByOrNull { it.at } ?: return if (complete) "Not used yet" else null
    val times = if (mine.size == 1) "Used once" else "Used ${mine.size} times"
    return if (complete) "$times · last ${moment(last.at)}" else "Last used ${moment(last.at)}"
}

@Composable
private fun VaultEntryRow(entry: VaultStatus, trust: TrustRepository, online: Boolean, usage: String?, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val card = entry.kind == "card"
    val iconBytes = workRead(trust to "icon:${entry.id}", entry.id) {
        if (!card && !entry.unreadable) trust.vaultIcon(entry.id) else null
    }.value
    VaultLine(
        if (card) NodIcons.Card else null,
        entry.displayTitle.firstOrNull()?.uppercase(),
        entry.displayTitle,
        when {
            entry.unreadable -> "Needs attention on your computer"
            card -> usage ?: "You type the security code each time"
            else -> usage ?: entry.origin.orEmpty().site().takeIf { it.isNotEmpty() && it != entry.label.site() } ?: "Saved login"
        },
        if (card) colors.primaryContainer else colors.surfaceContainerHighest,
        if (card) colors.onPrimaryContainer else colors.onSurface,
        iconBytes = iconBytes,
        open = open,
    )
}

@Composable
private fun VaultLine(
    icon: ImageVector?,
    letter: String?,
    title: String,
    detail: String,
    fill: Color,
    ink: Color,
    needed: Boolean = false,
    iconBytes: ByteArray? = null,
    open: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Row(Modifier.heightIn(min = 72.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(fill, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                if (icon != null) Icon(icon, null, tint = ink)
                else VaultSiteGlyph(iconBytes, letter, ink)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (needed) Text("Needed", Modifier.background(colors.errorContainer, MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 5.dp), color = colors.onErrorContainer, style = MaterialTheme.typography.labelLarge)
            else if (open != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
    if (open != null) Surface(open, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, content = content)
    else Surface(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, content = content)
}

@Composable
private fun VaultEntrySheet(entry: VaultStatus, home: Home, trust: TrustRepository, changed: () -> Unit, close: () -> Unit) {
    val itemActivity = workRead(trust to "activity:${entry.id}", home.refreshCount) { trust.vaultActivity(item = entry.id) }
    var pager by remember(itemActivity.value) { mutableStateOf(itemActivity.value?.let(VaultActivityPager::from)) }
    val action = rememberWorkAction()
    val iconBytes = workRead(trust to "icon:${entry.id}", entry.id) {
        if (entry.kind == "login" && !entry.unreadable) trust.vaultIcon(entry.id) else null
    }.value
    WorkSheet(entry.displayTitle, close, secure = true) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(when {
                    entry.unreadable -> "Nod can’t read this entry. Open the vault on your computer to fix or replace it."
                    entry.kind == "card" -> "Nod asks before each payment, and you type the security code every time."
                    else -> "Nod fills this in for you. The model never sees the password."
                }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!entry.unreadable) item { VaultItem(entry, trust, home.online, changed, close, icon = iconBytes) }
            val rows = pager?.entries.orEmpty()
            item {
                Text(
                    if (rows.isEmpty() && itemActivity.value != null) "No recorded use" else "Where it was used",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            item { TrustReadStatus(itemActivity, "Couldn’t load activity for this entry.") }
            items(rows, key = { it.id }) { use -> VaultActivityRow(use) }
            pager?.next?.let { cursor ->
                item {
                    OutlinedButton({
                        action.perform("Couldn’t load older activity.") {
                            val nextPage = trust.vaultActivity(cursor = cursor, item = entry.id)
                            pager = pager?.append(nextPage, cursor)
                        }
                    }, enabled = home.online && !action.busy) {
                        Text(if (action.busy) "Loading…" else "Load older activity")
                    }
                }
            }
            item { WorkError(action.error) }
        }
    }
}

/** Common rules, ready to add. They are plain text like any other rule: the owner reads and saves them. */
internal val ruleIdeas = listOf("Always ask before sending anything to a new person." to "New people",
    "Ask before booking or cancelling anything." to "Bookings", "Ask before spending more than $20 of model usage on one task." to "Costly tasks",
    "Never contact anyone from work after 7 PM." to "Quiet evenings")

@Composable
private fun RulesScreen(
    trust: TrustRepository, online: Boolean, padding: PaddingValues,
    choose: ((TrustSegment) -> Unit)?, openActivity: () -> Unit,
) {
    val read = workRead(trust, online, keep = "rules") { trust.preferences() }
    val action = rememberWorkAction()
    var edited by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        trustHeading(TrustSegment.Rules, choose)
        item { TrustReadStatus(read, "Couldn’t load approval rules.") }
        read.value?.let { preferences ->
            item {
                val draft = edited ?: preferences.rules
                Panel {
                    Text("Your rules", style = MaterialTheme.typography.headlineMedium)
                    Text("Say it in your own words. Nod checks these before it acts.")
                    WorkField(draft, { edited = it }, "Rules", !action.busy, singleLine = false)
                    val ideas = ruleIdeas.filter { it.first !in draft }
                    if (ideas.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ideas.forEach { (rule, name) -> SuggestionChip({ edited = listOf(draft.trimEnd(), rule).filter { it.isNotEmpty() }.joinToString("\n") }, { Text(name) }, enabled = !action.busy,
                            icon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) }, shape = MaterialTheme.shapes.small) }
                    }
                    Text("${draft.length} / $RulesLimit", style = MaterialTheme.typography.labelLarge)
                    Button({
                        action.perform("Couldn’t save rules.") {
                            read.value = trust.saveRules(draft)
                            edited = null
                        }
                    }, enabled = online && !action.busy && draft != preferences.rules && draft.length <= RulesLimit,
                        modifier = Modifier.fillMaxWidth()) { Text("Save rules") }
                    WorkError(action.error)
                }
            }
        }
        item { Text("Always asks", Modifier.padding(start = 4.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(Triple(NodIcons.Card, "Payments", "Finished on your computer, with your security code"),
                    Triple(NodIcons.Key, "Saved sign-ins and vault access", "Confirmed on your computer"),
                    Triple(Icons.Default.Info, "Anything Nod can’t show you in full", "Reviewed on your computer")).forEachIndexed { index, (icon, title, detail) ->
                    Surface(shape = groupShape(index, 3), color = MaterialTheme.colorScheme.surfaceContainer) { SettingsRow(title, detail, icon) }
                }
            }
        }
        usageLink(openActivity)
    }
}
