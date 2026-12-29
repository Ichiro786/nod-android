@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.ichiro786.nodandroid.ui.picker

import io.github.ichiro786.nodandroid.ui.components.nodShape
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.NodAvatar
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.screens.dateHeading
import io.github.ichiro786.nodandroid.ui.screens.pressMorph
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.launch

/** An item to look at, the ones either side of it, and the tile it came from in root coordinates. */
internal class Viewing(val item: MediaItem, val among: List<MediaItem>, val from: Rect)

@Composable
internal fun PickerContent(
    state: PickerState, library: PickerLibrary, request: PickerRequest, modifier: Modifier, bottom: Dp,
    expand: () -> Unit, open: (Viewing) -> Unit, peek: (Viewing?) -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prefs = remember { context.getSharedPreferences("media_picker", android.content.Context.MODE_PRIVATE) }
    val videoTab = state.tab == PickerTab.Videos
    var asking by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asking = false
        library.recheck()
        prefs.edit().putBoolean("asked", true).apply()
        library.refused = library.access(videoTab) == MediaAccess.None
    }
    LaunchedEffect(library, videoTab) {
        library.refused = library.access(videoTab) == MediaAccess.None && prefs.getBoolean("asked", false)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { library.recheck() }
    // Keep launchers outside AnimatedContent: an outgoing tab must not own the return callback.
    val system = rememberSystemPicker(state, library)
    val requestAccess: () -> Unit = {
        if (!asking) library.launchExternal("Can’t open photo permissions. Use Android’s picker or Files instead.") {
            val blocked = library.refused && activity != null && library.media.permissions.none { activity.shouldShowRequestPermissionRationale(it) }
            if (blocked) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            else {
                asking = true
                try { ask.launch(library.media.permissions) }
                catch (failure: RuntimeException) { asking = false; throw failure }
            }
        }
    }
    SideEffect { library.manage = requestAccess }
    val motion = MaterialTheme.motionScheme
    val tray = if (state.chosen.isEmpty()) 0.dp else TrayRoom
    AnimatedContent(state.tab, modifier.fillMaxWidth(), transitionSpec = {
        val way = if (targetState > initialState) 1 else -1
        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 6 * way } + fadeIn(motion.defaultEffectsSpec())) togetherWith
            fadeOut(motion.fastEffectsSpec()) using null
    }, label = "Picker tab") { tab ->
        when (tab) {
            PickerTab.Photos, PickerTab.Videos -> {
                val video = tab == PickerTab.Videos
                if (library.access(video) == MediaAccess.None) PickerRationale(library.refused, bottom + tray,
                    allow = requestAccess, system = system)
                else {
                    library.Load(video)
                    MediaGrid(state, library, video, bottom + tray, expand, open, peek)
                }
            }
            PickerTab.Files -> FilesPage(state, library, request, bottom + tray)
            PickerTab.Camera -> CameraPage(state, library, bottom + tray)
        }
    }
}

/** Android's own picker, for anyone who prefers it. It needs no permission. */
@Composable
internal fun rememberSystemPicker(state: PickerState, library: PickerLibrary): () -> Unit {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MaxFiles)) { uris ->
        if (uris.isNotEmpty()) scope.launch { state.add(library, uris) }
    }
    return {
        library.launchExternal("Android’s photo picker isn’t available. Choose Files to browse this phone.") {
            launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }
    }
}

private suspend fun PickerState.add(library: PickerLibrary, uris: List<Uri>) {
    val owner = request ?: return
    val items = library.readSelection(uris)
    if (closing || request !== owner) return
    for (item in items) if (order(item) == 0 && !toggle(item)) {
        library.problem = "This message is full. Remove a file before adding another."
        break
    }
}

