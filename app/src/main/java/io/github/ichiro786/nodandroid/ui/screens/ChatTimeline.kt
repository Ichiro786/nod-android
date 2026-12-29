package io.github.ichiro786.nodandroid.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.*
import io.github.ichiro786.nodandroid.ui.theme.NodMono
import kotlinx.coroutines.delay

/** A reply on its way: dancing dots from the moment of sending until the first words, what Nod is doing, and the steps so far on request. */
@Composable
internal fun WorkingRow(home: Home, modifier: Modifier = Modifier) {
    val steps = remember(home.current, home.delegated) { home.chatTimeline() }
    var expanded by remember(home.current.ifEmpty { home.delegated }.firstOrNull()?.turnId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val elapsed = runElapsed(home.chatRun)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.large).then(
            if (steps.size < 2) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = if (expanded) "Hide steps" else "Show steps") {
                expanded = !expanded
            }.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(40.dp)) { NodAvatar(home.state, Modifier.size(30.dp), animated = false) }
            val label = home.replyLabel(elapsed)
            val plain = label in quietLabels
            Row(Modifier.weight(1f, fill = false).clip(CircleShape).background(colors.surfaceContainerHigh)
                .animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())
                .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) { if (plain) contentDescription = label },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NodDots(colors.primary, dot = 6.dp)
                // The dots say "a moment" by themselves. Words join them once there is something to say.
                if (!plain) Text(label, Modifier.weight(1f, fill = false), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            elapsedLabel(elapsed)?.let {
                Text(it, Modifier.padding(start = 8.dp).semantics { contentDescription = "Running for $it" }, color = colors.onSurfaceVariant, style = NodMono)
            }
            if (steps.size > 1) {
                val turn by animateFloatAsState(if (expanded) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Steps")
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = turn }, tint = colors.onSurfaceVariant)
            }
        }
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(expanded && steps.size > 1, enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
            Column(Modifier.padding(start = ReplyGutter, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                steps.forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(8.dp).background(if (index == steps.lastIndex) colors.primary else colors.outlineVariant, CircleShape))
                        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        val sheet = LocalAgentSheet.current
        if (sheet != null) AnimatedVisibility(home.browsing != null, enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
            BrowserCard(home, { sheet.show(AgentTab.Browser) }, Modifier.padding(start = 40.dp, top = 8.dp))
        }
    }
}

/** Labels the dots already say. */
private val quietLabels = setOf("Sending", "Queued", "Thinking", "Working", "Writing")

/** Ms since [run] started, ticking once a second only while the row that shows it is on screen. */
@Composable
private fun runElapsed(run: ChatRun?): Long {
    if (run == null) return 0
    val now by produceState(SystemClock.elapsedRealtime(), run.startedAt) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }
    return (now - run.startedAt).coerceAtLeast(0)
}

/** A run that stopped reporting: says what is known and gives the owner the next move. */
@Composable
internal fun StalledCard(home: Home, repository: NodRepository, switchModel: (() -> Unit)?, modifier: Modifier = Modifier) {
    val run = home.chatRun ?: return
    val stopping = "stop" in home.submitting
    StatusCard(
        icon = Icons.Default.Refresh, title = "No answer yet", body = run.stalledReason(),
        modifier = modifier, tone = CardTone.Notice, trailing = elapsedLabel(runElapsed(run)),
    ) {
        if (home.restartable() != null) CardAction("Retry", primary = true, enabled = home.online && !stopping) { repository.restart() }
        if (switchModel != null && run.stalled in listOf(RunPhase.Thinking, RunPhase.Streaming, null)) CardAction("Switch model", onClick = switchModel)
        CardAction(if (stopping) "Stopping…" else "Stop", enabled = !stopping && home.online) { repository.stop() }
    }
}
