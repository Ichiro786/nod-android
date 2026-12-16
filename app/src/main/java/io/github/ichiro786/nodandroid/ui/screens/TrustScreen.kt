package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.BelowPadding
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.fadeThroughEnter
import io.github.ichiro786.nodandroid.ui.fadeThroughExit

internal enum class TrustSegment { Memory, Vault, Rules }

@Composable
internal fun TrustScreen(
    home: Home, trust: TrustRepository, work: WorkRepository, padding: PaddingValues,
    requested: TrustSegment?, requestHandled: () -> Unit, openSkills: () -> Unit, openActivity: () -> Unit,
) {
    var segment by rememberSaveable { mutableStateOf(TrustSegment.Memory) }
    LaunchedEffect(requested) {
        if (requested != null) {
            segment = requested
            requestHandled()
        }
    }
    val direction = LocalLayoutDirection.current
    // The heading and segments stay mounted across segment changes; only the body below fades through.
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(
                start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                TrustHeading("Trust")
                if (segment == TrustSegment.Vault && !home.online) {
                    Text("Your Nod server is offline", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            NodSegments(TrustSegment.entries.map { it.name }, segment.ordinal) { segment = TrustSegment.entries[it] }
        }
        val body = BelowPadding(padding, top = 12.dp)
        AnimatedContent(
            targetState = segment,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = { fadeThroughEnter() togetherWith fadeThroughExit() using null },
            contentAlignment = Alignment.TopCenter,
            label = "Trust segment",
        ) { shown ->
            when (shown) {
                TrustSegment.Memory -> MemoryScreen(trust, home.online, body, openSkills, openActivity)
                TrustSegment.Vault -> VaultScreen(home, trust, work, body, openActivity)
                TrustSegment.Rules -> RulesScreen(trust, home.online, body, openActivity)
            }
        }
    }
}

/**
 * One Trust page pushed from Settings. No segmented control: the Settings header carries the title and Back,
 * which returns to Settings instead of leaving the user on the Trust tab.
 */
@Composable
internal fun TrustPageScreen(
    segment: TrustSegment, home: Home, trust: TrustRepository, work: WorkRepository, padding: PaddingValues,
    openSkills: () -> Unit, openUsage: () -> Unit,
) {
    when (segment) {
        TrustSegment.Memory -> MemoryScreen(trust, home.online, padding, openSkills, openUsage)
        TrustSegment.Vault -> VaultScreen(home, trust, work, padding, openUsage, offlineNote = true)
        TrustSegment.Rules -> RulesScreen(trust, home.online, padding, openUsage)
    }
}

@Composable
internal fun TrustHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
}

internal fun LazyListScope.usageLink(openActivity: () -> Unit) {
    item {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            SettingsRow("Usage and limits", "Model spending and activity", Icons.Default.Info, openActivity)
        }
    }
}

@Composable
internal fun <T> TrustReadStatus(read: WorkRead<T>, error: String) {
    if (read.error) WorkError(error) { read.retry++ }
    else if (read.value == null) LinearProgressIndicator(Modifier.fillMaxWidth())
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
            if (action.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(close, enabled = !action.busy) { Text("Close") }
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
    home: Home, trust: TrustRepository, work: WorkRepository, padding: PaddingValues, openActivity: () -> Unit,
    /** The Trust tab shows offline state above its segments; a pushed Vault page shows it in the list. */
    offlineNote: Boolean = false,
) {
    val status = workRead(trust, home.refreshCount) { trust.vault() }
    val activity = workRead(work, home.refreshCount) { work.vault() }
    var older by remember(activity.value) { mutableStateOf<List<VaultUse>>(emptyList()) }
    var next by remember(activity.value) { mutableStateOf(activity.value?.next) }
    val action = rememberWorkAction()
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (offlineNote && !home.online) item { Text("Your Nod server is offline", color = colors.onSurfaceVariant) }
        item {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer) {
                Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(60.dp).background(colors.tertiary, MaterialShapes.Clover4Leaf.toShape()),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Lock, null, tint = colors.onTertiary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("The model only sees names.", style = MaterialTheme.typography.headlineSmall)
                        Text("Logins and cards stay encrypted on your Nod server. Manage and view saved secrets on your computer.")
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
                    Text("${logins.size} logins · ${cards.size} cards", Modifier.weight(1f))
                    Surface(shape = MaterialTheme.shapes.medium, color = colors.secondaryContainer) {
                        Text("Computer only", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            listOf("Logins" to logins, "Cards" to cards).forEach { (title, group) ->
                item { Text(title, style = MaterialTheme.typography.titleMedium) }
                if (group.isEmpty()) item { Text("None saved", color = colors.onSurfaceVariant) }
                items(group) { entry ->
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
                        val detail = when {
                            entry.unreadable -> "Needs attention on your computer"
                            entry.kind == "card" -> "Payment approvals stay on your computer"
                            else -> entry.origin.orEmpty().ifBlank { "Saved login" }
                        }
                        SettingsRow(entry.displayTitle, detail,
                            if (entry.kind == "card") Icons.Default.AccountBox else Icons.Default.Lock)
                    }
                }
            }
        }
        item { Text("Vault activity", style = MaterialTheme.typography.titleMedium) }
        item { TrustReadStatus(activity, "Couldn’t load vault activity.") }
        activity.value?.let { page ->
            val rows = (page.entries + older).distinctBy { it.id }
            if (rows.isEmpty()) item { Text("No vault activity yet", color = colors.onSurfaceVariant) }
            items(rows, key = { it.id }) { use -> VaultRow(use, home) }
            next?.let { cursor ->
                item {
                    OutlinedButton({
                        action.perform("Couldn’t load older activity.") {
                            val nextPage = work.vault(cursor)
                            older = older + nextPage.entries
                            next = nextPage.next
                        }
                    }, enabled = home.online && !action.busy) { Text("Load older activity") }
                }
            }
            item { WorkError(action.error) }
        }
        usageLink(openActivity)
    }
}

@Composable
private fun RulesScreen(
    trust: TrustRepository, online: Boolean, padding: PaddingValues, openActivity: () -> Unit,
) {
    val read = workRead(trust, online) { trust.preferences() }
    val action = rememberWorkAction()
    var edited by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { TrustReadStatus(read, "Couldn’t load approval rules.") }
        read.value?.let { preferences ->
            item {
                val draft = edited ?: preferences.rules
                Panel {
                    Text("Approval rules", style = MaterialTheme.typography.headlineMedium)
                    Text("Tell Nod when to ask and what to check before acting.")
                    WorkField(draft, { edited = it }, "Rules", !action.busy, singleLine = false)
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
        item { Panel { Text("Payment, saved sign-ins, vault and unclear approvals are computer only.") } }
        usageLink(openActivity)
    }
}
