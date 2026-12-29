package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.data.DrawerMemory
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.ui.NodTab
import io.github.ichiro786.nodandroid.ui.screens.ChatMark
import kotlinx.coroutines.launch

@Composable
internal fun NodDrawer(
    drawer: DrawerState, haze: HazeState, home: Home, memory: DrawerMemory, selected: NodTab?, safeInput: (String) -> Boolean,
    onVisit: (String?) -> Unit, onPin: (String?) -> Unit,
    onChat: (String?) -> Unit, onManage: () -> Unit, onSearch: (String) -> Unit,
    onTab: (NodTab) -> Unit, onPlace: (DrawerPlace) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    var query by remember(home.origin) { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(selected, home.botId, home.origin) {
        if (selected == NodTab.Chat) onVisit(home.botId)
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
    val chats = remember(home.bots, home.botId, home.liveStatus(), memory, term) { drawerChats(home, memory.recent, term) }
    val tabs = NodTab.entries.filter { it != NodTab.Chat && it.title.contains(term, true) }
    val searching = term.isNotEmpty()
    val places = DrawerPlace.entries.filter { (searching || it != DrawerPlace.Settings) && it.title.contains(term, true) }
    val pinned = if (searching) emptyList() else pinnedChats(chats, memory.pinned)
    val others = if (searching) chats else chats - pinned.toSet()
    val visible = if (searching || expanded) others else others.take(4)
    val bots = if (searching) emptyList() else home.bots.filter { it.id.isNotEmpty() }
    // The sheet is glass over the app, like the header and the pill it slides across.
    val shape = RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)
    ModalDrawerSheet(drawerState = drawer, modifier = Modifier.fillMaxWidth(.9f).widthIn(max = 360.dp).frosted(haze, shape, sheet = true),
        drawerShape = shape, drawerContainerColor = Color.Transparent, drawerContentColor = colors.onSurface, drawerTonalElevation = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // It lives in an off-screen sheet most of the time, so it only moves while the drawer is open.
            NodAvatar(home.state, Modifier.size(40.dp), animated = drawer.isOpen)
            Text("Nod", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.headlineSmall)
            IconButton({ close() }) { Icon(Icons.Default.Close, "Close sidebar") }
        }
        TextField(query, { if (it.length <= 200 && safeInput(it)) query = it },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusChanged { searchFocused = it.isFocused }, singleLine = true,
            shape = MaterialTheme.shapes.extraLarge, placeholder = { Text("Search chats and tools", maxLines = 1) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isEmpty()) null else ({
                IconButton({ query = "" }) { Icon(Icons.Default.Close, "Clear search") }
            }),
            colors = TextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerHigh, unfocusedContainerColor = colors.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        LazyColumn(Modifier.weight(1f).imePadding(), state = list, contentPadding = PaddingValues(vertical = 12.dp)) {
            if (searching) item {
                TextButton({ close { onSearch(term) } }, Modifier.padding(horizontal = 12.dp), enabled = home.online) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                    Text("Search messages in ${home.bot?.name ?: "Nod"}", Modifier.padding(start = 8.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (bots.isNotEmpty()) {
                item(key = "bots") { DrawerTitle("Bots") { TextButton({ close(onManage) }) { Text("Manage") } } }
                item(key = "botRail") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                        items(chats.filter { it.id != null }.sortedBy { chat -> bots.indexOfFirst { it.id == chat.id } }, key = { it.id.orEmpty() }) { chat ->
                            Column(Modifier.width(92.dp).clip(MaterialTheme.shapes.large)
                                .clickable(role = Role.Button, onClickLabel = "Open chat") { close { onChat(chat.id) } }
                                .semantics(mergeDescendants = true) { if (chat.status != ChatStatus.Idle) stateDescription = chat.summary }
                                .padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                BotAvatar(chat.id, chat.initial, 64.dp, chat.status)
                                Text(chat.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (pinned.isNotEmpty()) {
                item(key = "pinnedTitle") { DrawerTitle("Pinned") }
                items(pinned, key = { "pin:${it.id.orEmpty()}" }) { chat ->
                    DrawerChatRow(chat, true, selected == NodTab.Chat, { onPin(chat.id) }, Modifier.animateItem()) { close { onChat(chat.id) } }
                }
            }
            if (visible.isNotEmpty() || (!searching && bots.isEmpty())) item(key = "chatsTitle") {
                DrawerTitle(if (searching) "Chats" else "Recent chats") {
                    if (!searching && bots.isEmpty()) TextButton({ close(onManage) }) { Text("New bot") }
                }
            }
            if (!searching && bots.isEmpty()) item(key = "noBots") {
                Text("Bots you create get their own chats here.", Modifier.padding(horizontal = 28.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            items(visible, key = { "chat:${it.id.orEmpty()}" }) { chat ->
                DrawerChatRow(chat, chat.id.orEmpty() in memory.pinned, selected == NodTab.Chat, { onPin(chat.id) },
                    Modifier.animateItem()) { close { onChat(chat.id) } }
            }
            if (!searching && others.size > 4) item {
                TextButton({ expanded = !expanded }, Modifier.padding(horizontal = 12.dp)) {
                    Text(if (expanded) "Show fewer" else "Show all chats (${others.size})")
                }
            }
            if (tabs.isNotEmpty() || places.isNotEmpty()) item(key = "placesTitle") { DrawerTitle("Go to") }
            if (tabs.isNotEmpty() || places.isNotEmpty()) item(key = "places") {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    places.forEach { place ->
                        Place(place.title, false, { if (place == DrawerPlace.Settings) Icon(Icons.Default.Settings, null) else PlaceIcon(place) }) {
                            close { onPlace(place) }
                        }
                    }
                    tabs.forEach { tab ->
                        Place(tab.title, selected == tab, { NodTabIcon(tab, LocalContentColor.current) }) { close { onTab(tab) } }
                    }
                }
            }
            if (chats.isEmpty() && tabs.isEmpty() && places.isEmpty()) item {
                Text("No matching chats or tools", Modifier.padding(horizontal = 28.dp, vertical = 16.dp), color = colors.onSurfaceVariant)
            }
        }
        if (searchFocused || searching) return@ModalDrawerSheet
        Surface(onClick = { close { onPlace(DrawerPlace.Settings) } }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChatMark(serverInitial(home.origin))
                Column(Modifier.weight(1f)) {
                    Text(serverName(home.origin) ?: "Your server", style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(connectionMood(home.connection).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Default.Settings, DrawerPlace.Settings.title)
            }
        }
    }
}

@Composable
private fun DrawerTitle(text: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 28.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

@Composable
private fun DrawerChatRow(chat: DrawerChat, pinned: Boolean, inChat: Boolean, pin: () -> Unit, modifier: Modifier, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val active = chat.active && inChat
    NavigationDrawerItem(
        label = {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(chat.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                if (chat.summary.isNotBlank()) Text(chat.summary, style = MaterialTheme.typography.bodySmall,
                    color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        selected = active, onClick = open, modifier = modifier.padding(horizontal = 12.dp),
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
        icon = { BotAvatar(chat.id, chat.initial, 40.dp, chat.status) },
        badge = {
            IconToggleButton(pinned, { pin() }) {
                Icon(NodIcons.Pin, if (pinned) "Unpin ${chat.name}" else "Pin ${chat.name}", Modifier.size(20.dp),
                    tint = if (pinned) colors.primary else colors.outline)
            }
        },
    )
}

@Composable
private fun Place(title: String, selected: Boolean, icon: @Composable () -> Unit, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(selected, open, { Text(title) }, Modifier.heightIn(min = 48.dp), leadingIcon = { Box(Modifier.size(20.dp), Alignment.Center) { icon() } },
        shape = MaterialTheme.shapes.medium, border = null, colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerHigh, labelColor = colors.onSurface, iconColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.secondaryContainer, selectedLabelColor = colors.onSecondaryContainer,
            selectedLeadingIconColor = colors.onSecondaryContainer))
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
