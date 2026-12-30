package io.github.ichiro786.nodandroid.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import io.github.ichiro786.nodandroid.ui.components.*
import kotlinx.coroutines.delay

/** The waiting pill never grows a label or a clock, even on long or queued turns. */
@Composable
internal fun ReplyPill(label: String) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.background(colors.surfaceContainerHigh, CircleShape).height(40.dp)
        .padding(horizontal = 16.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        NodDots(colors.primary, dot = 6.dp)
    }
}

/** The steps are still available on demand, including a single tool now that it isn't printed in the pill. */
@Composable
internal fun WorkingRow(home: Home, modifier: Modifier = Modifier) {
    val steps = remember(home.current, home.delegated) { home.chatTimeline() }
    var expanded by remember(home.current.ifEmpty { home.delegated }.firstOrNull()?.turnId) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val hasDetails = steps.size > 1 || (steps.isNotEmpty() && (home.phase == RunPhase.Tool || !home.working))
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.large).then(
            if (!hasDetails) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = if (expanded) "Hide steps" else "Show steps") {
                expanded = !expanded
            }.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(40.dp)) { NodAvatar(home.state, Modifier.size(30.dp), animated = false) }
            ReplyPill(home.replyLabel())
            if (hasDetails) {
                val turn by animateFloatAsState(if (expanded) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Steps")
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = turn }, tint = colors.onSurfaceVariant)
            }
        }
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(expanded && hasDetails, enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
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

    }
}

/** Independent of the waiting pill: tool and handoff activity can overlap streamed prose. */
@Composable
internal fun BrowserRow(home: Home, modifier: Modifier = Modifier) {
    val sheet = LocalAgentSheet.current ?: return
    val motion = MaterialTheme.motionScheme
    val open = { sheet.show(AgentTab.Browser) }
    Column(modifier) {
        if (home.handoffTurn != null) {
            // The Browser pane validates live privacy, origin, revision and offer before granting control.
            Surface(open, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlCue(BrowserControl.Offered)
                    Text("Review handoff", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        } else AnimatedVisibility(home.browsing != null, enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec())) {
            BrowserCard(home, open)
        }
    }
}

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
