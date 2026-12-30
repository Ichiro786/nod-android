package io.github.ichiro786.nodandroid.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.CampaignOption
import io.github.ichiro786.nodandroid.data.CampaignProfileQuestion
import io.github.ichiro786.nodandroid.data.CampaignSession
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.FixedOnboardingProfile
import io.github.ichiro786.nodandroid.data.HttpFailure
import io.github.ichiro786.nodandroid.data.NodApi
import io.github.ichiro786.nodandroid.data.OnboardingCampaignRepository
import io.github.ichiro786.nodandroid.data.OnboardingProfileDraft
import io.github.ichiro786.nodandroid.data.campaignDiscordUrl
import io.github.ichiro786.nodandroid.data.campaignEmailMaxChars
import io.github.ichiro786.nodandroid.data.campaignForumUrl
import io.github.ichiro786.nodandroid.data.campaignPrivacyUrl
import io.github.ichiro786.nodandroid.data.campaignProfileCompanySizes
import io.github.ichiro786.nodandroid.data.campaignProfileJobs
import io.github.ichiro786.nodandroid.data.campaignProfileRoles
import io.github.ichiro786.nodandroid.data.campaignProfileScopes
import io.github.ichiro786.nodandroid.data.campaignProfileTextChars
import io.github.ichiro786.nodandroid.data.campaignProfileWhoFor
import io.github.ichiro786.nodandroid.data.campaignSafeHttpsUrl
import io.github.ichiro786.nodandroid.data.campaignSurveyActiveDays
import io.github.ichiro786.nodandroid.data.campaignTermsUrl
import io.github.ichiro786.nodandroid.data.campaignUnlinkEmail
import io.github.ichiro786.nodandroid.data.campaignUpdatesEmailConsentText
import io.github.ichiro786.nodandroid.data.campaignValidEmail
import io.github.ichiro786.nodandroid.data.campaignValidSurveyKey
import io.github.ichiro786.nodandroid.data.explanation
import io.github.ichiro786.nodandroid.data.serverMessage
import io.github.ichiro786.nodandroid.ui.components.NodIcons
import io.github.ichiro786.nodandroid.ui.theme.NodMono

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CampaignSheet(api: NodApi, close: () -> Unit) {
    val repository = remember(api) { OnboardingCampaignRepository(api) }
    val online = LocalConnection.current == Connection.Connected
    val context = LocalContext.current
    val read = workRead(repository, Unit) { repository.session() }
    val accountAction = rememberWorkAction()
    val setupAction = rememberWorkAction()
    val welcomeAction = rememberWorkAction()
    val suggestionsAction = rememberWorkAction()
    val profileAction = rememberWorkAction()
    val emailAction = rememberWorkAction()
    val surveyAction = rememberWorkAction()

    var welcomeStatus by remember(api) { mutableStateOf<String?>(null) }
    var suggestionsStatus by remember(api) { mutableStateOf<String?>(null) }
    var profileStatus by remember(api) { mutableStateOf<String?>(null) }
    var profileNeedsRetry by remember(api) { mutableStateOf(false) }
    var sharedProfile by remember(api) { mutableStateOf<FixedOnboardingProfile?>(null) }
    var emailStatus by remember(api) { mutableStateOf<String?>(null) }
    var emailNeedsRetry by remember(api) { mutableStateOf(false) }
    var email by remember(api) { mutableStateOf("") }
    var emailConsent by remember(api) { mutableStateOf(false) }
    var includeProfile by remember(api) { mutableStateOf(false) }
    var surveyStatus by remember(api) { mutableStateOf<String?>(null) }
    var surveyInput by remember(api) { mutableStateOf("") }
    var linkError by remember(api) { mutableStateOf<String?>(null) }

    fun openLink(url: String) {
        linkError = if (openCampaignUrl(context, url)) null else "Couldn’t open a browser for this link."
    }

    val session = read.value
    val settings = session?.settings
    val usageEnabled = settings?.usageData == true
    val canEdit = online && !read.error && settings != null

    WorkSheet("Onboarding & updates", close) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .animateContentSize()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!online) {
                Text(
                    "Reconnect to view or change onboarding and update preferences.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (online && session == null && !read.error) WorkLoading()
            if (read.error) {
                WorkError("Couldn’t load onboarding settings from your Nod server.") { read.retry++ }
            }

            if (session != null && settings != null) {
                PrivacyCampaignPanel(
                    session = session,
                    enabled = canEdit && !accountAction.busy,
                    busy = accountAction.busy,
                    error = accountAction.error,
                    onRefresh = {
                        accountAction.perform("Couldn’t refresh settings.", ::campaignErrorMessage) {
                            read.value = repository.session()
                            read.error = false
                        }
                    },
                    onUsageData = { checked ->
                        accountAction.perform("Couldn’t update usage data preference.", ::campaignErrorMessage) {
                            val updated = repository.updateUsageData(checked)
                            read.value = updated
                            if (updated.settings?.usageData != true) {
                                sharedProfile = null
                                includeProfile = false
                                emailConsent = false
                            }
                        }
                    },
                    onTraces = { checked ->
                        accountAction.perform("Couldn’t update conversation traces.", ::campaignErrorMessage) {
                            read.value = repository.updateTraces(checked)
                        }
                    },
                    onNotifyTeamBots = {
                        accountAction.perform("Couldn’t save team bots preference.", ::campaignErrorMessage) {
                            read.value = repository.setTeamBotsNotified()
                        }
                    },
                    onDismissTeamBots = {
                        accountAction.perform("Couldn’t dismiss team bots notice.", ::campaignErrorMessage) {
                            read.value = repository.dismissTeamBots()
                        }
                    },
                    onMarkBotsIntroSeen = {
                        accountAction.perform("Couldn’t save bots intro state.", ::campaignErrorMessage) {
                            read.value = repository.markBotsIntroSeen()
                        }
                    },
                )

                WelcomeAndSuggestionsPanel(
                    onboardingCompleted = settings.onboardingCompleted,
                    online = online,
                    setupBusy = setupAction.busy,
                    setupError = setupAction.error,
                    onCompleteSetup = {
                        setupAction.perform("Couldn’t finish setup.", ::campaignErrorMessage) {
                            read.value = repository.completeOnboarding()
                        }
                    },
                    welcomeBusy = welcomeAction.busy,
                    welcomeError = welcomeAction.error,
                    welcomeStatus = welcomeStatus,
                    onWelcome = {
                        welcomeStatus = null
                        welcomeAction.perform("Couldn’t send the welcome message.", ::campaignErrorMessage) {
                            repository.welcome()
                            welcomeStatus = "Welcome message requested on your Nod server."
                        }
                    },
                    suggestionsBusy = suggestionsAction.busy,
                    suggestionsError = suggestionsAction.error,
                    suggestionsStatus = suggestionsStatus,
                    onSuggestions = {
                        suggestionsStatus = null
                        suggestionsAction.perform("Couldn’t request first-task suggestions.", ::campaignErrorMessage) {
                            repository.requestSuggestions()
                            suggestionsStatus = "Nod started preparing task suggestions. They’ll appear in chat without starting any work."
                        }
                    },
                )

                ProfileCampaignPanel(
                    sessionKey = api,
                    usageShared = usageEnabled,
                    online = online,
                    busy = profileAction.busy,
                    error = profileAction.error,
                    status = profileStatus,
                    needsRetry = profileNeedsRetry,
                    onChanged = {
                        sharedProfile = null
                        includeProfile = false
                        profileStatus = null
                        profileNeedsRetry = false
                        profileAction.error = null
                    },
                    onContinueWithoutRetry = {
                        profileNeedsRetry = false
                        profileAction.error = null
                        profileStatus = "Sharing wasn’t retried. Check your saved profile in Memory."
                    },
                    onSave = { draft ->
                        profileStatus = null
                        profileNeedsRetry = false
                        profileAction.perform(
                            label = "Couldn’t save your profile.",
                            explain = { error ->
                                if ((error as? HttpFailure)?.code == 502) {
                                    profileNeedsRetry = true
                                }
                                campaignErrorMessage(error)
                            },
                        ) {
                            // Recheck before sending. The profile endpoint follows the host's current analytics consent.
                            val fresh = repository.session()
                            check(fresh.settings?.usageData == usageEnabled && (usageEnabled || fresh.analytics?.enabled != true))
                            val result = repository.saveProfile(draft)
                            sharedProfile = if (result.shared) draft.toFixedProfile() else null
                            if (!result.shared) includeProfile = false
                            profileStatus = if (result.shared) {
                                "Profile saved and shared with the Nod team."
                            } else {
                                "The server accepted the profile. It is saved only if memory is on."
                            }
                        }
                    },
                )

                UpdatesEmailPanel(
                    available = session.capabilities.updatesEmail,
                    usageShared = usageEnabled,
                    online = online,
                    email = email,
                    onEmailChange = {
                        email = it
                        emailStatus = null
                        emailNeedsRetry = false
                        emailAction.error = null
                    },
                    consent = emailConsent,
                    onConsentChange = {
                        emailConsent = it
                        emailStatus = null
                        emailAction.error = null
                    },
                    sharedProfile = sharedProfile,
                    includeProfile = includeProfile,
                    onIncludeProfileChange = { includeProfile = it },
                    busy = emailAction.busy,
                    error = emailAction.error,
                    status = emailStatus,
                    needsRetry = emailNeedsRetry,
                    onOpenPrivacy = { openLink(campaignPrivacyUrl) },
                    onSkip = {
                        email = ""
                        emailConsent = false
                        includeProfile = false
                        emailNeedsRetry = false
                        emailAction.error = null
                        emailStatus = "Skipped email updates."
                    },
                    onSubscribe = {
                        emailStatus = null
                        emailNeedsRetry = false
                        val profileToSend = sharedProfile.takeIf { includeProfile && usageEnabled }
                        emailAction.perform(
                            label = "Couldn’t confirm email signup.",
                            explain = { error ->
                                val code = (error as? HttpFailure)?.code
                                if (code == 502 || code == 409) emailNeedsRetry = true
                                campaignErrorMessage(error)
                            },
                        ) {
                            repository.subscribeUpdatesEmail(email, emailConsent, profileToSend)
                            email = ""
                            emailConsent = false
                            includeProfile = false
                            emailNeedsRetry = false
                            emailStatus = "Signed up for Nod updates."
                        }
                    },
                )

                SurveysCampaignPanel(
                    session = session,
                    openWeb = { openLink(api.pair.origin) },
                    online = online,
                    surveyInput = surveyInput,
                    onSurveyInputChange = {
                        surveyInput = it
                        surveyStatus = null
                    },
                    busy = surveyAction.busy,
                    error = surveyAction.error,
                    status = surveyStatus,
                    onMarkSeen = {
                        surveyStatus = null
                        val key = surveyInput.trim()
                        surveyAction.perform("Couldn’t mark that survey as seen.", ::campaignErrorMessage) {
                            repository.markSurveySeen(key)
                            surveyInput = ""
                            surveyStatus = "Marked survey as seen on your server."
                            read.value = repository.session()
                        }
                    },
                )
            }

            CommunityLinksPanel(linkError = linkError, onOpenLink = ::openLink)

            TextButton(close, Modifier.align(Alignment.End)) { Text("Close") }
        }
    }
}

