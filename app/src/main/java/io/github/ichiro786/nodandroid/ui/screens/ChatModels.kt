package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlin.math.roundToInt

@Composable
internal fun ChatModels(models: ModelsRepository, health: ModelHealth) {
    var open by remember { mutableStateOf(false) }
    val current by models.state.collectAsState()
    val choice = current.snapshot?.selection
    val connection = current.snapshot?.connections?.find { it.id == choice?.connectionId }
    val record = if (connection != null && choice != null) health.of(connection, choice.modelId) else null
    val name = choice?.let { current.snapshot?.modelName(it) }
    val colors = MaterialTheme.colorScheme
    val known = when {
        record?.broken == true -> "last request failed"
        record?.okAt != null -> "working"
        else -> "not used yet"
    }
    IconButton({ open = true; models.load() }, Modifier.size(48.dp).semantics {
        contentDescription = "Choose chat model"
        stateDescription = if (name == null) "None chosen" else "$name, $known"
    }) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            Icon(io.github.ichiro786.nodandroid.ui.components.NodIcons.Spark, null, Modifier.size(24.dp), tint = colors.onSurface)
            Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(when {
                name == null || record?.broken == true -> colors.error
                record?.okAt != null -> colors.tertiary
                else -> colors.outline
            }, CircleShape))
        }
    }
    if (open) WorkSheet("Model and reasoning", { open = false }) {
        val state by models.state.collectAsState()
        val snapshot = state.snapshot
        if (snapshot != null) {
            name?.let {
                Text(it, style = MaterialTheme.typography.titleMedium)
                Text(known.replaceFirstChar { c -> c.uppercase() }, Modifier.padding(bottom = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            ModelPicker(snapshot, ModelTarget.Chat, Modifier.fillMaxWidth().fillMaxHeight(.8f),
                state.error, !state.busy, { models.select(it) { open = false } }, {}, health = health, heading = false)
        } else if (state.busy) WorkLoading()
        else {
            ModelError(state.error ?: "Couldn’t load models.")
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
