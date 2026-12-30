package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.FeedbackDeliveryReceipt
import io.github.ichiro786.nodandroid.data.FeedbackDraftRepository
import io.github.ichiro786.nodandroid.data.FeedbackReportSnapshot
import io.github.ichiro786.nodandroid.data.CompanionRepository
import io.github.ichiro786.nodandroid.data.HttpFailure
import io.github.ichiro786.nodandroid.data.NodApi
import io.github.ichiro786.nodandroid.data.feedbackErrorMessage
import io.github.ichiro786.nodandroid.data.isFeedbackRejection
import io.github.ichiro786.nodandroid.data.normalizeFeedbackId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

private const val maxFeedbackLength = 12_000

@Composable
internal fun FeedbackSheet(repository: CompanionRepository, close: () -> Unit) {
    FeedbackSheet(repository, api = null, close = close)
}

@Composable
internal fun FeedbackSheet(repository: CompanionRepository, api: NodApi?, close: () -> Unit) {
    val draftRepo = remember(api) { api?.let(::FeedbackDraftRepository) }
    val online = LocalConnection.current == Connection.Connected
    val context = workRead(repository, Unit) { draftRepo?.context() ?: repository.feedback() }
    val privacy = workRead(repository, Unit) { draftRepo?.privacy() ?: repository.privacy() }
    val action = rememberWorkAction()
    val scope = rememberCoroutineScope()

    var category by rememberSaveable { mutableStateOf("bug") }
    var message by remember { mutableStateOf("") }
    var includeReport by rememberSaveable { mutableStateOf(false) }
    var report by remember { mutableStateOf<FeedbackReportSnapshot?>(null) }
    var reportLoading by remember { mutableStateOf(false) }
    var reportError by remember { mutableStateOf<String?>(null) }
    var reportPreview by remember { mutableStateOf(false) }
    var reportConfirmed by remember { mutableStateOf(false) }
    var submissionId by remember { mutableStateOf(UUID.randomUUID().toString().lowercase(Locale.ROOT)) }
    var payload by remember { mutableStateOf<JsonObject?>(null) }
    var receipt by remember { mutableStateOf<FeedbackDeliveryReceipt?>(null) }
    var finishedPartial by rememberSaveable { mutableStateOf(false) }

    val settings = context.value
    val parsedReport = remember(report?.content) { parseValidatedReport(report?.content) }
    val reportExpired = report?.isExpired() == true
    val sentReceipt = receipt?.takeUnless { it.isRejected }
    val editable = payload == null && !action.busy && online
    val safeMessage = message.isNotBlank() && repository.safeInput(message)
    val reportReady = !includeReport || (report != null && parsedReport != null && !reportExpired && reportConfirmed)
    val canSend = editable && settings?.enabled == true && safeMessage && !reportLoading && reportReady

    fun refreshReport() {
        if (reportLoading || !online) return
        reportLoading = true
        reportError = null
        report = null
        reportPreview = false
        reportConfirmed = false
        scope.launch {
            try {
                val snapshot = if (draftRepo != null) {
                    draftRepo.buildReport()
                } else {
                    val legacy = repository.report()
                    FeedbackReportSnapshot(id = legacy.id, content = legacy.content, expiresAt = null)
                }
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

    WorkSheet("Send feedback", { if (!action.busy) close() }, secure = true) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).imePadding().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WorkError(action.error)
            WorkError("Couldn’t check feedback availability.".takeIf { context.error && settings == null }) {
                context.retry++
            }
            if (settings == null && !context.error) WorkLoading()
            if (settings?.enabled == false) {
                Text(
                    "Feedback delivery is unavailable on this server.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (settings?.enabled == true) {
                if (sentReceipt != null) {
                    val displayed = if (finishedPartial && sentReceipt.status == "partial") {
                        sentReceipt.copy(
                            status = "submitted",
                            canRetryAttachments = false,
                            message = "Feedback sent without missing attachments.",
                        )
                    } else {
                        sentReceipt
                    }
                    FeedbackReceiptCard(
                        receipt = displayed,
                        pair = api?.pair,
                        busy = action.busy,
                        isDraft = false,
                        onCheckStatus = if (displayed.needsCheck && online) {
                            {
                                action.perform(
                                    "Couldn’t check delivery status. Try again when connected.",
                                    explain = { feedbackErrorMessage(it, "Couldn’t check delivery status.") },
                                ) {
                                    val result = draftRepo?.status(submissionId)
                                        ?: FeedbackDeliveryReceipt(
                                            submissionId = submissionId,
                                            status = repository.feedbackStatus(submissionId).status,
                                        )
                                    receipt = result
                                    if (result.isRejected) {
                                        payload = null
                                        submissionId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
                                    }
                                }
                            }
                        } else null,
                        onRetry = if (displayed.canRetry && draftRepo != null && online) {
                            {
                                action.perform(
                                    "Couldn’t retry attachments.",
                                    explain = { feedbackErrorMessage(it, "Couldn’t retry attachments.") },
                                ) {
                                    try {
                                        receipt = draftRepo.retry(submissionId)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        val code = (e as? HttpFailure)?.code
                                        if (code == 410) {
                                            receipt = displayed.copy(
                                                canRetryAttachments = false,
                                                message = feedbackErrorMessage(
                                                    e,
                                                    "The attachments are no longer available. You can finish without them.",
                                                ),
                                            )
                                        } else if (code == 409 || code == 503) {
                                            throw e
                                        } else {
                                            receipt = FeedbackDeliveryReceipt(
                                                submissionId = submissionId,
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
                    if (receipt?.isRejected == true) {
                        FeedbackReceiptCard(
                            receipt = receipt!!,
                            pair = api?.pair,
                            busy = action.busy,
                            isDraft = false,
                        )
                    }

                    Row(
                        Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("bug" to "Bug", "feature" to "Idea", "other" to "Other").forEach { (value, label) ->
                            val selected = category == value
                            FilterChip(
                                selected = selected,
                                onClick = { category = value },
                                label = { Text(label) },
                                enabled = editable,
                                modifier = Modifier.heightIn(min = 48.dp).semantics {
                                    stateDescription = if (selected) "Selected" else "Not selected"
                                },
                            )
                        }
                    }

                    WorkField(
                        value = message,
                        change = { if (repository.safeInput(it)) message = it.take(maxFeedbackLength) },
                        label = when (category) {
                            "feature" -> "What would this help you do?"
                            "other" -> "Tell us what’s on your mind"
                            else -> "What happened?"
                        },
                        enabled = editable,
                        singleLine = false,
                    )
                    Text(
                        "${message.length} / $maxFeedbackLength",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    DiagnosticReviewSection(
                        included = includeReport,
                        report = report,
                        parsed = parsedReport,
                        expired = reportExpired,
                        loading = reportLoading,
                        error = reportError,
                        preview = reportPreview,
                        confirmed = reportConfirmed,
                        enabled = editable,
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
                        notice = privacy.value,
                        loading = !privacy.error && privacy.value == null,
                        error = privacy.error,
                        retry = { privacy.retry++ },
                    )

                    FeedbackConsentNotice(recipient = settings.recipient)

                    Button(
                        onClick = {
                            if (!safeMessage) return@Button
                            if (includeReport && report?.isExpired() == true) {
                                report = null
                                reportConfirmed = false
                                reportPreview = false
                                reportError = "Refresh the diagnostic report before sending."
                                return@Button
                            }
                            val reportId = if (includeReport) {
                                report?.id?.let(::normalizeFeedbackId) ?: run {
                                    report = null
                                    reportConfirmed = false
                                    reportPreview = false
                                    reportError = "Refresh the diagnostic report before sending."
                                    return@Button
                                }
                            } else null
                            val activeId = submissionId
                            val submitted = settings.submission(activeId, category, message, reportId)
                            payload = submitted
                            action.perform(
                                "Delivery is unconfirmed. Check status before sending another report.",
                                explain = { feedbackErrorMessage(it, "Couldn’t send your feedback.") },
                            ) {
                                try {
                                    val result = draftRepo?.sendFeedback(submitted)
                                        ?: FeedbackDeliveryReceipt(
                                            submissionId = activeId,
                                            status = repository.sendFeedback(submitted).status,
                                        )
                                    receipt = result
                                    if (result.isRejected) {
                                        payload = null
                                        submissionId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    if (isFeedbackRejection(e)) {
                                        payload = null
                                        submissionId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
                                        if ((e as? HttpFailure)?.code == 410) {
                                            report = null
                                            reportConfirmed = false
                                            reportPreview = false
                                            reportError = "Refresh the diagnostic report before sending."
                                        }
                                        throw e
                                    } else {
                                        receipt = FeedbackDeliveryReceipt(
                                            submissionId = activeId,
                                            status = "unknown",
                                            message = feedbackErrorMessage(
                                                e,
                                                "Delivery couldn’t be confirmed. Check status before sending another report.",
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        enabled = canSend,
                    ) {
                        Text(if (action.busy) "Sending…" else "Send feedback")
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

