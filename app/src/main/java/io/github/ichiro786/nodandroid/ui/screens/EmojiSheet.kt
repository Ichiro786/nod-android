package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmojiSheet(recent: List<String>, close: () -> Unit, pick: (String) -> Unit) {
    val context = LocalContext.current
    val groups by produceState<Map<String, List<String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            context.assets.open("emoji.txt").bufferedReader().useLines { emojiGroups(it) }
        }
    }
    var search by remember { mutableStateOf("") }
    val sections = remember(groups) { emojiSections(groups.orEmpty()) }
    var section by remember { mutableStateOf("All") }
    var tones by remember { mutableStateOf(emptyList<String>()) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).imePadding()) {
            OutlinedTextField(search, { search = it; tones = emptyList() }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("Search emoji") }, shape = MaterialTheme.shapes.extraLarge)
            if (search.isBlank()) Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf("All") + sections.keys).forEach { name ->
                    FilterChip(section == name, { section = name; tones = emptyList() }, label = { Text(name) })
                }
            }
            val matches = remember(groups, search, section) {
                val options = if (search.isBlank() && section != "All") sections[section] else groups
                options.orEmpty().filter { (name, variants) ->
                    name.contains(search.trim(), ignoreCase = true) || search in variants
                }.entries.toList()
            }
            val grid = rememberLazyGridState()
            LaunchedEffect(search, section) { grid.scrollToItem(0) }
            if (tones.isNotEmpty()) {
                Text("Choose skin tone", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState())) { tones.forEach { emoji -> IconButton({ pick(emoji) }) { Text(emoji) } } }
            } else if (search.isBlank() && recent.isNotEmpty()) {
                Text("Recently used", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                FlowRow { recent.take(6).forEach { emoji -> IconButton({ pick(emoji) }) { Text(emoji) } } }
            }
            when {
                groups == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                matches.isEmpty() -> Text("No matching emoji", Modifier.padding(16.dp))
                else -> {
                    Text("Hold an emoji for skin tones", Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge)
                    LazyVerticalGrid(GridCells.Adaptive(48.dp), state = grid, modifier = Modifier.heightIn(max = 420.dp)) {
                        items(matches, key = { it.key }) { (name, variants) ->
                            val emoji = variants.find { it == search } ?: variants.first()
                            Box(Modifier.height(52.dp).combinedClickable(
                                onClick = { pick(emoji) },
                                onLongClickLabel = "Choose skin tone",
                                onLongClick = if (variants.size > 1) ({ tones = variants }) else null,
                            ).semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
