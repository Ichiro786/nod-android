package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.foundation.Canvas
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.Check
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
import kotlinx.coroutines.launch

@Composable
internal fun NodDrawer(
    drawer: DrawerState, haze: HazeState, home: Home, memory: DrawerMemory, selected: NodTab?, safeInput: (String) -> Boolean,
    onVisit: (String?) -> Unit, onPin: (String?) -> Unit,
    onChat: (String?) -> Unit, onManage: () -> Unit, onSearch: (String) -> Unit,
    cycle: List<DrawerChat>, machine: String, onReorder: (List<String>) -> Unit, onPlace: (DrawerPlace) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    var query by remember(home.origin) { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable(home.origin) { mutableStateOf(DrawerFilter.All) }
    var filtersOpen by remember { mutableStateOf(false) }
    val pinnedRail = rememberLazyListState()
    val botsRail = rememberLazyListState()
    var ordering by rememberSaveable(home.origin) { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    fun pin(id: String?) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onPin(id)
    }
    LaunchedEffect(selected, home.botId, home.origin) {
        if (selected == NodTab.Chat) onVisit(home.botId)
    }
    LaunchedEffect(drawer.isOpen) {
        if (drawer.isClosed) {
            if (searchFocused) focus.clearFocus()
            query = ""
            ordering = false
            expanded = false
            filter = DrawerFilter.All
            filtersOpen = false
        } else focus.clearFocus()
    }
    LaunchedEffect(query, filter) { list.scrollToItem(0) }
    BackHandler(drawer.isOpen && (filter != DrawerFilter.All || query.isNotEmpty() || expanded) && LocalPopout.current?.current == null) {
        focus.clearFocus()
        when {
            query.isNotEmpty() -> query = ""
            filter != DrawerFilter.All -> filter = DrawerFilter.All
            else -> expanded = false
        }
    }
    fun close(action: () -> Unit = {}) {
        focus.clearFocus()
        scope.launch {
            drawer.close()
            if (drawer.isClosed) action()
        }
    }
    val term = query.trim()
    val directory = remember(home.bots, home.botId, home.liveStatus(), memory.recent) {
        drawerChats(home, memory.recent)
    }
    val all = remember(directory, term) { directory.matching(term) }
    val chats = all.filter { filter.matches(it, memory.pinned) }
    val filtered = filter != DrawerFilter.All
    val searching = term.isNotEmpty()
    val places = DrawerPlace.entries.filter { !filtered && (searching || it != DrawerPlace.Settings) && it.title.contains(term, true) }
    val results = searching || filtered
    val pinned = if (results) emptyList() else pinnedChats(chats, memory.pinned)
    val others = if (results) chats else chats.filter {
        (it.id == null || it.id in memory.recent) && it.id.orEmpty() !in memory.pinned
    }
    val visible = if (results || expanded) others else others.take(4)
    val bots = if (results) emptyList() else cycle.drop(1)
    // The sheet is glass over the app, like the header and the pill it slides across.
    val shape = RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)
    ModalDrawerSheet(drawerState = drawer, modifier = Modifier.fillMaxWidth(.9f).widthIn(max = 360.dp).frosted(haze, shape, sheet = true),
        drawerShape = shape, drawerContainerColor = Color.Transparent, drawerContentColor = colors.onSurface, drawerTonalElevation = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // It lives in an off-screen sheet most of the time, so it only moves while the drawer is open.
            NodAvatar(home.state, Modifier.size(40.dp), animated = drawer.isOpen)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Nod", style = MaterialTheme.typography.headlineSmall)
                val waiting = directory.count { it.status == ChatStatus.NeedsYou }
                Text(when {
                    !home.online -> "Saved chats · ${connectionMood(home.connection)}"
                    waiting > 0 -> "$waiting need${if (waiting == 1) "s" else ""} your nod"
                    else -> "${directory.size} chat${if (directory.size == 1) "" else "s"} · Connected"
                }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            IconButton({ close() }) { Icon(Icons.Default.Close, "Close sidebar") }
        }
        if (ordering && bots.isNotEmpty()) {
            BackHandler(drawer.isOpen) { ordering = false }
            BotOrderPane(bots, onReorder, { id -> close { onChat(id) } }, { close(onManage) }) { ordering = false }
            return@ModalDrawerSheet
        }
        TextField(query, { if (it.length <= 200 && safeInput(it)) query = it },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusChanged { searchFocused = it.isFocused }, singleLine = true,
            shape = MaterialTheme.shapes.extraLarge, placeholder = { Text("Search chats and tools", maxLines = 1) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                Row {
                    if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "Clear search") }
                    Box {
                        IconButton({ filtersOpen = true }, Modifier.semantics { stateDescription = filter.label }) {
                            Icon(NodIcons.Tune, "Filter chats", tint = if (filtered) colors.primary else colors.onSurfaceVariant)
                        }
                        DropdownMenu(filtersOpen, { filtersOpen = false }, shape = MaterialTheme.shapes.large) {
                            DrawerFilter.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                    filter = option; filtersOpen = false; focus.clearFocus()
                                }, leadingIcon = { if (filter == option) Icon(Icons.Default.Check, null) },
                                    trailingIcon = { Text(all.count { option.matches(it, memory.pinned) }.toString()) })
                            }
                        }
                    }
                }
            },
            colors = TextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerHigh, unfocusedContainerColor = colors.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        LazyColumn(Modifier.weight(1f).imePadding(), state = list, contentPadding = PaddingValues(vertical = 12.dp)) {
            if (filtered) item(key = "activeFilter") {
                InputChip(true, { filter = DrawerFilter.All }, { Text(filter.label) }, Modifier.padding(start = 16.dp).heightIn(min = 48.dp),
                    trailingIcon = { Icon(Icons.Default.Close, "Clear filter", Modifier.size(18.dp)) })
            }
            if (searching && !filtered) item {
                TextButton({ close { onSearch(term) } }, Modifier.padding(horizontal = 12.dp), enabled = home.online) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                    Text("Search messages in ${home.bot?.name ?: "Nod"}", Modifier.padding(start = 8.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (pinned.isNotEmpty()) {
                item(key = "pinnedTitle") {
                    DrawerTitle("Pinned") {
                        if (pinned.size > 1) TextButton({ filter = DrawerFilter.Pinned }) { Text("View all (${pinned.size})") }
                    }
                }
                item(key = "pinnedRail") {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val width = if (pinned.size == 1) maxWidth - 32.dp else (maxWidth - 80.dp).coerceAtLeast(196.dp)
                        LazyRow(state = pinnedRail, flingBehavior = rememberSnapFlingBehavior(pinnedRail),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                            items(pinned, key = { "pin:${it.id.orEmpty()}" }) { chat ->
                                DrawerChatRow(chat, true, selected == NodTab.Chat, { pin(chat.id) }, Modifier.width(width).animateItem(), hero = true) {
                                    close { onChat(chat.id) }
                                }
                            }
                        }
                    }
                }
            }
            if (bots.isNotEmpty()) {
                item(key = "bots") {
                    DrawerTitle("Bots · ${bots.size}") {
                        TextButton({ ordering = true }) { Text("View all") }
                    }
                }
                item(key = "botRail") {
                    LazyRow(state = botsRail, flingBehavior = rememberSnapFlingBehavior(botsRail),
                        contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(bots, key = { it.id.orEmpty() }) { chat ->
                            val open = { close { onChat(chat.id) } }
                            val isPinned = chat.id in memory.pinned
                            val peek = drawerPeek("bot", chat, isPinned, { pin(chat.id) }, open)
                            val active = selected == NodTab.Chat && chat.active
                            Column(Modifier.animateItem().width(128.dp).clip(MaterialTheme.shapes.extraLarge)
                                .background(if (active) colors.secondaryContainer else colors.surfaceContainerHigh)
                                .then(peek).semantics { this.selected = active }
                                .padding(start = 12.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween) {
                                    BotAvatar(chat.id, chat.initial, 52.dp, chat.status)
                                    if (!isPinned) IconButton({ pin(chat.id) }) {
                                        Icon(NodIcons.Pin, "Pin ${chat.name}", Modifier.size(20.dp), tint = colors.outline)
                                    }
                                }
                                Text(chat.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(chat.summary.ifBlank { "Bot" }, style = MaterialTheme.typography.bodySmall,
                                    color = if (chat.status == ChatStatus.NeedsYou) colors.primary else colors.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        item(key = "manage") { TextButton({ close(onManage) }, Modifier.height(120.dp)) { Text("Manage bots") } }
                    }
                }
            }
            if (visible.isNotEmpty() || (!results && bots.isEmpty())) item(key = "chatsTitle") {
                DrawerTitle(if (results) "Chats" else if (bots.isEmpty() && visible.isEmpty()) "Bots" else "Recent chats") {
                    if (!results && bots.isEmpty()) TextButton({ close(onManage) }) { Text("New bot") }
                }
            }
            if (!results && bots.isEmpty()) item(key = "noBots") {
                Text("Bots you create get their own chats here.", Modifier.padding(horizontal = 28.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            items(visible, key = { "chat:${it.id.orEmpty()}" }) { chat ->
                DrawerChatRow(chat, chat.id.orEmpty() in memory.pinned, selected == NodTab.Chat, { pin(chat.id) },
                    Modifier.animateItem()) { close { onChat(chat.id) } }
            }
            if (!results && others.size > 4) item {
                TextButton({ expanded = !expanded }, Modifier.padding(horizontal = 12.dp)) {
                    Text(if (expanded) "Show fewer" else "View all chats (${others.size})")
                }
            }
            // The bottom pill already owns Tasks, Activity and Trust. Only unique destinations live here.
            if (places.isNotEmpty()) {
                item(key = "placesTitle") { DrawerTitle("Workspace") }
                item(key = "places") {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        places.forEach { place ->
                            Surface(onClick = { close { onPlace(place) } }, modifier = Modifier.weight(1f).widthIn(min = 108.dp),
                                shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (place == DrawerPlace.Settings) Icon(Icons.Default.Settings, null) else PlaceIcon(place)
                                    Text(if (!searching && place == DrawerPlace.Apps) "Apps" else place.title,
                                        style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            }
            if (chats.isEmpty() && places.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    NodAvatar(io.github.ichiro786.nodandroid.data.NodState.Idle, Modifier.size(52.dp), animated = false)
                    Text("No matching chats or tools", color = colors.onSurfaceVariant)
                    TextButton({ query = ""; filter = DrawerFilter.All }) { Text("Show all chats") }
                }
            }
        }
        if (searchFocused || results) return@ModalDrawerSheet
        Surface(onClick = { close { onPlace(DrawerPlace.Settings) } }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(NodIcons.Computer, null, Modifier.size(32.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(machine, style = MaterialTheme.typography.titleSmall,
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
private fun DrawerChatRow(chat: DrawerChat, pinned: Boolean, inChat: Boolean, pin: () -> Unit,
    modifier: Modifier, hero: Boolean = false, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val active = chat.active && inChat
    val peek = drawerPeek(if (hero) "pin" else "chat", chat, pinned, pin, open)
    val fill = when {
        active -> colors.secondaryContainer
        hero -> colors.surfaceContainerHigh
        else -> Color.Transparent
    }
    val shape = if (hero) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.large
    Row(modifier.then(if (hero) Modifier else Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        .clip(shape).background(fill).then(peek)
        .semantics { selected = active }.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BotAvatar(chat.id, chat.initial, if (hero) 52.dp else 44.dp, chat.status)
        Column(Modifier.weight(1f)) {
            Text(chat.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (active) colors.onSecondaryContainer else colors.onSurface, style = MaterialTheme.typography.titleMedium)
            if (chat.summary.isNotBlank()) Text(chat.summary, style = MaterialTheme.typography.bodySmall,
                color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                maxLines = if (hero) 2 else 1, overflow = TextOverflow.Ellipsis)
        }
        IconToggleButton(pinned, { pin() }, Modifier.size(48.dp)) {
            Icon(NodIcons.Pin, if (pinned) "Unpin ${chat.name}" else "Pin ${chat.name}", Modifier.size(20.dp),
                tint = if (pinned) colors.primary else colors.outline)
        }
    }
}

/** The pressed tile itself moves into the existing blur layer. The drawer and rail stay put underneath. */
@Composable
private fun drawerPeek(section: String, chat: DrawerChat, pinned: Boolean, pin: () -> Unit, open: () -> Unit): Modifier {
    val popout = LocalPopout.current ?: return Modifier.combinedClickable(onClick = open)
    val id = "drawer:$section:${chat.id.orEmpty()}"
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val touch = remember { arrayOfNulls<Offset>(1) }
    val focus = LocalFocusManager.current
    fun show(point: Offset?) {
        val placed = place[0]?.takeIf { it.isAttached } ?: return
        val bounds = placed.boundsInRoot()
        focus.clearFocus()
        popout.open(Popout(id, bounds, point?.let(placed::localToRoot) ?: bounds.center, false, chat.summary.ifBlank { chat.name },
            null, listOf(listOf(PopoutAction("Open chat", NodIcons.Chat, run = open),
                PopoutAction(if (pinned) "Unpin chat" else "Pin chat", NodIcons.Pin, run = pin))), sidebar = true))
    }
    val lifted = popout.holds(id)
    if (lifted) DisposableEffect(id) { onDispose { popout.close(id) } }
    return Modifier.onPlaced { place[0] = it }.drawWithContent {
        if (lifted) popout.layer.record { this@drawWithContent.drawContent() } else drawContent()
    }.pointerInput(id) {
        awaitEachGesture { touch[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
    }.combinedClickable(role = Role.Button, onClickLabel = "Open chat", onClick = open,
        onLongClickLabel = "Chat options", onLongClick = { show(touch[0]) })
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
