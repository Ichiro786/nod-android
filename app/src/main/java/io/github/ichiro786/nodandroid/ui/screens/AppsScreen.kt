package io.github.ichiro786.nodandroid.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as railItems
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl

@Composable
internal fun AppsScreen(
    library: LibraryRepository, padding: PaddingValues, proposedId: String?, onChannel: (String) -> Unit,
) {
    val context = LocalContext.current
    val action = rememberWorkAction()
    var refresh by remember { mutableIntStateOf(0) }
    val apps = workRead(library, refresh, keep = "apps") { library.apps() }
    val catalog = workRead(library, Unit, keep = "catalog") { library.catalog() }
    val channels = workRead(library, refresh, keep = "channels") { library.channelSettings() }
    val liveChannels = workRead(library, refresh, keep = "channelsLive") { library.channels() }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var connected by rememberSaveable { mutableStateOf(false) }
    var filters by remember { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf<String?>(null) }
    var mcp by rememberSaveable { mutableStateOf(false) }
    var rename by rememberSaveable { mutableStateOf<String?>(null) }
    var proposal by rememberSaveable(proposedId) { mutableStateOf(proposedId) }
    var paste by rememberSaveable { mutableStateOf(false) }
    val signIn by library.signIn.collectAsStateWithLifecycle()
    var paused by remember(signIn?.url) { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf<NodIntegration?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var revocationWarning by rememberSaveable { mutableStateOf(false) }
    val accounts = apps.value ?: library.cachedApps
    val services = catalog.value ?: library.cachedCatalog
    val groups = remember(services, accounts) { integrationGroups(services.orEmpty(), accounts.orEmpty()) }
    val visible = remember(groups, query, category, connected) { groups.filter { it.matches(query, category, connected) } }
    val selected = groups.find { it.service.slug == manage }
    val categories = remember(groups) { groups.flatMap { it.service.categories }.distinct().sorted() }

    fun complete() {
        library.clearSignIn()
        proposal = null
        mcp = false
        refresh++
        notice = "App connected."
    }

    suspend fun handleLaunch(result: AppLaunch, name: String, fromDiscovery: Boolean = false) {
        val url = result.url
        when {
            url == null && result.ok -> complete()
            url == null -> notice = "Nod didn’t return a sign-in link."
            discoveryId(url, library.origin) != null -> {
                manage = null
                mcp = false
                proposal = discoveryId(url, library.origin)
            }
            httpsAddress(url) != null -> {
                val signInUrl = if (fromDiscovery) url else url.toHttpUrl().toString()
                library.beginSignIn(AppSignIn(name, signInUrl, proposal.takeIf { fromDiscovery },
                    expiresAt = System.currentTimeMillis() + maxSetupAge))
            }
            else -> notice = "Nod returned a sign-in address this phone can’t open."
        }
    }

    fun connect(group: IntegrationGroup, account: NodIntegration? = null) {
        action.perform("Couldn’t start sign-in. Check your server address and try again.", ::connectBlocker) {
            val template = if (account == null) group.additionalAccountTemplate else null
            handleLaunch(library.connect(group.service.slug, account?.connectionId ?: template, template != null), group.service.name)
        }
    }

    var showAll by rememberSaveable { mutableStateOf(false) }
    val browsing = !showAll && query.isBlank() && category == null && !connected
    val browseState = rememberLazyGridState()
    val resultsState = rememberLazyGridState()
    val grid = if (browsing) browseState else resultsState
    LaunchedEffect(paused) { if (paused) grid.scrollToItem(0) }
    LaunchedEffect(browsing) { if (!browsing) resultsState.scrollToItem(0) }
    BackHandler(!browsing) {
        query = ""
        category = null
        connected = false
        showAll = false
    }
    LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.widthIn(max = 640.dp).fillMaxSize(), state = grid,
        contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.graphicsLayer {
                alpha = 1f - (grid.firstVisibleItemScrollOffset.toFloat() / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
            }) {
                Text("Apps", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                NodSegments(listOf("All", "Connected"), if (connected) 1 else 0) { connected = it == 1 }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { TrustSearch(query, { if (library.safeInput(it)) query = it.take(200) }, "Search apps") }
                    OutlinedButton({ filters = true }) { Text(category ?: "Categories", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 92.dp)) }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkError(if (apps.error) "Couldn’t load your connected apps." else null) { apps.retry++ }
                if (!connected) WorkError(if (catalog.error) "Couldn’t load the app catalog." else null) { catalog.retry++ }
                WorkError(action.error)
                if (paused && signIn != null) Panel {
                    Text("Finish or cancel the current sign-in before connecting another app.")
                    FilledTonalButton({ paused = false }) { Text("Resume app sign-in") }
                }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
                if (accounts == null && !apps.error || !connected && services == null && !catalog.error) {
                    WorkLoading()
                } else if (visible.isEmpty() && !apps.error && (connected || !catalog.error)) {
                    when {
                        query.isNotBlank() || category != null -> EmptyPanel("No matching apps") { query = ""; category = null }
                        connected -> EmptyPanel("No apps connected", "Choose All to browse apps you can connect.")
                        else -> EmptyPanel("No apps available", "Your computer returned an empty catalog.")
                    }
                }
            }
        }
        items(if (browsing) visible.take(6) else visible, key = { it.service.slug }) { group ->
            AppTile(group, library, !action.busy && signIn == null) { manage = group.service.slug }
        }
        if (browsing && visible.size > 6) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedButton({ showAll = true }, Modifier.fillMaxWidth()) { Text("View all ${visible.size} apps") }
            }
        }
        if (query.isBlank() && category == null && !showAll) item(key = "channels", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Where Nod talks to you", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() })
                Text("One conversation everywhere. Questions go to wherever you wrote last.")
                ChannelRow("This phone", "Approvals and check-ins in chat", "On", "phone")
                WorkError(if (channels.error) "Couldn’t load channel status." else null) { channels.retry++ }
                liveChannels.value?.error?.takeIf { top ->
                    top.isNotBlank() && liveChannels.value?.channels.orEmpty().none { it.error == top }
                }?.let { WorkError(it) }
                for ((id, name, subtitle) in channelOptions) {
                    val status = channels.value?.channels?.find { it.provider == id }
                    val live = liveChannels.value?.channel(id)
                    val label = status?.statusWith(live) ?: when {
                        live?.available == false -> "Connection failed"
                        live?.status == "configured" -> "Connected"
                        live?.status == "setup_required" -> "Needs setup"
                        channels.value != null -> "Set up"
                        else -> "Open"
                    }
                    val detail = listOfNotNull(
                        live?.error?.takeIf { it.isNotBlank() },
                        live?.lastMessageAt?.let { "Last message · ${moment(it)}" },
                    ).joinToString(" · ").ifBlank { subtitle }
                    ChannelRow(name, detail, label, id) { onChannel(id) }
                }
            }
        }
        if (browsing && visible.size > 6) {
            items(categories, key = { "category:$it" }, span = { GridItemSpan(maxLineSpan) }) { name ->
                val entries = remember(visible, name) { visible.filter { name in it.service.categories } }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        if (entries.size > 2) TextButton({ category = name }) { Text("View all (${entries.size})") }
                    }
                    LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        railItems(entries, key = { it.service.slug }) { group ->
                            AppTile(group, library, !action.busy && signIn == null, Modifier.width(132.dp)) { manage = group.service.slug }
                        }
                    }
                }
            }
        }
        if (query.isBlank() && category == null) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ mcp = true }, Modifier.fillMaxWidth(), enabled = signIn == null) { Text("+  Add an MCP server") }
                FilledTonalButton({ paste = true }, Modifier.fillMaxWidth(), enabled = signIn == null) { Text("Open an app setup link") }
            }
        }
    }

    if (revocationWarning) ConnectionForm("Revoke access with the provider", { revocationWarning = false }) {
        Text("Nod removed this account, but the provider token may still work. Revoke Nod’s access in the provider’s security settings.")
        Button({ revocationWarning = false }) { Text("Got it") }
    }
    if (filters) ConnectionForm("Categories", { filters = false }) {
        FilledTonalButton({ category = null; filters = false }) { Text("All categories") }
        categories.forEach { name ->
            FilledTonalButton({ category = name; filters = false }) { Text(name) }
        }
    }
    if (selected != null && !revocationWarning && !mcp && rename == null && signIn == null && disconnect == null && proposal == null) {
        ConnectionForm(selected.service.name, { if (!action.busy) manage = null }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppMark(selected.service.slug, selected.service.name,
                    iconPaths = selected.iconPaths(), library = library)
                selected.service.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            WorkError(action.error)
            selected.accounts.forEach { account ->
                Panel {
                    val identity = listOfNotNull(account.accountName, account.accountEmail).distinct().joinToString(" · ")
                    Text(identity.ifBlank { account.name }, style = MaterialTheme.typography.titleMedium)
                    val meta = listOfNotNull(
                        when {
                            account.disconnectPending -> "Removal pending"
                            account.connected -> "Connected"
                            else -> "Reconnect required"
                        },
                        account.triggerSummary(),
                        account.checkedAt?.let { "Checked ${moment(it)}" },
                    ).joinToString(" · ")
                    Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (account.accessPaths.any { it.kind == "mcp" }) {
                        Text("This host manages MCP access by account. Separate permissions for each bot aren’t available.")
                    }
                    WorkActions {
                        if (!account.disconnectPending && account.canReconnect) {
                            FilledTonalButton({ connect(selected, account) }, enabled = !action.busy) { Text("Reconnect") }
                        }
                        OutlinedButton({ disconnect = account }, enabled = !action.busy) {
                            Text(if (account.disconnectPending) "Retry disconnect" else "Disconnect")
                        }
                    }
                }
            }
            if (selected.accounts.any { it.canRename }) {
                OutlinedButton({ rename = selected.service.slug }, Modifier.fillMaxWidth()) { Text("Rename MCP server") }
            }
            if (selected.accounts.none { it.savedLogin || it.browserUrl != null }) {
                Button({ connect(selected) }, Modifier.fillMaxWidth(), enabled = !action.busy && selected.canAddAccount) {
                    Text(if (selected.accounts.isEmpty()) "Connect" else "Add another account")
                }
            }
        }
    }
    disconnect?.let { account ->
        ConnectionForm("Disconnect account?", { if (!action.busy) disconnect = null }) {
            Text(account.accountEmail ?: account.accountName ?: account.name)
            WorkError(action.error)
            Button({
                action.perform("Couldn’t disconnect this account.") {
                    try {
                        val result = library.disconnect(account.slug, requireNotNull(account.connectionId))
                        revocationWarning = result.needsRevocation
                        apps.value = library.cachedApps
                        manage = null
                        disconnect = null
                        notice = "Account disconnected."
                    } finally {
                        refresh++
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text("Disconnect") }
            OutlinedButton({ disconnect = null }, enabled = !action.busy) { Text("Keep account") }
        }
    }
    if (mcp) McpForm(library, { mcp = false }) { id ->
        proposal = id
        mcp = false
    }
    rename?.let { slug ->
        var name by rememberSaveable(slug) { mutableStateOf(selected?.service?.name.orEmpty()) }
        ConnectionForm("Rename MCP server", { if (!action.busy) rename = null }) {
            WorkField(name, { if (library.safeInput(it)) name = it.take(80) }, "Name", !action.busy)
            WorkError(action.error)
            Button({
                action.perform("Couldn’t rename this MCP server.") {
                    library.renameMcp(slug, name.trim())
                    rename = null
                    refresh++
                }
            }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && !action.busy) { Text("Save name") }
        }
    }
    if (paste) {
        var link by remember { mutableStateOf("") }
        val id = discoveryId(link, library.origin)
        ConnectionForm("Open an app setup link", { paste = false }) {
            Text("Paste the setup link Nod shared in chat.")
            WorkField(link, { link = it.take(4096) }, "Setup link")
            if (link.isNotBlank() && id == null) Text("Use a setup link from your paired Nod server.")
            Button({
                proposal = id
                paste = false
            }, Modifier.fillMaxWidth(), enabled = id != null) { Text("Review connection") }
        }
    }
    proposal?.takeIf { signIn == null }?.let { id ->
        DiscoveryForm(library, id, { proposal = null }, ::complete) { handleLaunch(it, "App sign-in", true) }
    }
    signIn?.takeUnless { paused }?.let { attempt ->
        AppSignInForm(library, attempt, { openModelLink(context, attempt.url) }, ::complete, pause = { manage = null; paused = true }) {
            library.clearSignIn()
            if (attempt.proposal == null) refresh++ else proposal = attempt.proposal
        }
    }
}

@Composable
private fun AppTile(
    group: IntegrationGroup, library: LibraryRepository, enabled: Boolean,
    modifier: Modifier = Modifier, open: () -> Unit,
) {
    val healthy = group.accounts.count { it.connected }
    val label = when {
        healthy > 1 -> "$healthy connected"
        healthy == 1 && group.accounts.any { it.accessPaths.any { path -> path.kind == "mcp" } } -> "MCP server"
        healthy == 1 -> "Connected"
        group.accounts.isNotEmpty() -> "Reconnect"
        group.service.categories.any { it.equals("model context protocol", true) } -> "MCP server"
        else -> "Connect"
    }
    Surface(onClick = open, enabled = enabled, modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.height(148.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppMark(group.service.slug, group.service.name, accent = label == "MCP server",
                iconPaths = group.iconPaths(), library = library)
            Text(group.service.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            StatusPill(label, warning = label == "Reconnect", quiet = label == "Connect")
        }
    }
}

@Composable
private fun McpForm(library: LibraryRepository, close: () -> Unit, review: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var auth by rememberSaveable { mutableIntStateOf(0) }
    var clientId by rememberSaveable { mutableStateOf(false) }
    val action = rememberWorkAction()
    ConnectionForm("Add an MCP server", { if (!action.busy) close() }) {
        WorkField(name, { if (library.safeInput(it)) name = it.take(80) }, "Name", !action.busy)
        WorkField(endpoint, { if (library.safeInput(it)) endpoint = it.take(2048) }, "Server address", !action.busy)
        NodSegments(listOf("OAuth", "Bearer", "API key"), auth) { if (!action.busy) auth = it }
        if (auth == 0) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(clientId, { clientId = it }, enabled = !action.busy)
            Text("Requires a registered OAuth client ID")
        }
        WorkError(action.error)
        Button({
            action.perform("Couldn’t prepare this MCP server. Check the name and public HTTPS address.", ::connectBlocker) {
                val proposal = library.addMcp(name.trim(), endpoint.trim(), listOf("oauth", "bearer", "x-api-key")[auth], auth == 0 && clientId)
                require(wireUuid.matches(proposal.id))
                review(proposal.id)
            }
        }, Modifier.fillMaxWidth(), enabled = !action.busy && name.isNotBlank() && endpoint.isNotBlank()) { Text("Review connection") }
    }
}

@Composable
private fun DiscoveryForm(
    library: LibraryRepository, id: String, close: () -> Unit, connected: () -> Unit, launch: suspend (AppLaunch) -> Unit,
) {
    val context = LocalContext.current
    val read = workRead(library to id, Unit) { library.discovery(id) }
    val discovery = read.value
    val action = rememberWorkAction()
    var address by remember(discovery?.localAddress) { mutableStateOf(discovery?.localAddress.orEmpty()) }
    var account by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var client by remember { mutableStateOf("") }
    var useToken by remember { mutableStateOf(false) }
    var browserError by remember { mutableStateOf(false) }
    val settings = remember { mutableStateMapOf<String, String>() }
    ConnectionForm(discovery?.name ?: "Review connection", { if (!action.busy) close() }, secure = true) {
        WorkError(if (read.error) "Couldn’t load this setup request. It may have expired." else null) { read.retry++ }
        WorkError(action.error)
        if (browserError) WorkError("Couldn’t open a browser.")
        if (discovery == null) {
            if (!read.error) WorkLoading()
            return@ConnectionForm
        }
        LaunchedEffect(discovery.oauthStatus) { if (discovery.oauthStatus == "connected") connected() }
        discovery.service?.let { slug ->
            val iconPaths = remember(slug, discovery.catalogApp) {
                if (discovery.catalogApp) listOfNotNull(catalogIconPath(slug, "/api/apps/catalog/$slug/icon")) else emptyList()
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppMark(slug, discovery.name, iconPaths = iconPaths, library = library)
                Text(
                    if (discovery.paths.firstOrNull()?.auth == "oauth") "Sign in to connect your account."
                    else if (discovery.paths.isNotEmpty() && discovery.paths.all { it.kind == "cli" && it.testArgv.isEmpty() })
                        "Save credentials. The command is not checked during setup."
                    else "Nod will check access before connecting.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        discovery.setupText?.takeIf { it.isNotBlank() }?.let { Text(it) }
        discovery.setupUrl?.takeIf { httpsAddress(it) != null }?.let { url ->
            OutlinedButton({ browserError = !openModelLink(context, url) }) { Text("Open setup instructions") }
        }
        discovery.paths.forEach { path ->
            Panel {
                Text(when (path.kind) { "mcp" -> "MCP server"; "http" -> "API access"; "cli" -> "Server command"; else -> path.kind },
                    style = MaterialTheme.typography.titleMedium)
                (path.endpoint ?: path.command)?.let { Text(it) }
                path.source?.let { src ->
                    val originText = src.npm?.let { "npm $it" } ?: src.pypi?.let { "PyPI $it" } ?: src.url
                    originText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    src.sha256?.let { Text("SHA-256: $it", style = MaterialTheme.typography.bodySmall) }
                }
                path.scope?.let { Text("Access requested · $it", style = MaterialTheme.typography.bodySmall) }
                if (path.kind == "http" && path.testPath != null) {
                    Text("Read check: ${path.testMethod ?: "GET"} ${path.readCheckUrl() ?: "unavailable"}",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (path.testArgv.isNotEmpty()) {
                    Text("Read check: ${path.command.orEmpty()} ${path.testArgv.joinToString(" ")}",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val first = discovery.paths.firstOrNull()
        val hasBadHttpCheck = discovery.paths.any { it.kind == "http" && it.readCheckUrl() == null }
        when {
            discovery.needsAddress -> {
                WorkField(address, { if (library.safeInput(it)) address = it.take(2048) }, "Instance address", !action.busy)
                discovery.hints["address"]?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (discovery.callbackUrl != null) {
                    WorkField(client, { if (library.safeInput(it)) client = it.take(500) },
                        if (discovery.paths.any { it.clientIdRequired }) "OAuth client ID" else "OAuth client ID (optional)", !action.busy)
                    discovery.hints["clientId"]?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                NodSegments(listOf("Sign in", "Use a token"), if (useToken) 1 else 0) { if (!action.busy) useToken = it == 1 }
                if (useToken) {
                    ConnectionSecret(token, { token = it.take(8192) }, "Access token", !action.busy)
                    discovery.hints["token"]?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button({
                    action.perform("Couldn’t connect to this instance. Check the address and access.", ::connectBlocker) {
                        val result = library.discoveryAction(id, "instance", buildJsonObject {
                            put("instanceUrl", address.trim())
                            put("returnTo", "window")
                            if (useToken) put("token", token.trim())
                            else if (client.isNotBlank()) put("clientId", client.trim())
                        })
                        token = ""
                        if (result.ok || result.url != null) launch(result) else error("Missing setup result")
                    }
                }, Modifier.fillMaxWidth(), enabled = !action.busy && address.trim().length >= 3 &&
                    (!useToken || token.trim().length >= 8)) { Text(if (useToken) "Connect instance" else "Continue to sign-in") }
            }
            first?.auth == "oauth" -> {
                val requiresClient = discovery.paths.any { it.clientIdRequired }
                val showClientId = requiresClient || discovery.callbackUrl != null
                if (discovery.oauthStatus == "failed") Text(discovery.oauthError ?: "Sign-in failed. Restart to try again.")
                val pending = discovery.authorizationUrl?.takeIf { httpsAddress(it) != null && discovery.oauthStatus == "pending" }
                if (showClientId) {
                    discovery.callbackUrl?.let {
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text("Register this callback with the provider.\n$it")
                        }
                    }
                    WorkField(client, { if (library.safeInput(it)) client = it.take(500) },
                        if (requiresClient) "OAuth client ID" else "OAuth client ID (optional)", !action.busy)
                    (discovery.hints["clientId"] ?: if (!requiresClient) "Leave blank for automatic registration, or enter a registered public client ID." else null)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button({
                    action.perform("Couldn’t start sign-in with this provider.", ::connectBlocker) {
                        if (pending != null) return@perform launch(AppLaunch(url = pending))
                        launch(library.discoveryAction(id, "authorize", buildJsonObject {
                            put("returnTo", "window")
                            if (client.isNotBlank()) put("clientId", client.trim())
                            if (discovery.oauthStatus in setOf("failed", "cancelled", "expired") && discovery.attempt != null) {
                                put("restart", true)
                                put("restartAttempt", discovery.attempt)
                            }
                        }))
                    }
                }, Modifier.fillMaxWidth(), enabled = !action.busy && (pending != null || !requiresClient || client.isNotBlank())) {
                    Text(if (pending != null) "Resume sign-in" else "Continue to sign-in")
                }
            }
            first != null -> {
                val fields = discovery.paths.firstOrNull { it.kind == "cli" }?.env.orEmpty()
                WorkField(account, { if (library.safeInput(it)) account = it.take(200) }, "Account name", !action.busy)
                if (fields.isEmpty()) {
                    ConnectionSecret(token, { token = it.take(8192) },
                        if (first.auth == "x-api-key") "API key" else "Access token", !action.busy)
                    discovery.hints["token"]?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else fields.forEach { key ->
                    ConnectionSecret(settings[key].orEmpty(), { settings[key] = it.take(8192) },
                        discovery.credentialLabels[key] ?: key, !action.busy)
                    discovery.hints[key]?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button({
                    action.perform("Couldn’t verify this connection. Check its credentials and try again.", ::connectBlocker) {
                        library.discoveryAction(id, "complete", buildJsonObject {
                            put("accountName", account.trim())
                            if (fields.isEmpty()) put("token", token.trim())
                            else putJsonObject("token") { fields.forEach { put(it, settings.getValue(it).trim()) } }
                        })
                        token = ""
                        settings.clear()
                        connected()
                    }
                }, Modifier.fillMaxWidth(), enabled = !action.busy && !hasBadHttpCheck && account.isNotBlank() &&
                    (if (fields.isEmpty()) token.isNotBlank() else fields.all { !settings[it].isNullOrBlank() })) { Text("Connect app") }
            }
            else -> Text("This setup request has no connection method.")
        }
        if (action.busy) WorkLoading()
    }
}

@Composable
private fun AppSignInForm(
    library: LibraryRepository, attempt: AppSignIn, open: () -> Boolean, complete: () -> Unit, pause: () -> Unit, close: () -> Unit,
) {
    val action = rememberWorkAction()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hash = remember(attempt.url) { setupHash(attempt.url) }
    val opened = attempt.opened
    var browserError by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<SetupProgress?>(null) }
    var setupApp by remember(hash) { mutableStateOf<AppSetupLink?>(null) }
    var desktop by remember { mutableStateOf(false) }
    var pollError by remember { mutableStateOf(false) }
    var missing by remember { mutableIntStateOf(0) }
    val finish by rememberUpdatedState(complete)
    LaunchedEffect(attempt.url, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (progress == SetupProgress.Waiting) progress = null
            while (progress != SetupProgress.Complete && progress != SetupProgress.Unavailable) {
                try {
                    val current = if (attempt.expiresAt <= System.currentTimeMillis()) SetupProgress.Unavailable
                        else library.setupProgress(attempt.url, hash) { setupApp = it }
                    pollError = false
                    missing = if (current == SetupProgress.Unavailable) missing + 1 else 0
                    progress = if (current == SetupProgress.Unavailable && missing < 3) null else current
                    if (progress == SetupProgress.Complete) finish()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    pollError = true
                }
                delay(2_000)
            }
        }
    }
    ConnectionForm(attempt.name, { if (!action.busy) pause() }, secure = true) {
        setupApp?.let { app ->
            val slug = app.slug ?: return@let
            AppMark(slug, app.name ?: attempt.name,
                iconPaths = listOfNotNull(catalogMark(slug, app.logoUrl)), library = library)
        }
        if (opened && !desktop && attempt.proposal == null && progress == SetupProgress.Waiting) FilledTonalButton({
            action.perform("Couldn’t return to desktop.") {
                progress = library.returnToDesktop(attempt.url, hash)
                desktop = progress == SetupProgress.Waiting
                if (progress == SetupProgress.Complete) finish()
            }
        }, enabled = !action.busy) { Text("Continue on desktop") }
        Text(when (progress) {
            null -> "Checking this sign-in with Nod…"
            SetupProgress.Unavailable -> "This sign-in link ended. Return to setup to try again."
            SetupProgress.Confirming -> "The provider confirmed your sign-in. Waiting for Nod to finish."
            else -> if (desktop) "Finish signing in in the browser. The callback will return to desktop."
                else "Sign in using your browser, then return here. Nod will check the result."
        })
        WorkError(action.error ?: when {
            browserError -> "Couldn’t open a browser."
            pollError -> "Couldn’t check sign-in. Nod will retry while this screen is open."
            else -> null
        })
        if (progress == SetupProgress.Waiting && !pollError) {
            Button({
                browserError = !open()
                if (!browserError) library.browserOpened(attempt.url)
            }, Modifier.fillMaxWidth(), enabled = !action.busy) { Text(if (opened) "Reopen sign-in" else "Open sign-in") }
        }
        if (progress != SetupProgress.Unavailable) TextButton(pause, enabled = !action.busy) { Text("Resume later") }
        if (progress == null || progress == SetupProgress.Confirming || opened && progress == SetupProgress.Waiting) WorkLoading()
        FilledTonalButton({
            if (progress == SetupProgress.Unavailable) close()
            else action.perform("Couldn’t cancel sign-in. Check the connection and try again.") {
                library.cancelSetup(hash)
                close()
            }
        }, enabled = !action.busy) { Text(if (progress == SetupProgress.Unavailable) "Back to setup" else "Cancel sign-in") }
    }
}
