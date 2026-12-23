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
    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())
        .padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        steps.forEachIndexed { index, label ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${index + 1}", color = MaterialTheme.colorScheme.primary)
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