@Composable
private fun PrivacyCampaignPanel(
    session: CampaignSession,
    enabled: Boolean,
    busy: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onUsageData: (Boolean) -> Unit,
    onTraces: (Boolean) -> Unit,
    onNotifyTeamBots: () -> Unit,
    onDismissTeamBots: () -> Unit,
    onMarkBotsIntroSeen: () -> Unit,
) {
    val settings = session.settings ?: return
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Privacy & account",
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onRefresh, enabled = enabled) { Text("Refresh") }
        }
        SwitchRow(
            title = "Share usage data",
            detail = "Basic usage events only. Turning this off also disables surveys and product email signups.",
            checked = settings.usageData,
            onChange = onUsageData,
            enabled = enabled,
            icon = Icons.Default.Info,
        )
        AnimatedVisibility(
            visible = session.capabilities.traces,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SwitchRow(
                    title = "Share conversation traces",
                    detail = "Sends conversations, including what Nod reads and does, to the Nod team at n8n to fix issues. Personal details Nod recognizes are removed first. Kept 14 days, never used to train AI.",
                    checked = settings.traces,
                    onChange = onTraces,
                    enabled = enabled,
                    icon = Icons.Default.Lock,
                )
            }
        }
        AnimatedVisibility(
            visible = !settings.teamBotsNotified && !settings.teamBotsDismissed,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text("Team bots updates", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Get notified on your Nod server when team bots become available.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                WorkActions {
                    FilledTonalButton(onNotifyTeamBots, enabled = enabled) { Text("Notify me") }
                    TextButton(onDismissTeamBots, enabled = enabled) { Text("Dismiss") }
                }
            }
        }
        if (settings.teamBotsNotified) {
            CampaignStatusText("You opted in to team bots updates.")
        } else if (settings.teamBotsDismissed) {
            Text(
                "Team bots notice dismissed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!settings.botsIntroSeen) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Bots introduction hasn’t been marked seen yet.",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onMarkBotsIntroSeen, enabled = enabled) { Text("Mark seen") }
            }
        }
        if (busy) WorkLoading()
        WorkError(error)
    }
}

