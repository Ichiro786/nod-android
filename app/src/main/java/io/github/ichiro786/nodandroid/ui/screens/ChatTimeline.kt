package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Home
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.chatTimeline
import io.github.ichiro786.nodandroid.ui.components.NodAvatar

/** Nod at work in this chat: its living avatar, what it is doing now, and the steps so far on request. */
@Composable
internal fun WorkingRow(home: Home, modifier: Modifier = Modifier) {
    val steps = remember(home.current) { home.chatTimeline() }
    var expanded by remember(home.current.firstOrNull()?.turnId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val state = if (home.current.isEmpty()) NodState.Thinking else NodState.Working
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.large).then(
            if (steps.size < 2) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = if (expanded) "Hide steps" else "Show steps") {
                expanded = !expanded
            }.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(ReplyGutter)) { NodAvatar(state, Modifier.size(30.dp)) }
            Text(home.step, Modifier.weight(1f, fill = false), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (steps.size > 1) {
                val turn by animateFloatAsState(if (expanded) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Steps")
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = turn }, tint = colors.onSurfaceVariant)
            }
        }
        AnimatedVisibility(expanded && steps.size > 1) {
            Column(Modifier.padding(start = ReplyGutter, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                steps.forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(8.dp).background(if (index == steps.lastIndex) colors.primary else colors.outlineVariant, CircleShape))
                        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
