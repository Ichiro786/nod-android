package io.github.ichiro786.nodandroid.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.ui.theme.NodSheetShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every emoji this phone can draw, grouped and searchable. [current] is the reaction already on the message. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmojiSheet(recent: List<String>, current: String?, close: () -> Unit, pick: (String) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val groups by produceState<Map<String, List<String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            val paint = Paint()
            context.assets.open("emoji.txt").bufferedReader().useLines { emojiGroups(it) }
                .mapValues { (_, variants) -> variants.filter(paint::hasGlyph) }.filterValues { it.isNotEmpty() }
        }
    }
    var search by remember { mutableStateOf("") }
    var tones by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = NodSheetShape, containerColor = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.72f).padding(horizontal = 16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(search, { search = it; tones = null }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search emoji") }, shape = MaterialTheme.shapes.extraLarge,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (search.isEmpty()) null else ({
                    IconButton({ search = "" }) { Icon(Icons.Default.Close, "Clear search") }
                }),
                colors = TextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerHigh, unfocusedContainerColor = colors.surfaceContainerHigh,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent))
            val sections = remember(groups) { emojiSections(groups.orEmpty()) }
            val matches = remember(groups, search) { if (search.isBlank()) emptyList() else searchEmoji(groups.orEmpty(), search) }
            val used = remember(recent) { recent.take(7) }
            val grid = rememberLazyGridState()
            LaunchedEffect(search) { grid.scrollToItem(0) }
            // Where each section's heading landed in the grid.
            val starts = remember(sections, used) {
                var at = if (used.isEmpty()) 0 else used.size + 1
                sections.map { section -> at.also { at += section.entries.size + 1 } }
            }
            val here by remember(starts) { derivedStateOf { starts.indexOfLast { it <= grid.firstVisibleItemIndex }.coerceAtLeast(0) } }
            tones?.let { (name, variants) ->
                Column {
                    Text("Skin tone for $name", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        variants.forEach { emoji -> Glyph(emoji, "$name $emoji", emoji == current, null) { pick(emoji) } }
                    }
                }
            }
            if (search.isBlank()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                sections.forEachIndexed { index, section ->
                    val emoji = section.entries.first().second.first()
                    Glyph(emoji, "Go to ${section.title}", index == here, null) { scope.launch { grid.scrollToItem(starts[index]) } }
                }
            }
            when {
                groups == null -> WorkLoading()
                search.isNotBlank() && matches.isEmpty() -> EmptyPanel("No emoji for “${search.trim()}”")
                else -> LazyVerticalGrid(GridCells.Adaptive(48.dp), Modifier.weight(1f), state = grid, contentPadding = PaddingValues(bottom = 24.dp)) {
                    fun title(text: String) = item(key = "title:$text", span = { GridItemSpan(maxLineSpan) }) {
                        Text(text, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                    fun LazyGridScope.emoji(entries: List<Pair<String, List<String>>>) = items(entries, key = { it.first }) { (name, variants) ->
                        val shown = variants.find { it == search.trim() } ?: variants.find { it == current } ?: variants.first()
                        Glyph(shown, name, current != null && current in variants, if (variants.size > 1) ({ tones = name to variants }) else null) { pick(shown) }
                    }
                    if (search.isNotBlank()) emoji(matches)
                    else {
                        if (used.isNotEmpty()) {
                            title("Recently used")
                            items(used, key = { "used:$it" }) { Glyph(it, "Recent $it", it == current, null) { pick(it) } }
                        }
                        sections.forEach { title(it.title); emoji(it.entries) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Glyph(emoji: String, name: String, active: Boolean, hold: (() -> Unit)?, pick: () -> Unit) {
    val fill = if (active) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent
    Box(Modifier.size(48.dp).padding(2.dp).clip(CircleShape).background(fill).combinedClickable(
        onClick = pick, onLongClickLabel = "Choose skin tone", onLongClick = hold,
    ).semantics { contentDescription = name; selected = active }, contentAlignment = Alignment.Center) {
        Text(emoji, style = MaterialTheme.typography.headlineSmall)
    }
}
