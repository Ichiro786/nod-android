package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlin.math.roundToInt

@Composable
internal fun ModelSheet(models: ModelsRepository, health: ModelHealth, onDismiss: () -> Unit) {
    LaunchedEffect(models) { models.load() }
    val current by models.state.collectAsState()
    val choice = current.snapshot?.selection
    val connection = current.snapshot?.connections?.find { it.id == choice?.connectionId }
    val record = if (connection != null && choice != null) health.of(connection, choice.modelId) else null
    val name = choice?.let { current.snapshot?.modelName(it) }
    val colors = MaterialTheme.colorScheme
    val known = when {
        record?.failing() == true -> "last request failed"
        record?.broken == true -> "not tried since an earlier failure"
        record?.okAt != null -> "working"
        else -> "not used yet"
    }
    WorkSheet("Model and reasoning", onDismiss) {
        val snapshot = current.snapshot
        if (snapshot != null) {
            name?.let {
                Text(it, style = MaterialTheme.typography.titleMedium)
                Text(known.replaceFirstChar { c -> c.uppercase() }, Modifier.padding(bottom = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            ModelPicker(snapshot, ModelTarget.Chat, Modifier.fillMaxWidth().fillMaxHeight(.8f),
                current.error, !current.busy, { models.select(it, onDismiss) }, {}, health = health, heading = false)
        } else if (current.busy) WorkLoading()
        else {
            ModelError(current.error ?: "Couldn’t load models.")
            TextButton(models::load) { Text("Retry") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EffortControl(efforts: List<String>, selected: String?, enabled: Boolean, choose: (String) -> Unit) {
    if (efforts.isEmpty()) return
    val index = efforts.indexOf(selected).coerceAtLeast(0)
    var drag by remember(efforts) { mutableStateOf<Float?>(null) }
    val settled = remember(efforts) { Animatable(index.toFloat()) }
    val motion = MaterialTheme.motionScheme
    LaunchedEffect(drag, index, enabled) {
        if (!enabled) drag = null
        val finger = drag
        if (finger == null) settled.animateTo(index.toFloat(), motion.fastSpatialSpec())
        else settled.snapTo(finger)
    }
    val corner by animateDpAsState(if (drag == null) 20.dp else 8.dp,
        motion.fastSpatialSpec(), label = "Reasoning label")
    val haptics = LocalHapticFeedback.current
    val position = drag ?: settled.value.coerceIn(0f, efforts.lastIndex.toFloat())
    val label = effortName(efforts[position.roundToInt()])
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Reasoning", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Surface(Modifier.animateContentSize(motion.fastSpatialSpec()), shape = RoundedCornerShape(corner), color = MaterialTheme.colorScheme.tertiaryContainer) {
            Text(label, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (efforts.size > 1) FilledTonalIconToggleButton(index == 0, { fast ->
            choose(if (fast) efforts.first() else efforts.firstOrNull { it == "medium" && it != efforts.first() } ?: efforts.last())
        }, enabled = enabled, modifier = Modifier.semantics { contentDescription = "Lowest reasoning effort" }) { Text("ϟ") }
    }
    if (efforts.size > 1) Slider(value = position, onValueChange = { value ->
        if ((drag ?: position).roundToInt() != value.roundToInt()) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        drag = value
    }, enabled = enabled, valueRange = 0f..efforts.lastIndex.toFloat(), onValueChangeFinished = {
        drag?.let { choose(efforts[it.roundToInt()]) }
        drag = null
    }, modifier = Modifier.semantics { contentDescription = "Reasoning effort"; stateDescription = label })
}