@Composable
private fun MediaGrid(
    state: PickerState, library: PickerLibrary, video: Boolean, bottom: Dp,
    expand: () -> Unit, open: (Viewing) -> Unit, peek: (Viewing?) -> Unit,
) {
    val shelf = library.shelf(video)
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val haptics = LocalHapticFeedback.current
    val near by remember(shelf) { derivedStateOf {
        (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= grid.layoutInfo.totalItemsCount - 24
    } }
    LaunchedEffect(near, shelf.items.size) { if (near && shelf.items.isNotEmpty()) library.more(video, scope) }
    var full by remember { mutableStateOf(false) }
    LaunchedEffect(full) { if (full) { kotlinx.coroutines.delay(2_500); full = false } }
    fun toggle(item: MediaItem) {
        if (state.toggle(item)) haptics.performHapticFeedback(if (state.order(item) > 0) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        else { haptics.performHapticFeedback(HapticFeedbackType.Reject); full = true }
    }
    val days = remember(shelf.items) { shelf.items.groupBy { dateHeading(it.taken) } }
    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), grid,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        fun wide(key: String, content: @Composable () -> Unit) = item(key, { GridItemSpan(maxLineSpan) }) { content() }
        if (full) wide("full") {
            Text("One message carries up to $MaxFiles files. Remove one to add another.", Modifier.padding(4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (library.access(video) == MediaAccess.Partial) wide("partial") { PartialAccess(library.manage) }
        when {
            shelf.loading && shelf.items.isEmpty() -> items(12) {
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest))
            }
            shelf.failed -> wide("failed") {
                PickerNote("Couldn’t open your library", "Android didn’t answer. Files and Camera still work.", "Try again", library::reload)
            }
            shelf.items.isEmpty() -> wide("empty") {
                if (library.query.isNotBlank()) PickerNote("Nothing called “${library.query.trim()}”", "Search looks at file and album names.")
                else if (library.access(video) == MediaAccess.Partial) PickerNote(if (video) "No videos shared with Nod" else "No photos shared with Nod",
                    "You chose which items Nod can see.", "Choose more", library.manage)
                else PickerNote(if (video) "No videos on this phone" else "No photos on this phone", "New ones show up here as soon as you take them.")
            }
            else -> days.forEach { (day, items) ->
                if (day != null) wide("day:$day") {
                    Text(day, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp).semantics { heading() },
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
                items(items, key = { it.uri.toString() }) { item ->
                    MediaTile(item, state.order(item), library, Modifier.animateItem(), toggle = { toggle(item) },
                        open = { expand(); open(Viewing(item, shelf.items, it)) },
                        peek = { from -> peek(from?.let { Viewing(item, listOf(item), it) }) })
                }
            }
        }
    }
}

@Composable
internal fun rememberThumbnail(item: MediaItem, library: PickerLibrary): ImageBitmap? =
    produceState<ImageBitmap?>(null, item.uri) { value = library.media.thumbnail(item)?.asImageBitmap() }.value

@Composable
private fun MediaTile(
    item: MediaItem, order: Int, library: PickerLibrary, modifier: Modifier,
    toggle: () -> Unit, open: (Rect) -> Unit, peek: (Rect?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val haptics = LocalHapticFeedback.current
    val chosen = order > 0
    val scale by animateFloatAsState(if (chosen) .88f else 1f, motion.fastSpatialSpec(), label = "Chosen")
    val corner by animateDpAsState(if (chosen) 28.dp else 20.dp, motion.fastSpatialSpec(), label = "Tile corner")
    val image = rememberThumbnail(item, library)
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val bounds = { place[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero }
    val currentOpen by rememberUpdatedState(open)
    val currentPeek by rememberUpdatedState(peek)
    val currentToggle by rememberUpdatedState(toggle)
    val label = (if (item.video) "Video, " else "Photo, ") + item.name
    Box(modifier.aspectRatio(1f).background(if (chosen) colors.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(20.dp))) {
        Box(Modifier.fillMaxSize().onPlaced { place[0] = it }
            .graphicsLayer { scaleX = scale; scaleY = scale; clip = true; shape = RoundedCornerShape(corner) }
            .background(colors.surfaceContainerHighest)
            .pointerInput(item.uri) {
                var held = false
                detectTapGestures(
                    onPress = { tryAwaitRelease(); if (held) { held = false; currentPeek(null) } },
                    onLongPress = { held = true; haptics.performHapticFeedback(HapticFeedbackType.LongPress); currentPeek(bounds()) },
                    onTap = { currentOpen(bounds()) },
                )
            }
            .semantics {
                contentDescription = label
                role = Role.Image
                selected = chosen
                onClick("Preview") { currentOpen(bounds()); true }
                customActions = listOf(CustomAccessibilityAction(if (chosen) "Remove" else "Select") { currentToggle(); true })
            },
        ) {
            val shown by animateFloatAsState(if (image != null) 1f else 0f, motion.defaultEffectsSpec(), label = "Thumbnail")
            image?.let { Image(it, null, Modifier.fillMaxSize().graphicsLayer { alpha = shown }, contentScale = ContentScale.Crop) }
            if (item.video) Row(Modifier.align(Alignment.BottomStart).padding(6.dp).background(colors.scrim.copy(alpha = .6f), CircleShape).padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(14.dp), tint = androidx.compose.ui.graphics.Color.White)
                Text(clock(item.durationMs), color = androidx.compose.ui.graphics.Color.White, style = NodMono.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            }
        }
        Box(Modifier.align(Alignment.TopEnd).size(48.dp).toggleable(chosen, role = Role.Checkbox) { toggle() }
            .semantics { contentDescription = if (chosen) "Chosen, number $order" else "Select ${item.name}" }, contentAlignment = Alignment.Center) {
            OrderBadge(order)
        }
    }
}

/** An open ring until chosen, then the item's place in the message on Nod's own shape. */
@Composable
internal fun OrderBadge(order: Int) {
    val colors = MaterialTheme.colorScheme
    val chosen = order > 0
    val grown by animateFloatAsState(if (chosen) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Badge")
    val shape = nodShape()
    Box(contentAlignment = Alignment.Center) {
        if (!chosen) Box(Modifier.size(24.dp).background(colors.scrim.copy(alpha = .25f), CircleShape)
            .border(2.dp, androidx.compose.ui.graphics.Color.White, CircleShape))
        val last = remember { intArrayOf(order) }.apply { if (chosen) this[0] = order }[0]
        if (grown > .01f) Box(Modifier.graphicsLayer { scaleX = grown; scaleY = grown; rotationZ = -40f * (1 - grown) }.size(30.dp).background(colors.primary, shape), contentAlignment = Alignment.Center) {
            Text("$last", color = colors.onPrimary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

internal fun clock(ms: Long): String = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }

@Composable
private fun PartialAccess(manage: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(bottom = 4.dp), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Nod sees only the items you picked.", Modifier.weight(1f).padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(manage) { Text("Manage") }
        }
    }
}

@Composable
internal fun PickerNote(title: String, detail: String, action: String? = null, run: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NodAvatar(NodState.Idle, Modifier.size(64.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) FilledTonalButton(run, shapes = pressMorph()) { Text(action) }
    }
}

/** Said before Android's own prompt: what Nod would see, what it does with it, and that there are other ways. */
@Composable
private fun PickerRationale(refused: Boolean, bottom: Dp, allow: () -> Unit, system: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = bottom + 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NodAvatar(if (refused) NodState.Idle else NodState.NeedsYou, Modifier.size(52.dp))
        Text(if (refused) "Photo access is off" else "Pick photos without leaving Nod", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() })
        Text(if (refused) "Android’s picker, Files and Camera all work without it. You can turn it on whenever you like."
            else "Allow access to browse here. Only files you choose and send leave this phone.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(allow, shapes = pressMorph(), modifier = Modifier.heightIn(min = 48.dp)) { Text(if (refused) "Turn on access" else "Continue") }
            FilledTonalButton(system, shapes = pressMorph(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Use Android’s picker") }
        }
    }
}

@Composable
private fun FilesPage(state: PickerState, library: PickerLibrary, request: PickerRequest, bottom: Dp) {
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val browse = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch { state.add(library, uris) }
    }
    PickerPage(bottom, problem) {
        PickerDoor("Browse this phone", "Downloads, Drive and other storage. Pick several at once.", NodIcons.Document) {
            problem = if (runCatching { browse.launch(arrayOf("*/*")) }.isFailure) "This phone has no file browser Nod can open." else null
        }
        PickerDoor("From Artifacts", "Files Nod made or already has.", NodIcons.Apps) { state.close(); request.artifacts() }
        Text("Up to 90 MB a file.", Modifier.padding(start = 4.dp, top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CameraPage(state: PickerState, library: PickerLibrary, bottom: Dp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun arrived(taken: Boolean) {
        val uri = target ?: return
        target = null
        if (taken) scope.launch { state.add(library, listOf(uri)) }
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), ::arrived)
    val film = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo(), ::arrived)
    fun shoot(video: Boolean) {
        problem = runCatching {
            val uri = cameraTarget(context, video)
            target = uri
            (if (video) film else photo).launch(uri)
        }.exceptionOrNull()?.let { target = null; "This phone has no camera app Nod can open." }
    }
    PickerPage(bottom, problem) {
        PickerDoor("Take a photo", "Opens your camera. The photo goes only into this message.", NodIcons.Picture) { shoot(false) }
        PickerDoor("Record a video", "Keep it short: up to 90 MB.", Icons.Default.PlayArrow) { shoot(true) }
    }
}

@Composable
private fun PickerPage(bottom: Dp, problem: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
        problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun PickerDoor(title: String, detail: String, icon: ImageVector, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(open, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(52.dp).background(colors.secondaryContainer, nodShape()), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun PickerSearch(value: String, hint: String, change: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val colors = MaterialTheme.colorScheme
    BasicTextField(value, change, Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(focus).background(colors.surfaceContainerHigh, CircleShape).padding(horizontal = 16.dp, vertical = 12.dp),
        singleLine = true, cursorBrush = SolidColor(colors.primary), textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        decorationBox = { field -> Box { if (value.isEmpty()) Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge); field() } })
}

private val TrayRoom = 168.dp

/** What is going with the message. It rises from where the composer sits, and carries the composer's own words. */
@Composable
internal fun PickerTray(state: PickerState, modifier: Modifier, library: PickerLibrary, accepts: (String) -> Boolean) {
    val motion = MaterialTheme.motionScheme
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    AnimatedVisibility(state.chosen.isNotEmpty(), modifier,
        enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
        exit = slideOutVertically(motion.defaultSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec())) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), color = colors.surfaceContainerHigh, shadowElevation = 6.dp) {
            Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val list = rememberLazyListState()
                LaunchedEffect(state.chosen.size) { if (state.chosen.isNotEmpty()) list.animateScrollToItem(state.chosen.lastIndex) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(Modifier.weight(1f), list, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.chosen, key = { it.uri.toString() }) { item ->
                            Box(Modifier.animateItem().size(64.dp)) {
                                val image = if (item.picture || item.video) rememberThumbnail(item, library) else null
                                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(colors.secondaryContainer), contentAlignment = Alignment.Center) {
                                    if (image != null) Image(image, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(NodIcons.Document, null, Modifier.size(20.dp), tint = colors.onSecondaryContainer)
                                        Text(item.name, Modifier.padding(horizontal = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSecondaryContainer, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Box(Modifier.align(Alignment.TopEnd).size(32.dp).toggleable(true, role = Role.Button) { state.toggle(item) }
                                    .semantics { contentDescription = "Remove ${item.name}" }, contentAlignment = Alignment.TopEnd) {
                                    Icon(Icons.Default.Close, null, Modifier.padding(4.dp).size(18.dp).background(colors.scrim.copy(alpha = .6f), CircleShape).padding(3.dp), tint = androidx.compose.ui.graphics.Color.White)
                                }
                            }
                        }
                    }
                    if (state.chosen.any { it.picture }) {
                        val size = state.chosen.sumOf { it.size }
                        FilterChip(state.smaller, { state.smaller = !state.smaller },
                            { Text(if (state.smaller) "Smaller" else if (size > 0) "Original · ${Formatter.formatShortFileSize(context, size)}" else "Original") },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.semantics { stateDescription = if (state.smaller) "Photos are sent at up to 2048 pixels, without location" else "Photos are sent as they are" })
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicTextField(state.caption, { if (accepts(it)) state.caption = it },
                        Modifier.weight(1f).heightIn(min = 56.dp).background(colors.surfaceContainerLowest, RoundedCornerShape(28.dp)).padding(horizontal = 18.dp, vertical = 16.dp),
                        maxLines = 4, cursorBrush = SolidColor(colors.primary), textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        decorationBox = { field -> Box { if (state.caption.isEmpty()) Text("Add a message…", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge); field() } })
                    val count = state.chosen.size
                    Button(state::send, shapes = pressMorph(), modifier = Modifier.height(56.dp).semantics { contentDescription = "Send $count ${if (count == 1) "file" else "files"}" }) {
                        Text("Send", style = MaterialTheme.typography.titleMedium)
                        if (count > 1) Text(" $count", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
