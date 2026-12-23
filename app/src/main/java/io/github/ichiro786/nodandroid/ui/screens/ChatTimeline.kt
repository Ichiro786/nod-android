package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.chatTimeline

@Composable
internal fun ChatTimeline(home: Home) {
    if (home.current.isEmpty()) return
    val steps = remember(home.current) { home.chatTimeline() }
    var expanded by remember(home.current.first().turnId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainer) {
        Column {
            TextButton({ expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }) {
                Text("Chat activity · ${steps.size}", Modifier.weight(1f).padding(start = 8.dp))
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.rotate(if (expanded) 180f else 0f))
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    steps.forEachIndexed { index, label ->
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${index + 1}", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
