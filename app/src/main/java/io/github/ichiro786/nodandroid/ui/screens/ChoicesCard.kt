@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import io.github.ichiro786.nodandroid.ui.springUp
import kotlinx.coroutines.delay

@Composable
internal fun ChoicesCard(message: Message, home: Home, repository: NodRepository) {
    val choices = message.answerChoices ?: return
    if (!message.validQuestion) {
        ChatNotice(NoticeText("This question can’t be answered here", "Check the latest question on your paired computer."))
        return
    }
    val id = message.id
    val interaction = message.interaction
    val receipt = home.answered[id] ?: message.choiceAnswer?.text?.takeIf(String::isNotBlank)
        ?: choices.options.filter { it.id in message.selectedIds }.joinToString(" · ") { it.caption }.takeIf { !message.openQuestion }
    if (!receipt.isNullOrBlank()) {
        ApprovalReceiptRow("Question", ApprovalReceipt(receipt, ReceiptKind.Answered))
        return
    }
    var expiredNow by remember(id, interaction?.validUntil) { mutableStateOf(interaction?.expired() == true) }
    LaunchedEffect(id, interaction?.validUntil, message.openQuestion) {
        val until = interaction?.expiryInstant() ?: return@LaunchedEffect
        while (true) {
            val waitMs = java.time.Duration.between(java.time.Instant.now(), until).seconds.coerceIn(0, 86_400) * 1_000L
            if (waitMs <= 0L) {
                if (until.isAfter(java.time.Instant.now())) { delay(100); continue }
                expiredNow = true
                return@LaunchedEffect
            }
            delay(waitMs)
        }
    }
    val locked = !message.openQuestion || expiredNow
    val enabled = !locked && home.currentCard(message)
    var selected by remember(id, interaction, choices, message.text) { mutableStateOf(emptyList<String>()) }
    var custom by remember(id, interaction, choices, message.text) { mutableStateOf("") }
    var cleared by remember(id, interaction, choices, message.text) { mutableStateOf<Pair<List<String>, String>?>(null) }
    val kind = remember(choices) { choices.askKind() }
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().springUp(id), shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerLowest, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val shown = if (locked) message.selectedIds else selected
            if (!locked) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(if (choices.multiple) "Choose up to ${minOf(6, choices.options.size)} · ${selected.size} selected" else "Choose one",
                        Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    interaction?.expiryInstant()?.let { until ->
                        Surface(shape = RoundedCornerShape(50), color = colors.secondaryContainer) {
                            Text("Open until ${local(until.toString())}", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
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
                    cleared = null
                    selected = next
                    if (!choices.multiple && next.isNotEmpty()) custom = ""
                }
            }
            if (locked) {
                val closedLabel = if (expiredNow) "Expired" else interaction?.statusLabel() ?: "Closed"
                Text(home.answered[id] ?: message.choiceAnswer?.text ?: closedLabel,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                OutlinedTextField(custom, {
                    if (repository.safeInput(it)) {
                        cleared = null
                        custom = it
                        if (it.isNotBlank() && !choices.multiple) selected = emptyList()
                    }
                }, Modifier.fillMaxWidth(), enabled = enabled, shape = MaterialTheme.shapes.large,
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.surfaceContainerLow),
                    label = { Text("Write your own answer") })
                if (selected.isNotEmpty() || custom.isNotEmpty() || cleared != null) {
                    TextButton(enabled = enabled, onClick = {
                        val restore = cleared
                        if (restore == null) {
                            cleared = selected to custom
                            selected = emptyList()
                            custom = ""
                        } else {
                            selected = restore.first
                            custom = restore.second
                            cleared = null
                        }
                    }) { Text(if (cleared == null) "Clear answer" else "Undo clear") }
                }
                val answer = choices.answer(selected, custom)?.takeIf { repository.safeInput(it.text) }
                if (answer == null && custom.isNotBlank()) {
                    Text(if (custom.clearsChat()) "A chat command can’t be used as an answer." else "Shorten your answer.",
                        color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = {
                    if (message.openQuestion && home.canAnswer(message) && answer != null) {
                        repository.choose(message, answer.ids, custom)
                    }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shapes = pressMorph(),
                    enabled = enabled && answer != null) {
                    Text(if (id in home.failures) "Try submitting again" else "Submit", style = MaterialTheme.typography.titleMedium)
                }
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    ProgressOrError(home, id)
                    if (id in home.failures && enabled) {
                        Text("Check the chat before submitting again. Your answer may have arrived.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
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
        AskKind.Toggle -> {
            // A switch starts visually off, not answered. Both labels are explicit touch targets so
            // choosing No never requires first selecting Yes (or submitting an implicit default).
            val (off, on) = checkNotNull(choices.togglePair())
            val value = options.singleOrNull { it.id in selected }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AskOption(off, value == off, false, enabled, kind, Modifier.weight(1f), pick)
                    Switch(checked = value == on, enabled = enabled, onCheckedChange = { pick(if (it) on else off) },
                        modifier = Modifier.semantics {
                            contentDescription = "${off.caption} or ${on.caption}"
                            stateDescription = value?.caption ?: "Not selected"
                        })
                    AskOption(on, value == on, false, enabled, kind, Modifier.weight(1f), pick)
                }
            }
        }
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
        AskKind.Date, AskKind.Time, AskKind.Color, AskKind.Rating, AskKind.MultiToggle -> FlowRow(group, horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                AskOption(option, option.id in selected, choices.multiple, enabled, kind, Modifier, pick)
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
                Row(group.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ConnectedGap)) {
                    options.forEachIndexed { index, option ->
                        AskOption(option, option.id in selected, false, enabled, kind,
                            Modifier.weight(1f).fillMaxHeight(), pick, index, options.lastIndex)
                    }
                }
            }
        }
    }
}

@Composable
private fun AskOption(
    option: Option, checked: Boolean, multiple: Boolean, enabled: Boolean, kind: AskKind,
    modifier: Modifier, pick: (Option?) -> Unit, index: Int = 0, last: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    val row = kind == AskKind.Rows
    val radius by animateDpAsState(when {
        checked -> 8.dp
        row -> 12.dp
        else -> 24.dp
    }, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Answer shape")
    val fill by animateColorAsState(if (checked) colors.primaryContainer else colors.surfaceContainerHighest,
        MaterialTheme.motionScheme.fastEffectsSpec(), label = "Answer fill")
    val action = if (multiple) Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox) { pick(option) }
        else Modifier.selectable(checked, enabled = enabled, role = Role.RadioButton) { pick(option) }
    val start = if (index == 0) radius.coerceAtLeast(0.dp) else ConnectedInner
    val end = if (index == last) radius.coerceAtLeast(0.dp) else ConnectedInner
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(start, end, end, start))
        .background(fill).then(action).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = if (row) Arrangement.spacedBy(12.dp) else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        if (row) {
            if (multiple) Checkbox(checked, null, enabled = enabled)
            else RadioButton(checked, null, enabled = enabled)
        } else if (checked) {
            Text("✓ ", Modifier.clearAndSetSemantics {}, color = colors.onPrimaryContainer)
        }
        val label = option.label.trim()
        if (kind == AskKind.Color) {
            val swatch = androidx.compose.ui.graphics.Color(0xFF000000L or label.drop(1).toLong(16))
            val circle = androidx.compose.foundation.shape.CircleShape
            Box(Modifier.size(20.dp).background(swatch, circle).border(1.dp, colors.outline, circle))
            Spacer(Modifier.width(8.dp))
        }
        val caption = when (kind) {
            AskKind.Date -> java.time.LocalDate.parse(label).dayOfWeek.getDisplayName(
                java.time.format.TextStyle.SHORT, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]) + " · " + option.caption
            AskKind.Rating -> "${option.caption} (${label.length})"
            else -> option.caption
        }
        Text(caption, modifier = if (kind == AskKind.Rating) Modifier.clearAndSetSemantics {
            contentDescription = if (label.length == 1) "1 star" else "${label.length} stars"
        } else Modifier, style = if (row) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
            color = when {
                checked -> colors.onPrimaryContainer
                !enabled -> colors.onSurfaceVariant
                else -> colors.onSurface
            })
    }
}
