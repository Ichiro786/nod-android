package io.github.ichiro786.nodandroid.ui.components

import io.github.ichiro786.nodandroid.ui.theme.nodBackdrop
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.filled.Star
import io.github.ichiro786.nodandroid.ui.screens.messageTime
import io.github.ichiro786.nodandroid.ui.screens.quoteText
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.ui.NodTab
import io.github.ichiro786.nodandroid.ui.screens.ChatMark
import kotlinx.coroutines.launch

@Composable
internal fun NodDrawer(
    drawer: DrawerState, home: Home, selected: NodTab?, safeInput: (String) -> Boolean, cached: (String?) -> Home?,
    onChat: (String?) -> Unit, onManage: () -> Unit, onSearch: (String) -> Unit,
    onTab: (NodTab) -> Unit, onPlace: (DrawerPlace) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    var recent by rememberSaveable(home.origin) { mutableStateOf(listOf<String>()) }
    var query by remember(home.origin) { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(selected, home.botId, home.origin) {
        if (selected == NodTab.Chat) recent = recordVisit(recent, home.botId)
    }
    LaunchedEffect(drawer.isOpen) {
        if (drawer.isClosed) {
            if (searchFocused) focus.clearFocus()
            query = ""
            expanded = false
        } else focus.clearFocus()
    }
    LaunchedEffect(query, drawer.isOpen) { list.scrollToItem(0) }
    fun close(action: () -> Unit = {}) {
        focus.clearFocus()
        scope.launch {
            drawer.close()
            if (drawer.isClosed) action()
        }
    }
    val term = query.trim()
    val chats = remember(home.bots, home.botId, home.liveStatus(), recent, term) { drawerChats(home, recent, term) }
    val tabs = NodTab.entries.filter { it != NodTab.Chat && it.title.contains(term, true) }
    val searching = term.isNotEmpty()
    val places = DrawerPlace.entries.filter { (searching || it != DrawerPlace.Settings) && it.title.contains(term, true) }
    var pinned by rememberSaveable(home.origin) { mutableStateOf(listOf<String>()) }
    val ordered = chats.sortedByDescending { it.id.orEmpty() in pinned }
    val visible = if (searching || expanded) ordered else ordered.take(4)
    val running = home.tasks.count { it.status == "working" || it.status == "queued" }
    val approvals = home.messages.count { it.pending && it.id !in home.answered && it.id !in home.hidden }
    val badges = navBadges(home, null)
    ModalDrawerSheet(drawerState = drawer, modifier = Modifier.fillMaxWidth(.9f).widthIn(max = 360.dp),
        drawerContainerColor = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxSize().nodBackdrop()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                NodAvatar(home.state, Modifier.size(46.dp), animated = drawer.isOpen)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Nod", style = MaterialTheme.typography.headlineSmall)
                    Text(if (approvals > 0) "$approvals waiting for you" else "Your workspace",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                IconButton({ close() }) { Icon(Icons.Default.Close, "Close sidebar") }
            }
            OutlinedTextField(query, { if (it.length <= 200 && safeInput(it)) query = it },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusChanged { searchFocused = it.isFocused }, singleLine = true,
                shape = MaterialTheme.shapes.extraLarge, placeholder = { Text("Search chats and tools", maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (query.isEmpty()) null else ({
                    IconButton({ query = "" }) { Icon(Icons.Default.Close, "Clear search") }
                }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
            LazyColumn(Modifier.weight(1f).imePadding(), state = list, contentPadding = PaddingValues(12.dp)) {
                if (searching) item {
                    TextButton({ close { onSearch(term) } }, enabled = home.online) {
                        Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                        Text("Search messages in ${home.bot?.name ?: "Nod"}", Modifier.padding(start = 8.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!searching && home.bots.isNotEmpty()) item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(home.bots, key = { it.id }) { bot ->
                            FilledTonalButton({ close { onChat(bot.id) } }) {
                                ChatMark(initialOf(bot.name))
                                Text(bot.name, Modifier.widthIn(max = 128.dp).padding(start = 8.dp), maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                items(tabs, key = { it.name }) { tab ->
                    val count = when (tab) {
                        NodTab.Tasks -> running + (badges[tab]?.count ?: 0)
                        NodTab.Activity -> approvals
                        else -> 0
                    }
                    NavigationDrawerItem(label = { Text(tab.title) }, selected = selected == tab,
                        onClick = { close { onTab(tab) } }, modifier = Modifier.animateItem(),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainer),
                        shape = io.github.ichiro786.nodandroid.ui.screens.groupShape(tabs.indexOf(tab), tabs.size + places.size),
                        badge = { if (count > 0) Badge { Text(NavBadge(count).label) } },
                        icon = { NodTabIcon(tab, colors.primary) })
                }
                items(places, key = { it.name }) { place ->
                    NavigationDrawerItem(label = { Text(place.title) }, selected = false,
                        onClick = { close { onPlace(place) } }, modifier = Modifier.animateItem(),
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = colors.surfaceContainer),
                        shape = io.github.ichiro786.nodandroid.ui.screens.groupShape(tabs.size + places.indexOf(place), tabs.size + places.size),
                        icon = { if (place == DrawerPlace.Settings) Icon(Icons.Default.Settings, null) else PlaceIcon(place) })
                }
                if (!searching || chats.isNotEmpty()) item {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (searching) "Chats" else "Recent chats", Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        if (!searching) TextButton({ close(onManage) }) { Text("Manage") }
                    }
                }
                items(visible, key = { "chat:${it.id.orEmpty()}" }) { chat ->
                    val preview = cached(chat.id)?.lastPreview()
                    val summary = if (chat.status == ChatStatus.Idle) preview?.text ?: chat.summary else chat.summary
                    val id = chat.id.orEmpty()
                    val active = chat.active && selected == NodTab.Chat
                    NavigationDrawerItem(
                        label = {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(chat.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    preview?.time?.let { messageTime(it) }?.let { time ->
                                        Text(time, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                                if (summary.isNotBlank()) Text(quoteText(summary), style = MaterialTheme.typography.bodySmall,
                                    color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        badge = {
                            IconToggleButton(id in pinned, { pinned = if (it) pinned + id else pinned - id }) {
                                Icon(Icons.Default.Star, if (id in pinned) "Unpin chat" else "Pin chat",
                                    tint = if (id in pinned) colors.primary else colors.outline)
                            }
                        },
                        selected = active, onClick = { close { onChat(chat.id) } }, modifier = Modifier.animateItem(),
                        icon = {
                            BadgedBox(badge = {
                                if (chat.status != ChatStatus.Idle) Badge(containerColor =
                                    if (chat.status == ChatStatus.NeedsYou) colors.error else colors.primary)
                            }) { ChatMark(chat.initial) }
                        },
                    )
                }
                if (!searching && chats.size > 4) item {
                    TextButton({ expanded = !expanded }) { Text(if (expanded) "Show fewer" else "Show all chats (${chats.size})") }
                }
                if (chats.isEmpty() && tabs.isEmpty() && places.isEmpty()) item {
                    Text("No matching chats or tools", Modifier.padding(16.dp), color = colors.onSurfaceVariant)
                }
            }
            if (searchFocused || searching) return@Column
            HorizontalDivider(color = colors.outlineVariant)
            Surface(onClick = { close { onPlace(DrawerPlace.Settings) } }, color = colors.surface) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChatMark("N")
                    Column(Modifier.weight(1f)) {
                        Text("My Nod", style = MaterialTheme.typography.titleSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(connectionMood(home.connection).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.Default.Settings, DrawerPlace.Settings.title)
                }
            }
        }
    }
}

@Composable
private fun PlaceIcon(place: DrawerPlace) {
    val tint = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val stroke = Stroke(1.8.dp.toPx())
        val corner = CornerRadius(2.dp.toPx())
        if (place == DrawerPlace.Apps) {
            for (x in listOf(3, 14)) for (y in listOf(3, 14)) {
                drawRoundRect(tint, Offset(x.dp.toPx(), y.dp.toPx()), Size(7.dp.toPx(), 7.dp.toPx()), corner, style = stroke)
            }
        } else {
            drawRoundRect(tint, Offset(4.dp.toPx(), 2.dp.toPx()), Size(16.dp.toPx(), 20.dp.toPx()), corner, style = stroke)
            for (y in listOf(8, 12, 16)) {
                drawLine(tint, Offset(8.dp.toPx(), y.dp.toPx()), Offset((if (y == 16) 13 else 16).dp.toPx(), y.dp.toPx()), stroke.width)
            }
        }
    }
}
