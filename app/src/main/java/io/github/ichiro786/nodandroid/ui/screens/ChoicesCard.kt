@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*
import kotlinx.coroutines.delay

@Composable
internal fun ChoicesCard(message: Message, home: Home, repository: NodRepository) {
    val choices = message.answerChoices ?: return
    if (choices.options.isEmpty()) return
    val id = message.id
    val interaction = message.interaction
    val receipt = home.answered[id] ?: message.choiceAnswer?.text
    if (!receipt.isNullOrBlank()) {
        ApprovalReceiptRow("Question", ApprovalReceipt(receipt, ReceiptKind.Answered))
        return
    }
    var expiredNow by remember(id, interaction?.validUntil) { mutableStateOf(interaction?.expired() == true) }
    LaunchedEffect(id, interaction?.validUntil, message.openQuestion) {
        val until = interaction?.expiryInstant() ?: return@LaunchedEffect
        while (true) {
            val waitMs = until.toEpochMilli() - System.currentTimeMillis()
            if (waitMs <= 0L) {
                expiredNow = true
                return@LaunchedEffect
            }
            delay(waitMs.coerceAtMost(86_400_000L))
        }
    }
    val locked = !message.openQuestion || expiredNow
    val enabled = !locked && home.canAnswer(message)
    var selected by remember(id, interaction?.id, choices) { mutableStateOf(emptyList<String>()) }
    var custom by remember(id, interaction?.id, choices) { mutableStateOf("") }
    val kind = remember(choices) { choices.askKind() }
    val haptics = LocalHapticFeedback.current
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val shown = if (locked) message.selectedIds else selected
            if (!locked) {
                Text(if (choices.multiple) "Choose up to ${minOf(6, choices.options.size)} · ${selected.size} selected" else "Choose one",
                    style = MaterialTheme.typography.labelLarge)
            }
            AskControls(choices, kind, shown, enabled) { option ->
                val next = when {
                    option == null -> emptyList()
                    option.id in selected && kind != AskKind.Slider -> selected - option.id
                    !choices.multiple -> listOf(option.id)
                    selected.size < 6 -> selected + option.id
                    else -> selected
                }
                if (enabled && next != selected) {
                    haptics.performHapticFeedback(when {
                        kind == AskKind.Slider -> HapticFeedbackType.SegmentTick
                        next.size < selected.size -> HapticFeedbackType.ToggleOff
                        else -> HapticFeedbackType.ToggleOn
                    })
                    selected = next
                    if (!choices.multiple && next.isNotEmpty()) custom = ""
                }
            }
            if (locked) {
                val closedLabel = if (expiredNow) "Expired" else interaction?.statusLabel() ?: "Closed"
                Text(home.answered[id] ?: message.choiceAnswer?.text ?: closedLabel,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                interaction?.expiryInstant()?.let { until ->
                    Text("Open until ${local(until.toString())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(custom, {
                    if (repository.safeInput(it)) {
                        custom = it
                        if (it.isNotBlank() && !choices.multiple) selected = emptyList()
                    }
                }, Modifier.fillMaxWidth(), enabled = enabled, label = { Text("Write your own answer") })
                val answer = choices.answer(selected, custom)
                if (answer == null && custom.isNotBlank()) {
                    Text(if (custom.clearsChat()) "A chat command can’t be used as an answer." else "Shorten your answer.",
                        color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = {
                    if (message.openQuestion && home.canAnswer(message) && answer != null) {
                        repository.choose(id, answer.ids, custom)
                    }
                }, enabled = enabled && answer != null) {
                    Text("Submit")
                }
                ProgressOrError(home, id)
            }
        }
    }
}

@Composable
private fun AskControls(
    choices: Choices, kind: AskKind, selected: List<String>, enabled: Boolean, pick: (Option?) -> Unit,
) {
    val options = choices.options
    val group = Modifier.fillMaxWidth().then(if (choices.multiple) Modifier else Modifier.selectableGroup())
    when (kind) {
        AskKind.Slider -> {
            val stop = options.indexOfFirst { it.id in selected } + 1
            val valueLabel = options.getOrNull(stop - 1)?.caption ?: "Not selected"
            Text(valueLabel, style = MaterialTheme.typography.titleMedium)
            Slider(value = stop.toFloat(), onValueChange = { pick(choices.optionAtStop(it)) },
                enabled = enabled, valueRange = 0f..options.size.toFloat(), steps = options.size - 1,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "Answer"
                    stateDescription = valueLabel
                })
            Text(options.joinToString(" · ") { it.caption }, style = MaterialTheme.typography.bodySmall)
        }
        AskKind.MultiToggle -> FlowRow(group, horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                AskOption(option, option.id in selected, true, enabled, kind, Modifier, pick)
            }
        }
        else -> BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = if (kind == AskKind.Rows) false else {
                val measurer = rememberTextMeasurer()
                val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                val widest = options.maxOf { measurer.measure("✓ ${it.caption}", style, maxLines = 1).size.width }
                val required = with(LocalDensity.current) { widest.toDp() } + 32.dp
                maxWidth / options.size >= maxOf(48.dp, required)
            }
            if (!compact) {
                Column(group, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { option ->
                        val checked = option.id in selected
                        val available = enabled && (!choices.multiple || checked || selected.size < 6)
                        AskOption(option, checked, choices.multiple, available, AskKind.Rows, Modifier.fillMaxWidth(), pick)
                    }
                }
            } else {
                Row(group.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(
                    if (kind == AskKind.Toggle) 8.dp else 2.dp)) {
                    options.forEach { option ->
                        AskOption(option, option.id in selected, false, enabled, kind,
                            Modifier.weight(1f).fillMaxHeight(), pick)
                    }
                }
            }
        }
    }
}

@Composable
private fun AskOption(
    option: Option, checked: Boolean, multiple: Boolean, enabled: Boolean, kind: AskKind,
    modifier: Modifier, pick: (Option?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val row = kind == AskKind.Rows
    val radius by animateDpAsState(when {
        checked -> 8.dp
        row -> 12.dp
        kind == AskKind.Segmented -> 4.dp
        else -> 24.dp
    }, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Answer shape")
    val fill by animateColorAsState(if (checked) colors.primaryContainer else colors.surfaceContainerHighest,
        MaterialTheme.motionScheme.fastEffectsSpec(), label = "Answer fill")
    val action = if (multiple) Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox) { pick(option) }
        else Modifier.selectable(checked, enabled = enabled, role = Role.RadioButton) { pick(option) }
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
        .background(fill).then(action).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = if (row) Arrangement.spacedBy(12.dp) else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        if (row) {
            if (multiple) Checkbox(checked, null, enabled = enabled)
            else RadioButton(checked, null, enabled = enabled)
        } else if (checked) {
            Text("✓ ", Modifier.clearAndSetSemantics {}, color = colors.onPrimaryContainer)
        }
        Text(option.caption, style = if (row) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
            color = when {
                checked -> colors.onPrimaryContainer
                !enabled -> colors.onSurfaceVariant
                else -> colors.onSurface
            })
    }
}
