package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.DiagnosticDetail
import io.github.ichiro786.nodandroid.data.DiagnosticEntry
import io.github.ichiro786.nodandroid.data.DiagnosticMessage
import io.github.ichiro786.nodandroid.data.FeedbackDeliveryReceipt
import io.github.ichiro786.nodandroid.data.FeedbackReportSnapshot
import io.github.ichiro786.nodandroid.data.Pairing
import io.github.ichiro786.nodandroid.data.ParsedDiagnosticReport
import io.github.ichiro786.nodandroid.data.PrivacyNotice
import io.github.ichiro786.nodandroid.data.feedbackReceiptDetail
import io.github.ichiro786.nodandroid.data.feedbackReceiptTitle
import io.github.ichiro786.nodandroid.data.feedbackStatusLabel
import io.github.ichiro786.nodandroid.data.parseDiagnosticReport
import io.github.ichiro786.nodandroid.data.safeFeedbackIssueUrl
import io.github.ichiro786.nodandroid.ui.components.NodSegments
import io.github.ichiro786.nodandroid.ui.theme.NodMono

private val diagnosticTabs = listOf("Chat", "Activity", "Connections", "Details")

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun DiagnosticReviewSection(
    included: Boolean,
    report: FeedbackReportSnapshot?,
    parsed: ParsedDiagnosticReport?,
    expired: Boolean,
    loading: Boolean,
    error: String?,
    preview: Boolean,
    confirmed: Boolean,
    enabled: Boolean,
    onToggleIncluded: (Boolean) -> Unit,
    onTogglePreview: () -> Unit,
    onRefresh: () -> Unit,
    onConfirmChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val chevron by animateFloatAsState(
        targetValue = if (preview) 180f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "Diagnostics chevron",
    )
    Panel {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(
                    value = included,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onToggleIncluded,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Include diagnostic report", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Redaction is best effort. Review before sending.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Switch(checked = included, onCheckedChange = null, enabled = enabled)
        }

        AnimatedVisibility(
            visible = included,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (loading) WorkLoading()
                if (error != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.errorContainer,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(error, color = colors.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FilledTonalButton(onRefresh, enabled = enabled && !loading) {
                                    Text("Try again")
                                }
                                TextButton({ onToggleIncluded(false) }, enabled = enabled) {
                                    Text("Continue without report")
                                }
                            }
                        }
                    }
                }

                if (report == null && !loading && error == null) {
                    OutlinedButton(onRefresh, enabled = enabled) {
                        Text("Prepare diagnostic report")
                    }
                } else if (report != null && parsed == null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.errorContainer,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "This report cannot be shared safely. Refresh it or continue without a report.",
                                color = colors.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onRefresh, enabled = enabled && !loading) {
                                    Text("Refresh")
                                }
                                TextButton({ onToggleIncluded(false) }, enabled = enabled) {
                                    Text("Remove report")
                                }
                            }
                        }
                    }
                } else if (report != null && parsed != null) {
                    if (expired) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = colors.errorContainer,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        ) {
                            Text(
                                "This diagnostic report expired. Refresh it before sending.",
                                Modifier.fillMaxWidth().padding(12.dp),
                                color = colors.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilledTonalButton(
                            onTogglePreview,
                            modifier = Modifier.heightIn(min = 48.dp).semantics {
                                stateDescription = if (preview) "Expanded" else "Collapsed"
                            },
                        ) {
                            Text(if (preview) "Hide report" else "Review report")
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                null,
                                Modifier.padding(start = 4.dp).size(18.dp).rotate(chevron),
                            )
                        }
                        OutlinedButton(onRefresh, enabled = enabled && !loading, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                            Text("Refresh", Modifier.padding(start = 6.dp))
                        }
                    }

                    AnimatedVisibility(
                        visible = preview,
                        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                        exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                    ) {
                        DiagnosticReportBrowser(parsed)
                    }

                    if (!expired) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(
                                    value = confirmed,
                                    enabled = enabled && !loading,
                                    role = Role.Checkbox,
                                    onValueChange = onConfirmChange,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = confirmed, onCheckedChange = null, enabled = enabled && !loading)
                            Text(
                                "I reviewed this diagnostic report for private details",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiagnosticReportBrowser(report: ParsedDiagnosticReport) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var selectedTab by rememberSaveable(report.generatedAt) { mutableIntStateOf(0) }
    var showRaw by rememberSaveable(report.generatedAt) { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val coverage = report.coverage
        if (coverage.redactionUnavailable || coverage.hasUnavailable || coverage.truncated) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = colors.tertiaryContainer,
            ) {
                Text(
                    when {
                        coverage.redactionUnavailable ->
                            "Message content and logs were omitted because redaction was unavailable."
                        coverage.hasUnavailable && coverage.truncated ->
                            "Some diagnostics were unavailable and older entries were trimmed to fit."
                        coverage.hasUnavailable -> "Some diagnostics were unavailable."
                        else -> "Older entries were trimmed to fit the report size limit."
                    },
                    Modifier.fillMaxWidth().padding(10.dp),
                    color = colors.onTertiaryContainer,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        NodSegments(diagnosticTabs, selectedTab) { selectedTab = it }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = { fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
            label = "Diagnostic tab",
        ) { tab ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tab) {
                    0 -> DiagnosticMessagesTab(report.messages)
                    1 -> DiagnosticActivityTab(report)
                    2 -> DiagnosticConnectionsTab(report.connections)
                    else -> DiagnosticDetailsTab(report, showRaw) { showRaw = !showRaw }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticMessagesTab(messages: List<DiagnosticMessage>) {
    if (messages.isEmpty()) {
        Text(
            "No message content in this report.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    messages.forEach { message ->
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(message.roleLabel, style = MaterialTheme.typography.labelLarge)
                    message.age?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SelectionContainer {
                    Text(message.text, style = MaterialTheme.typography.bodySmall)
                }
                val meta = buildList {
                    message.characters?.let { add("$it chars") }
                    message.attachmentCount?.takeIf { it > 0 }?.let { add("$it attachments") }
                    if (message.hasReply) add("Reply")
                }
                if (meta.isNotEmpty()) {
                    Text(
                        meta.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticActivityTab(report: ParsedDiagnosticReport) {
    if (!report.hasActivity) {
        Text(
            "No recent activity in this report.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (report.turns.isNotEmpty()) {
        DiagnosticGroup("Requests", report.turns)
    }
    if (report.logs.isNotEmpty()) {
        DiagnosticGroup("Tools and logs", report.logs)
    }
    if (report.execution.isNotEmpty()) {
        DiagnosticGroup("Agent activity", report.execution)
    }
    if (report.activity.isNotEmpty()) {
        DiagnosticGroup("App activity", report.activity)
    }
}

@Composable
private fun DiagnosticConnectionsTab(connections: List<DiagnosticEntry>) {
    if (connections.isEmpty()) {
        Text(
            "No connections in this report.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    connections.forEach { DiagnosticEntryRow(it) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiagnosticDetailsTab(
    report: ParsedDiagnosticReport,
    showRaw: Boolean,
    toggleRaw: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val rawChevron by animateFloatAsState(
        targetValue = if (showRaw) 180f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "Raw JSON chevron",
    )
    if (report.overview.isNotEmpty()) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.surfaceContainerLowest,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Report overview", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                DiagnosticDetailList(report.overview)
            }
        }
    }
    if (report.coverage.sections.isNotEmpty()) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.surfaceContainerLowest,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Included sections", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                report.coverage.sections.forEach { section ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(section.label, style = MaterialTheme.typography.bodySmall)
                            val detail = buildString {
                                append(if (section.status == "unavailable") "Unavailable" else "${section.rows} rows")
                                if (section.truncated) append(" · trimmed")
                            }
                            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        StatusPill(
                            label = if (section.status == "unavailable") "Unavailable" else "Collected",
                            warning = section.status == "unavailable",
                            quiet = section.status != "unavailable",
                        )
                    }
                }
            }
        }
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(onClick = toggleRaw)
                    .semantics { stateDescription = if (showRaw) "Expanded" else "Collapsed" }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Full report (JSON)", style = MaterialTheme.typography.titleSmall)
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(rawChevron))
            }
            AnimatedVisibility(
                visible = showRaw,
                enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                SelectionContainer {
                    Text(
                        report.rawJson,
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        style = NodMono.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticGroup(title: String, entries: List<DiagnosticEntry>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            Modifier.padding(top = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        entries.forEach { DiagnosticEntryRow(it) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiagnosticEntryRow(entry: DiagnosticEntry) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var expanded by remember { mutableStateOf(false) }
    val expandable = entry.details.isNotEmpty()
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "Entry chevron",
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth()) {
            val rowMod = if (expandable) {
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .padding(12.dp)
            } else {
                Modifier.fillMaxWidth().padding(12.dp)
            }
            Row(
                rowMod,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.bodyMedium)
                    entry.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    entry.age?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
                entry.status?.let { status ->
                    StatusPill(
                        label = feedbackStatusLabel(status),
                        warning = status in setOf("failed", "reconnect", "error", "unavailable"),
                        quiet = status !in setOf("failed", "reconnect", "error", "unavailable", "waiting", "connecting"),
                    )
                }
                if (expandable) {
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(chevron))
                }
            }
            AnimatedVisibility(
                visible = expanded && expandable,
                enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HorizontalDivider(color = colors.outlineVariant)
                    DiagnosticDetailList(entry.details)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticDetailList(details: List<DiagnosticDetail>) {
    val colors = MaterialTheme.colorScheme
    details.forEach { item ->
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(item.label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            SelectionContainer {
                Text(item.value, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrivacyNoticeSection(
    notice: PrivacyNotice?,
    loading: Boolean,
    error: Boolean,
    retry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "Privacy chevron",
    )
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Text("Privacy notice", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(chevron))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        loading && notice == null -> WorkLoading()
                        error && notice == null -> WorkError("Couldn’t load the privacy notice.", retry)
                        notice?.content.isNullOrBlank() -> Text(
                            "No privacy notice is published by this server.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        else -> SelectionContainer {
                            Text(notice!!.content!!.trim(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FeedbackConsentNotice(recipient: String?, draftSummary: Boolean = false) {
    val target = recipient?.takeIf { it.isNotBlank() }?.let { " to $it" }.orEmpty()
    val subject = if (draftSummary) "this bug report summary and any included diagnostic report" else "your feedback and any included diagnostic report"
    Text(
        "Sends $subject as written$target. Check for private details before sending.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeedbackReceiptCard(
    receipt: FeedbackDeliveryReceipt,
    pair: Pairing?,
    busy: Boolean,
    isDraft: Boolean,
    onCheckStatus: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onFinish: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val safeUrl = remember(receipt.issueUrl, pair) {
        if (pair == null) null else safeFeedbackIssueUrl(receipt.issueUrl, pair)
    }
    val tone = when (receipt.status) {
        "submitted" -> colors.tertiaryContainer to colors.onTertiaryContainer
        "rejected" -> colors.errorContainer to colors.onErrorContainer
        else -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    val icon = when (receipt.status) {
        "submitted" -> Icons.Outlined.CheckCircle
        "rejected" -> Icons.Default.Close
        else -> Icons.Outlined.Info
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = tone.first,
        modifier = Modifier.fillMaxWidth().semantics {
            liveRegion = if (receipt.isRejected || receipt.needsCheck) LiveRegionMode.Assertive else LiveRegionMode.Polite
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(20.dp), tint = tone.second)
                Text(
                    feedbackReceiptTitle(receipt, hasDraftReport = isDraft),
                    style = MaterialTheme.typography.titleSmall,
                    color = tone.second,
                )
            }
            Text(
                feedbackReceiptDetail(receipt),
                style = MaterialTheme.typography.bodySmall,
                color = tone.second,
            )
            receipt.httpStatus?.let { code ->
                Text(
                    "HTTP $code",
                    style = MaterialTheme.typography.labelSmall,
                    color = tone.second.copy(alpha = 0.8f),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (safeUrl != null) {
                    FilledTonalButton(
                        { runCatching { uriHandler.openUri(safeUrl) } },
                        modifier = Modifier.heightIn(min = 48.dp).semantics {
                            contentDescription = "Open submitted report in browser"
                        },
                    ) { Text("View report") }
                }
                if (receipt.needsCheck && onCheckStatus != null) {
                    OutlinedButton(onCheckStatus, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (busy) "Checking…" else "Check delivery status")
                    }
                }
                if (receipt.canRetry && onRetry != null) {
                    Button(onRetry, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (busy) "Retrying…" else if (isDraft) "Send the report again" else "Retry attachments")
                    }
                }
                if (receipt.status == "partial" && onFinish != null) {
                    TextButton(onFinish, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Finish without report")
                    }
                }
            }
        }
    }
}

internal fun parseValidatedReport(content: String?): ParsedDiagnosticReport? =
    content?.let(::parseDiagnosticReport)
