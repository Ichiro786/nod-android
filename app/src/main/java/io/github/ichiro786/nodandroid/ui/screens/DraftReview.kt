package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.FeedbackDeliveryReceipt
import io.github.ichiro786.nodandroid.data.FeedbackDraftRepository
import io.github.ichiro786.nodandroid.data.FeedbackReportSnapshot
import io.github.ichiro786.nodandroid.data.HttpFailure
import io.github.ichiro786.nodandroid.data.NodApi
import io.github.ichiro786.nodandroid.data.feedbackErrorMessage
import io.github.ichiro786.nodandroid.data.isFeedbackRejection
import io.github.ichiro786.nodandroid.data.normalizeFeedbackId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DraftReview(api: NodApi, id: String, close: () -> Unit) {
    val normalizedId = remember(id) { normalizeFeedbackId(id) }
    val repository = remember(api) { FeedbackDraftRepository(api) }
    val action = rememberWorkAction()
    val scope = rememberCoroutineScope()
    val online = LocalConnection.current == Connection.Connected

    if (normalizedId == null) {
        WorkSheet("Bug report", close, secure = true) {
            Column(
                Modifier.padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WorkError("This bug report link is invalid.")
                FilledTonalButton(close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
            }
        }
        return
    }

    val draftRead = workRead(repository, normalizedId) { repository.draft(normalizedId) }
    val contextRead = workRead(repository, normalizedId) { repository.context() }
    val privacyRead = workRead(repository, normalizedId) { repository.privacy() }

    var receiptOverride by remember(normalizedId) { mutableStateOf<FeedbackDeliveryReceipt?>(null) }
    var includeReport by rememberSaveable(normalizedId) { mutableStateOf(false) }
    var report by remember(normalizedId) { mutableStateOf<FeedbackReportSnapshot?>(null) }
    var reportLoading by remember(normalizedId) { mutableStateOf(false) }
    var reportError by remember(normalizedId) { mutableStateOf<String?>(null) }
    var reportPreview by remember(normalizedId) { mutableStateOf(false) }
    var reportConfirmed by remember(normalizedId) { mutableStateOf(false) }
    var summaryConfirmed by rememberSaveable(normalizedId) { mutableStateOf(false) }
    var finishedPartial by rememberSaveable(normalizedId) { mutableStateOf(false) }

    val draft = draftRead.value
    val activeReceipt = receiptOverride ?: draft?.receipt
    val sentReceipt = activeReceipt?.takeUnless { it.isRejected }
    val parsedReport = remember(report?.content) { parseValidatedReport(report?.content) }
    val reportExpired = report?.isExpired() == true

    fun refreshReport() {
        if (reportLoading || !online) return
        reportLoading = true
        reportError = null
        report = null
        reportPreview = false
        reportConfirmed = false
        scope.launch {
            try {
                val snapshot = repository.buildReport()
                if (parseValidatedReport(snapshot.content) == null) {
                    reportError = "Update Nod to prepare a redacted diagnostic report, or continue without one."
                } else {
                    report = snapshot
                    reportPreview = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportError = feedbackErrorMessage(e, "Couldn’t build a diagnostic report.")
            } finally {
                reportLoading = false
            }
        }
    }

    val canSend = online &&
        draft != null &&
        draft.enabled &&
        summaryConfirmed &&
        !action.busy &&
        !reportLoading &&
        (!includeReport || (report != null && parsedReport != null && !reportExpired && reportConfirmed))

    WorkSheet("Bug report", { if (!action.busy) close() }, secure = true) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WorkError(action.error)

            if (draft == null && !draftRead.error) {
                WorkLoading()
            }
            if (draftRead.error && draft == null) {
                WorkError("Couldn’t load this bug report. It may have expired or been removed.") {
                    draftRead.retry++
                }
            }

            if (draft != null) {
                Panel {
                    Text(
                        "Report summary",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    SelectionContainer {
                        Text(draft.summary, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (sentReceipt != null) {
                    val displayed = if (finishedPartial && sentReceipt.status == "partial") {
                        sentReceipt.copy(
                            status = "submitted",
                            canRetryAttachments = false,
                            message = "Sent without the diagnostic report.",
                        )
                    } else {
                        sentReceipt
                    }
                    FeedbackReceiptCard(
                        receipt = displayed,
                        pair = api.pair,
                        busy = action.busy,
                        isDraft = true,
                        onCheckStatus = if (displayed.needsCheck && online) {
                            {
                                action.perform(
                                    "Couldn’t check delivery status. Try again when connected.",
                                    explain = { feedbackErrorMessage(it, "Couldn’t check delivery status.") },
                                ) {
                                    receiptOverride = repository.status(normalizedId)
                                }
                            }
                        } else null,
                        onRetry = if (displayed.canRetry && online) {
                            {
                                action.perform(
                                    "Couldn’t retry sending the diagnostic report.",
                                    explain = { feedbackErrorMessage(it, "Couldn’t retry sending the diagnostic report.") },
                                ) {
                                    try {
                                        receiptOverride = repository.retry(normalizedId)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        val code = (e as? HttpFailure)?.code
                                        if (code == 410) {
                                            receiptOverride = displayed.copy(
                                                canRetryAttachments = false,
                                                message = feedbackErrorMessage(
                                                    e,
                                                    "The diagnostic report is no longer available to retry. You can finish without it.",
                                                ),
                                            )
                                        } else if (code == 409 || code == 503) {
                                            throw e
                                        } else {
                                            receiptOverride = FeedbackDeliveryReceipt(
                                                submissionId = normalizedId,
                                                status = "unknown",
                                                message = feedbackErrorMessage(
                                                    e,
                                                    "Delivery couldn’t be confirmed. Check status before retrying.",
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        } else null,
                        onFinish = if (displayed.status == "partial") {
                            { finishedPartial = true }
                        } else null,
                    )
                } else {
                    if (activeReceipt?.isRejected == true) {
                        FeedbackReceiptCard(
                            receipt = activeReceipt,
                            pair = api.pair,
                            busy = action.busy,
                            isDraft = true,
                        )
                    }

                    if (!draft.enabled) {
                        Text(
                            "Feedback delivery isn’t enabled on this server.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        DiagnosticReviewSection(
                            included = includeReport,
                            report = report,
                            parsed = parsedReport,
                            expired = reportExpired,
                            loading = reportLoading,
                            error = reportError,
                            preview = reportPreview,
                            confirmed = reportConfirmed,
                            enabled = online && !action.busy,
                            onToggleIncluded = { checked ->
                                includeReport = checked
                                reportConfirmed = false
                                if (!checked) {
                                    reportPreview = false
                                    reportError = null
                                } else if (report == null && !reportLoading) {
                                    refreshReport()
                                }
                            },
                            onTogglePreview = { reportPreview = !reportPreview },
                            onRefresh = ::refreshReport,
                            onConfirmChange = { reportConfirmed = it },
                        )

                        PrivacyNoticeSection(
                            notice = privacyRead.value,
                            loading = !privacyRead.error && privacyRead.value == null,
                            error = privacyRead.error,
                            retry = { privacyRead.retry++ },
                        )

                        FeedbackConsentNotice(
                            recipient = contextRead.value?.recipient,
                            draftSummary = true,
                        )

                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(
                                    value = summaryConfirmed,
                                    enabled = online && !action.busy,
                                    role = Role.Checkbox,
                                    onValueChange = { summaryConfirmed = it },
                                ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = summaryConfirmed,
                                onCheckedChange = null,
                                enabled = online && !action.busy,
                            )
                            Text(
                                "I reviewed this bug report summary for private details",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        Button(
                            onClick = {
                                if (includeReport && report?.isExpired() == true) {
                                    report = null
                                    reportConfirmed = false
                                    reportPreview = false
                                    reportError = "Refresh the diagnostic report before sending."
                                    return@Button
                                }
                                action.perform(
                                    "Delivery couldn’t be confirmed. Check status before sending again.",
                                    explain = { feedbackErrorMessage(it, "Couldn’t send this bug report.") },
                                ) {
                                    try {
                                        val result = repository.sendDraft(
                                            normalizedId,
                                            if (includeReport) report?.id else null,
                                        )
                                        receiptOverride = result
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        if (isFeedbackRejection(e)) {
                                            if ((e as? HttpFailure)?.code == 410) {
                                                report = null
                                                reportConfirmed = false
                                                reportPreview = false
                                                reportError = "Refresh the diagnostic report before sending."
                                            }
                                            throw e
                                        } else {
                                            receiptOverride = FeedbackDeliveryReceipt(
                                                submissionId = normalizedId,
                                                status = "unknown",
                                                message = feedbackErrorMessage(
                                                    e,
                                                    "Delivery couldn’t be confirmed. Check status before sending again.",
                                                ),
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            enabled = canSend,
                        ) {
                            Text(if (action.busy) "Sending…" else "Send report")
                        }
                    }
                }
            }

            if (action.busy) WorkLoading()
            FilledTonalButton(close, enabled = !action.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close")
            }
        }
    }
}