@Composable
private fun WelcomeAndSuggestionsPanel(
    onboardingCompleted: Boolean,
    online: Boolean,
    setupBusy: Boolean,
    setupError: String?,
    onCompleteSetup: () -> Unit,
    welcomeBusy: Boolean,
    welcomeError: String?,
    welcomeStatus: String?,
    onWelcome: () -> Unit,
    suggestionsBusy: Boolean,
    suggestionsError: String?,
    suggestionsStatus: String?,
    onSuggestions: () -> Unit,
) {
    Panel {
        Text(
            "Welcome & first tasks",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            if (onboardingCompleted) {
                "Setup is complete. You can send the welcome message or ask Nod to prepare fresh first-task ideas."
            } else {
                "Setup isn’t complete yet. Finish connecting an AI provider and email before sending the welcome message."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!onboardingCompleted) {
            OutlinedButton(
                onCompleteSetup,
                Modifier.fillMaxWidth(),
                enabled = online && !setupBusy,
            ) { Text("Complete setup") }
            WorkError(setupError)
        }
        WorkActions {
            FilledTonalButton(
                onWelcome,
                enabled = online && onboardingCompleted && !welcomeBusy,
            ) {
                Icon(NodIcons.Spark, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (welcomeBusy) "Sending…" else "Send welcome")
            }
            OutlinedButton(
                onSuggestions,
                enabled = online && !suggestionsBusy,
            ) {
                Text(if (suggestionsBusy) "Preparing…" else "Prepare suggestions")
            }
        }
        Text(
            "Suggestions are generated in the background and appear as choices in chat. Nothing starts until you tap one.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (welcomeBusy || suggestionsBusy) WorkLoading()
        WorkError(welcomeError)
        welcomeStatus?.let { CampaignStatusText(it) }
        WorkError(suggestionsError)
        suggestionsStatus?.let { CampaignStatusText(it) }
    }
}

@Composable
private fun ProfileCampaignPanel(
    sessionKey: Any,
    usageShared: Boolean,
    online: Boolean,
    busy: Boolean,
    error: String?,
    status: String?,
    needsRetry: Boolean,
    onChanged: () -> Unit,
    onContinueWithoutRetry: () -> Unit,
    onSave: (OnboardingProfileDraft) -> Unit,
) {
    var draft by remember(sessionKey) { mutableStateOf(OnboardingProfileDraft()) }
    var editingQuestion by remember(sessionKey) { mutableStateOf<CampaignProfileQuestion?>(null) }
    var seenQuestions by remember(sessionKey) { mutableStateOf<Set<CampaignProfileQuestion>>(emptySet()) }
    val questions = draft.applicableQuestions()
    val currentQuestion = editingQuestion ?: questions.firstOrNull { it !in seenQuestions }
    val validationError = draft.validationError()
    var showRoleOther by remember(sessionKey) { mutableStateOf(false) }
    var showJobsOther by remember(sessionKey) { mutableStateOf(false) }

    fun updateDraft(next: OnboardingProfileDraft, markSeen: CampaignProfileQuestion? = null) {
        val previous = draft
        val clean = next.applicable()
        val allowed = clean.applicableQuestions().toSet()
        var nextSeen = (if (markSeen != null) seenQuestions + markSeen else seenQuestions) intersect allowed
        if (markSeen == CampaignProfileQuestion.Scope &&
            previous.roles.any { it !in clean.roles } &&
            clean.roles.isEmpty() &&
            clean.roleText.isNullOrBlank()
        ) {
            nextSeen = nextSeen - CampaignProfileQuestion.Roles
        }
        draft = clean
        seenQuestions = nextSeen
        onChanged()
    }

    fun finishQuestion(question: CampaignProfileQuestion) {
        seenQuestions = seenQuestions + question
        if (editingQuestion == question) editingQuestion = null
    }

    Panel {
        Text(
            "About you",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            if (usageShared) {
                "Optional answers help Nod tailor suggestions from day one and are also shared with the Nod team while Share usage data is on."
            } else {
                "If memory is on, Nod saves these optional answers on your server to tailor suggestions."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        questions.forEach { question ->
            val answered = question in seenQuestions && question != currentQuestion
            if (answered) {
                val summary = draft.answerLabel(question) ?: "Skipped"
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            question.prompt,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(summary, style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(
                        onClick = {
                            editingQuestion = question
                            if (question == CampaignProfileQuestion.Roles && !draft.roleText.isNullOrBlank()) {
                                showRoleOther = true
                            }
                            if (question == CampaignProfileQuestion.Jobs && !draft.jobsText.isNullOrBlank()) {
                                showJobsOther = true
                            }
                        },
                        enabled = !busy,
                    ) {
                        Icon(Icons.Outlined.Create, contentDescription = "Edit ${question.prompt}")
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = currentQuestion != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            currentQuestion?.let { question ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        buildString {
                            append(question.prompt)
                            if (question.multi) append(" Pick as many as you like.")
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    when (question) {
                        CampaignProfileQuestion.Scope -> SingleChoiceChips(
                            options = campaignProfileScopes,
                            selectedId = draft.scope,
                            enabled = !busy,
                            onSelect = { id ->
                                updateDraft(draft.copy(scope = id), markSeen = CampaignProfileQuestion.Scope)
                                if (editingQuestion == question) editingQuestion = null
                            },
                        )
                        CampaignProfileQuestion.Roles -> {
                            val roleOptions = campaignProfileRoles.filter { !it.personalOnly || draft.scope == "personal" }
                            MultiChoiceChips(
                                options = roleOptions,
                                selectedIds = draft.roles,
                                enabled = !busy,
                                onToggle = { id ->
                                    val nextRoles = if (id in draft.roles) draft.roles - id else draft.roles + id
                                    updateDraft(draft.copy(roles = nextRoles))
                                },
                            )
                            OtherChoiceField(
                                label = "Something else",
                                value = draft.roleText.orEmpty(),
                                open = showRoleOther || !draft.roleText.isNullOrBlank(),
                                enabled = !busy,
                                onOpen = { showRoleOther = true },
                                onChange = { text -> updateDraft(draft.copy(roleText = text.take(campaignProfileTextChars))) },
                                onClear = {
                                    showRoleOther = false
                                    updateDraft(draft.copy(roleText = null))
                                },
                            )
                        }
                        CampaignProfileQuestion.WhoFor -> SingleChoiceChips(
                            options = campaignProfileWhoFor,
                            selectedId = draft.whoFor,
                            enabled = !busy,
                            onSelect = { id ->
                                updateDraft(draft.copy(whoFor = id), markSeen = CampaignProfileQuestion.WhoFor)
                                if (editingQuestion == question) editingQuestion = null
                            },
                        )
                        CampaignProfileQuestion.Size -> SingleChoiceChips(
                            options = campaignProfileCompanySizes,
                            selectedId = draft.companySize,
                            enabled = !busy,
                            onSelect = { id ->
                                updateDraft(draft.copy(companySize = id), markSeen = CampaignProfileQuestion.Size)
                                if (editingQuestion == question) editingQuestion = null
                            },
                        )
                        CampaignProfileQuestion.Jobs -> {
                            MultiChoiceChips(
                                options = campaignProfileJobs,
                                selectedIds = draft.jobs,
                                enabled = !busy,
                                onToggle = { id ->
                                    val nextJobs = if (id in draft.jobs) draft.jobs - id else draft.jobs + id
                                    updateDraft(draft.copy(jobs = nextJobs))
                                },
                            )
                            OtherChoiceField(
                                label = "Something else",
                                value = draft.jobsText.orEmpty(),
                                open = showJobsOther || !draft.jobsText.isNullOrBlank(),
                                enabled = !busy,
                                onOpen = { showJobsOther = true },
                                onChange = { text -> updateDraft(draft.copy(jobsText = text.take(campaignProfileTextChars))) },
                                onClear = {
                                    showJobsOther = false
                                    updateDraft(draft.copy(jobsText = null))
                                },
                            )
                        }
                    }
                    WorkActions {
                        if (question.multi) {
                            FilledTonalButton(
                                onClick = { finishQuestion(question) },
                                enabled = !busy,
                            ) { Text(if (editingQuestion == question) "Done" else "Continue") }
                        }
                        TextButton(
                            onClick = {
                                val cleared = when (question) {
                                    CampaignProfileQuestion.Scope -> draft.copy(scope = null)
                                    CampaignProfileQuestion.Roles -> {
                                        showRoleOther = false
                                        draft.copy(roles = emptyList(), roleText = null, whoFor = null)
                                    }
                                    CampaignProfileQuestion.WhoFor -> draft.copy(whoFor = null)
                                    CampaignProfileQuestion.Size -> draft.copy(companySize = null)
                                    CampaignProfileQuestion.Jobs -> {
                                        showJobsOther = false
                                        draft.copy(jobs = emptyList(), jobsText = null)
                                    }
                                }
                                updateDraft(cleared, markSeen = question)
                                if (editingQuestion == question) editingQuestion = null
                            },
                            enabled = !busy,
                        ) { Text("Not now") }
                    }
                }
            }
        }

        if (validationError != null) CampaignErrorText(validationError)
        if (busy) WorkLoading()
        WorkError(error)
        status?.let { CampaignStatusText(it) }

        WorkActions {
            Button(
                onClick = { onSave(draft) },
                enabled = online && !busy && validationError == null,
            ) {
                Text(if (needsRetry) "Retry sharing" else if (usageShared) "Save and share profile" else "Save profile")
            }
            if (needsRetry) {
                TextButton(onContinueWithoutRetry, enabled = !busy) {
                    Text("Continue without retrying")
                }
            } else if (seenQuestions.isNotEmpty()) {
                TextButton(
                    onClick = {
                        editingQuestion = null
                        seenQuestions = emptySet()
                    },
                    enabled = !busy,
                ) { Text("Start over") }
            }
        }
    }
}

@Composable
private fun UpdatesEmailPanel(
    available: Boolean,
    usageShared: Boolean,
    online: Boolean,
    email: String,
    onEmailChange: (String) -> Unit,
    consent: Boolean,
    onConsentChange: (Boolean) -> Unit,
    sharedProfile: FixedOnboardingProfile?,
    includeProfile: Boolean,
    onIncludeProfileChange: (Boolean) -> Unit,
    busy: Boolean,
    error: String?,
    status: String?,
    needsRetry: Boolean,
    onOpenPrivacy: () -> Unit,
    onSkip: () -> Unit,
    onSubscribe: () -> Unit,
) {
    val canSubscribe = available && usageShared
    val emailValid = campaignValidEmail(email)
    val showEmailError = email.isNotBlank() && !emailValid
    Panel {
        Text(
            "Product updates email",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        when {
            !available -> Text(
                "Email updates aren’t available on this Nod server.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            !usageShared -> Text(
                "Turn on Share usage data above before signing up for email updates.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    "Optional. Nod doesn’t require an account. Leave your email only if you want updates about Nod and other n8n products.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { if (it.length <= campaignEmailMaxChars) onEmailChange(it) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    label = { Text("Email address (optional)") },
                    isError = showEmailError,
                    supportingText = if (showEmailError) {
                        { Text("Enter a valid email address.") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = MaterialTheme.shapes.medium,
                )
                ConsentCheckboxRow(
                    checked = consent,
                    enabled = !busy,
                    onCheckedChange = onConsentChange,
                    label = campaignUpdatesEmailConsentText,
                )
                TextButton(onOpenPrivacy) { Text("Privacy policy") }
                AnimatedVisibility(
                    visible = sharedProfile != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    ConsentCheckboxRow(
                        checked = includeProfile,
                        enabled = !busy,
                        onCheckedChange = onIncludeProfileChange,
                        label = "Also link my saved profile answers to this email.",
                    )
                }
                Text(
                    "Unsubscribe via the link in every email. Unlink your email from usage data at $campaignUnlinkEmail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (busy) WorkLoading()
                WorkError(error)
                status?.let { CampaignStatusText(it) }
                WorkActions {
                    Button(
                        onClick = onSubscribe,
                        enabled = online && canSubscribe && !busy && emailValid && consent,
                    ) {
                        Text(if (needsRetry) "Try again" else "Subscribe")
                    }
                    if (needsRetry || email.isNotBlank()) {
                        TextButton(onSkip, enabled = !busy) {
                            Text(if (needsRetry) "Continue without subscribing" else "Clear")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SurveysCampaignPanel(
    session: CampaignSession,
    openWeb: () -> Unit,
    online: Boolean,
    surveyInput: String,
    onSurveyInputChange: (String) -> Unit,
    busy: Boolean,
    error: String?,
    status: String?,
    onMarkSeen: () -> Unit,
) {
    val analytics = session.analytics
    val keyValid = campaignValidSurveyKey(surveyInput)
    val showKeyError = surveyInput.isNotBlank() && !keyValid
    Panel {
        Text(
            "Surveys",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "No external survey or tracking SDK runs on Android. Only your paired Nod server is contacted.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val availability = when {
            analytics == null -> "Surveys aren’t enabled on this Nod server."
            !analytics.enabled -> "Turn on Share usage data to check survey eligibility."
            !analytics.surveys -> "Surveys become available after $campaignSurveyActiveDays active days with usage data on."
            else -> "Eligible for surveys on your Nod server."
        }
        Text(availability, style = MaterialTheme.typography.bodyMedium)
        if (analytics?.enabled == true && analytics.surveys && session.settings?.usageData == true) {
            Text("Nod web matches and displays questionnaires through PostHog. Opening it uses your browser session and may share usage data. Your Android pairing token stays here.",
                style = MaterialTheme.typography.bodySmall)
            FilledTonalButton(openWeb, enabled = online && !busy) { Text("Allow and open Nod web") }
        }
        val seen = analytics?.seenSurveys.orEmpty()
        if (seen.isNotEmpty()) {
            Text(
                "Seen surveys · ${seen.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            seen.forEach { id ->
                Text(id, style = NodMono)
            }
        }
        OutlinedTextField(
            value = surveyInput,
            onValueChange = onSurveyInputChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            singleLine = true,
            label = { Text("Survey ID") },
            supportingText = {
                Text(
                    if (showKeyError) {
                        "Use a UUID, optionally followed by _number."
                    } else {
                        "Record a survey as seen on your server only when you choose."
                    },
                )
            },
            isError = showKeyError,
            textStyle = NodMono,
            shape = MaterialTheme.shapes.medium,
        )
        if (busy) WorkLoading()
        WorkError(error)
        status?.let { CampaignStatusText(it) }
        FilledTonalButton(
            onClick = onMarkSeen,
            enabled = online && !busy && keyValid && analytics?.enabled == true && analytics.surveys && session.settings?.usageData == true,
        ) {
            Text(if (busy) "Saving…" else "Mark survey as seen")
        }
    }
}

@Composable
private fun CommunityLinksPanel(linkError: String?, onOpenLink: (String) -> Unit) {
    Panel {
        Text(
            "Community & legal",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        val links = listOf(
            Triple("Discord", "Chat with the Nod team and community", campaignDiscordUrl),
            Triple("Forum", "Share ideas and help shape Nod", campaignForumUrl),
            Triple("Terms of Use", "Read the Nod Terms of Use", campaignTermsUrl),
            Triple("Privacy Policy", "How n8n handles data", campaignPrivacyUrl),
        )
        links.forEachIndexed { index, (title, detail, url) ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            Surface(
                onClick = { onOpenLink(url) },
                shape = groupShape(index, links.size),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        when (index) {
                            0 -> NodIcons.Chat
                            1 -> NodIcons.Globe
                            2 -> Icons.Default.Info
                            else -> Icons.Default.Lock
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        linkError?.let { CampaignErrorText(it) }
    }
}

@Composable
private fun SingleChoiceChips(
    options: List<CampaignOption>,
    selectedId: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val selected = option.id == selectedId
            val leadIcon: (@Composable () -> Unit)? = if (selected) {
                { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
            } else null
            FilterChip(
                selected = selected,
                onClick = { onSelect(option.id) },
                label = { Text(option.label) },
                enabled = enabled,
                leadingIcon = leadIcon,
                shape = if (selected) RoundedCornerShape(24.dp) else RoundedCornerShape(8.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

@Composable
private fun MultiChoiceChips(
    options: List<CampaignOption>,
    selectedIds: List<String>,
    enabled: Boolean,
    onToggle: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val selected = option.id in selectedIds
            val leadIcon: (@Composable () -> Unit)? = if (selected) {
                { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
            } else null
            FilterChip(
                selected = selected,
                onClick = { onToggle(option.id) },
                label = { Text(option.label) },
                enabled = enabled,
                leadingIcon = leadIcon,
                shape = if (selected) RoundedCornerShape(24.dp) else RoundedCornerShape(8.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

@Composable
private fun OtherChoiceField(
    label: String,
    value: String,
    open: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    if (!open) {
        OutlinedButton(onOpen, enabled = enabled) {
            Icon(Icons.Outlined.Create, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label)
        }
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            supportingText = { Text("${value.length} / $campaignProfileTextChars") },
            trailingIcon = {
                IconButton(onClear, enabled = enabled) {
                    Icon(Icons.Default.Close, contentDescription = "Clear $label")
                }
            },
            shape = MaterialTheme.shapes.medium,
        )
    }
}

@Composable
private fun ConsentCheckboxRow(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CampaignStatusText(text: String) {
    Text(
        text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.tertiary,
    )
}

@Composable
private fun CampaignErrorText(text: String) {
    Text(
        text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

private fun campaignErrorMessage(error: Exception): String? = when {
    error is IllegalArgumentException -> error.message
    error is HttpFailure && error.code == 401 -> error.explanation()
    error is HttpFailure && error.code == 403 -> error.message ?: "Turn on Share usage data before continuing."
    error is HttpFailure -> error.serverMessage() ?: error.explanation()
    else -> null
}

private fun openCampaignUrl(context: Context, raw: String): Boolean {
    val safe = campaignSafeHttpsUrl(raw) ?: return false
    val uri = Uri.parse(safe)
    return runCatching {
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }.isSuccess || runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}
