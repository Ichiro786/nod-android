package io.github.ichiro786.nodandroid.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.screens.ChatTimeline
import io.github.ichiro786.nodandroid.ui.screens.WorkSheet

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingHeader(
    hazeState: HazeState, home: Home, onMenu: () -> Unit, onOpenSettings: () -> Unit,
    onStop: () -> Unit, retry: () -> Unit, address: () -> Unit,
    modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var details by remember(home.botId, home.online, home.working) { mutableStateOf(false) }
    val status = when {
        home.connection == Connection.Checking -> "Connecting…"
        home.connection == Connection.Unauthorized -> "Pair again"
        !home.online -> "Offline"
        home.stoppable -> home.step
        home.sending -> "Sending…"
        else -> null
    }
    Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 608.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onBack ?: onMenu, Modifier.size(48.dp).frosted(hazeState, CircleShape)) {
                Icon(if (onBack == null) Icons.Default.Menu else Icons.AutoMirrored.Filled.ArrowBack,
                    if (onBack == null) "Open menu" else "Back")
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(Modifier.animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())
                    .frosted(hazeState, CircleShape).height(56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f, fill = false).height(48.dp)
                        .then(if (status == null) Modifier else Modifier.clickable(role = Role.Button,
                            onClickLabel = if (home.online) "Show activity" else "Connection options") { details = true }),
                        verticalAlignment = Alignment.CenterVertically) {
                        NodAvatar(home.state, Modifier.size(if (status == null) 48.dp else 36.dp))
                        if (status != null) Text(status, Modifier.padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (home.stoppable) IconButton(onStop, Modifier.size(48.dp), enabled = "stop" !in home.submitting) {
                        Icon(Icons.Default.Close, "Stop reply", tint = colors.error)
                    }
                }
            }
            IconButton(onOpenSettings, Modifier.size(48.dp).frosted(hazeState, CircleShape)) {
                Icon(Icons.Default.Person, "Open Settings", tint = colors.primary)
            }
        }
    }
    if (details && status != null) WorkSheet(if (home.online) "Chat activity" else "Your server", { details = false }) {
        if (home.online) {
            if (home.current.isEmpty()) Text(status) else ChatTimeline(home)
        } else {
            Text(home.error ?: "Checking your connection to Nod…")
            if (home.refreshing || home.connection == Connection.Checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(retry, enabled = !home.refreshing) { Text("Retry") }
                TextButton({ details = false; address() }) { Text("Change server") }
                TextButton({ details = false; onOpenSettings() }) { Text("Settings") }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
