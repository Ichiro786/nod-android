# Host source index for Android 0.12

Pinned at n8n-io/nod 7b3dfd32981f823ae57a878031615524ed57421e. Paths start under src/. This is a static discovery index, not evidence of live coverage.

## Route registrations

Includes the interpolated provider webhook and both GET/POST route objects. Mount conditions and authorization still apply.

- `POST /api/access` · server/access.ts L186
- `PATCH /api/account` · server/account.ts L253
- `POST /api/account/model-setup` · server/account.ts L229
- `POST /api/account/survey-seen` · server/account.ts L346
- `POST /api/account/welcome` · server/account.ts L356
- `GET /api/apps` · server/integrations.ts L2692
- `GET /api/apps/:id/icon` · server/integrations.ts L2809
- `POST /api/apps/:slug/accounts/:connectionId/disconnect` · server/integrations.ts L3043
- `POST /api/apps/:slug/connect` · server/integrations.ts L2845
- `GET /api/apps/callback` · server/integrations.ts L3042
- `GET /api/apps/catalog` · server/integrations.ts L2697
- `GET /api/apps/catalog/:slug/icon` · server/integrations.ts L2795
- `GET /api/apps/connect/:capability` · server/integration-browser-hosted.ts L147
- `POST /api/apps/connect/:capability` · server/integration-browser-hosted.ts L147
- `GET /api/apps/discovery/:id` · server/discovered-connections.ts L1918
- `POST /api/apps/discovery/:id/authorize` · server/discovered-connections.ts L2010
- `POST /api/apps/discovery/:id/complete` · server/discovered-connections.ts L2017
- `POST /api/apps/discovery/:id/instance` · server/discovered-connections.ts L2003
- `POST /api/apps/mcp` · server/discovered-connections.ts L1851
- `PATCH /api/apps/mcp/:service` · server/discovered-connections.ts L1832
- `POST /api/apps/setup-cancel` · server/integrations.ts L2837
- `POST /api/apps/setup-return` · server/integrations.ts L2822
- `POST /api/apps/setup-status` · server/integrations.ts L2698
- `GET /api/artifacts` · server/app.ts L1278
- `DELETE /api/artifacts/:id` · server/app.ts L1315
- `GET /api/artifacts/:id` · server/app.ts L1329
- `PUT /api/artifacts/:id` · server/app.ts L1308
- `GET /api/artifacts/:id/metadata` · server/app.ts L1321
- `GET /api/artifacts/:id/versions` · server/app.ts L1303
- `POST /api/bots` · server/bots.ts L385
- `DELETE /api/bots/:id` · server/bots.ts L414
- `PATCH /api/bots/:id` · server/bots.ts L404
- `GET /api/bots/:id/messages` · server/app.ts L708
- `GET /api/browser` · server/app.ts L1394
- `POST /api/browser-handoff` · server/app.ts L1592
- `POST /api/browser-handoff/done` · server/app.ts L1623
- `POST /api/browser-handoff/frame-ack` · server/app.ts L1579
- `POST /api/browser-handoff/navigate` · server/app.ts L1666
- `POST /api/browser-handoff/save-login` · server/app.ts L1641
- `GET /api/browser-handoff/stream` · server/app.ts L1452
- `GET /api/browser/screen` · server/app.ts L1451
- `GET /api/channel-settings` · server/channel-settings.ts L705
- `DELETE /api/channel-settings/:provider` · server/channel-settings.ts L750
- `PUT /api/channel-settings/:provider` · server/channel-settings.ts L739
- `POST /api/channel-settings/:provider/reconnect` · server/channel-settings.ts L706
- `POST /api/channel-settings/telegram/pairing` · server/channel-settings.ts L744
- `DELETE /api/channel-settings/whatsapp/pairing` · server/channel-settings.ts L734
- `GET /api/channel-settings/whatsapp/pairing` · server/channel-settings.ts L711
- `POST /api/channel-settings/whatsapp/pairing` · server/channel-settings.ts L719
- `POST /api/channel-settings/whatsapp/phone` · server/channel-settings.ts L747
- `GET /api/channels` · server/channels.ts L2215
- `GET /api/chrome-browser` · server/chrome-browser.ts L651
- `PATCH /api/chrome-browser` · server/chrome-browser.ts L653
- `DELETE /api/chrome-browser/allow-host` · server/chrome-browser.ts L767
- `POST /api/chrome-browser/allow-host` · server/chrome-browser.ts L727
- `POST /api/chrome-browser/connect` · server/chrome-browser.ts L692
- `POST /api/chrome-browser/disconnect` · server/chrome-browser.ts L710
- `POST /api/chrome-browser/stop` · server/chrome-browser.ts L719
- `GET /api/computer-use` · server/computer-use.ts L1043
- `PATCH /api/computer-use` · server/computer-use.ts L1044
- `DELETE /api/computer-use/keep-out` · server/computer-use.ts L1079
- `POST /api/computer-use/permission` · server/computer-use.ts L1063
- `GET /api/configuration` · server/app.ts L501
- `POST /api/conversation/reset` · server/app.ts L758
- `POST /api/conversation/restart-context` · server/app.ts L1066
- `GET /api/desktop/status` · server/app.ts L455
- `GET /api/events` · server/app.ts L1229
- `POST /api/feedback` · server/feedback.ts L384
- `GET /api/feedback/:id` · server/feedback.ts L413
- `POST /api/feedback/:id/retry` · server/feedback.ts L441
- `GET /api/feedback/context` · server/feedback.ts L150
- `GET /api/feedback/drafts/:id` · server/feedback.ts L392
- `POST /api/feedback/drafts/:id/send` · server/feedback.ts L404
- `POST /api/feedback/report` · server/feedback.ts L158
- `GET /api/health` · server/app.ts L450
- `POST /api/interactions/:id/dismiss` · server/app.ts L1016
- `POST /api/interactions/:id/select` · server/app.ts L776
- `POST /api/link-preview/opened` · server/link-previews.ts L6
- `DELETE /api/local-files/keep-out` · server/local-files.ts L862
- `GET /api/local-files/keep-out` · server/local-files.ts L858
- `GET /api/memory` · server/personal.ts L425
- `PATCH /api/memory` · server/personal.ts L435
- `POST /api/memory/added-skills` · server/personal.ts L493
- `DELETE /api/memory/added-skills/:name` · server/personal.ts L497
- `POST /api/memory/added-skills/:name/confirm` · server/personal.ts L494
- `GET /api/memory/added-skills/local` · server/personal.ts L488
- `POST /api/memory/added-skills/preview` · server/personal.ts L483
- `POST /api/memory/archive/forget` · server/personal.ts L456
- `POST /api/memory/archive/restore` · server/personal.ts L453
- `GET /api/memory/export` · server/personal.ts L426
- `POST /api/memory/import` · server/personal.ts L437
- `POST /api/memory/notes` · server/personal.ts L436
- `DELETE /api/memory/notes/:area/:slug` · server/personal.ts L447
- `PATCH /api/memory/notes/:area/:slug` · server/personal.ts L444
- `POST /api/memory/notes/:area/:slug/archive` · server/personal.ts L450
- `POST /api/memory/skill-archive/forget` · server/personal.ts L503
- `POST /api/memory/skill-archive/restore` · server/personal.ts L500
- `POST /api/memory/skills` · server/personal.ts L482
- `DELETE /api/memory/skills/:name` · server/personal.ts L509
- `PATCH /api/memory/skills/:name` · server/personal.ts L506
- `GET /api/memory/skills/:name/history` · server/personal.ts L460
- `POST /api/memory/skills/:name/restore` · server/personal.ts L475
- `GET /api/messages` · server/app.ts L679
- `POST /api/messages` · server/app.ts L1073
- `POST /api/messages/:id/dismiss` · server/app.ts L855
- `POST /api/messages/:id/pass` · server/app.ts L899
- `POST /api/messages/:id/reaction` · server/app.ts L742
- `GET /api/messages/around/:id` · server/app.ts L649
- `POST /api/messages/audio` · server/audio-messages.ts L89
- `GET /api/messages/search` · server/app.ts L606
- `GET /api/models` · server/models.ts L1948
- `GET /api/models/azure` · server/models.ts L1954
- `PUT /api/models/backups` · server/models.ts L1976
- `DELETE /api/models/connections/:id` · server/models.ts L1989
- `PUT /api/models/connections/:id/pricing` · server/models.ts L1996
- `POST /api/models/connections/:id/refresh` · server/models.ts L2004
- `POST /api/models/endpoints` · server/models.ts L1960
- `POST /api/models/keys` · server/models.ts L1949
- `POST /api/models/oauth` · server/models.ts L2011
- `DELETE /api/models/oauth/:attempt` · server/models.ts L2033
- `GET /api/models/oauth/callback` · server/models.ts L2054
- `POST /api/models/oauth/complete` · server/models.ts L2046
- `GET /api/models/oauth/status/:attempt` · server/models.ts L2021
- `PUT /api/models/routes` · server/models.ts L1981
- `PUT /api/models/selection` · server/models.ts L1972
- `POST /api/onboarding/profile` · server/onboarding-profile.ts L156
- `POST /api/onboarding/suggestions` · server/onboarding-suggestions.ts L1292
- `POST /api/onboarding/updates-email` · server/onboarding-profile.ts L182
- `GET /api/payment-requests/:id` · server/payments.ts L451
- `POST /api/payment-requests/:id` · server/payments.ts L466
- `GET /api/payment-requests/:id/status` · server/payments.ts L418
- `POST /api/phone-offer` · server/phone-offer.ts L189
- `GET /api/preferences` · server/triage.ts L82
- `PATCH /api/preferences` · server/triage.ts L83
- `GET /api/prepared/:id` · server/proactivity.ts L367
- `GET /api/privacy` · server/privacy.ts L29
- `GET /api/schedule-runs` · server/schedules.ts L1748
- `GET /api/schedules` · server/schedules.ts L1699
- `POST /api/schedules` · server/schedules.ts L1727
- `DELETE /api/schedules/:id` · server/schedules.ts L1745
- `PATCH /api/schedules/:id` · server/schedules.ts L1732
- `PUT /api/schedules/:id/model` · server/schedules.ts L1738
- `POST /api/schedules/:id/preview` · server/schedules.ts L1707
- `POST /api/schedules/:id/run` · server/schedules.ts L1700
- `POST /api/schedules/:id/runs/:turnId/stop` · server/schedules.ts L1703
- `GET /api/schedules/ideas` · server/schedule-ideas.ts L157
- `GET /api/session` · server/account.ts L201
- `POST /api/sleep-notice` · server/sleep-notice.ts L29
- `GET /api/speech` · server/speech-settings.ts L69
- `POST /api/speech/prepare` · server/speech-settings.ts L76
- `POST /api/speech/preview` · server/speech-settings.ts L104
- `POST /api/speech/voices/refresh` · server/speech-settings.ts L70
- `GET /api/state` · server/app.ts L604
- `GET /api/tasks` · server/tasks.ts L1234
- `GET /api/tasks/:id` · server/tasks.ts L1258
- `PATCH /api/tasks/:id` · server/tasks.ts L1235
- `GET /api/tasks/:id/commands` · server/tasks.ts L1290
- `PUT /api/tasks/:id/model` · server/tasks.ts L1249
- `GET /api/tasks/:id/schedule-draft` · server/tasks.ts L1317
- `POST /api/tasks/:id/stop` · server/tasks.ts L1307
- `POST /api/thread/stop` · server/app.ts L1169
- `GET /api/traces` · server/turn-traces.ts L53
- `GET /api/trust` · server/ledger.ts L1424
- `GET /api/trust/commands/:id` · server/ledger.ts L1452
- `GET /api/trust/entries` · server/ledger.ts L1425
- `GET /api/trust/entries/:id/steps` · server/ledger.ts L1440
- `GET /api/trust/export` · server/activity-log.ts L288
- `PUT /api/trust/limit` · server/ledger.ts L1462
- `GET /api/turns/:id/trace` · server/turn-traces.ts L54
- `POST /api/uploads` · server/app.ts L1266
- `POST /api/uploads/renew` · server/app.ts L1271
- `GET /api/usage/work` · server/ledger.ts L1463
- `GET /api/vault` · server/vault.ts L1135
- `POST /api/vault` · server/vault.ts L1139
- `DELETE /api/vault/:id` · server/vault.ts L1232
- `PATCH /api/vault/:id` · server/vault.ts L1147
- `POST /api/vault/:id/card-number` · server/vault.ts L1199
- `POST /api/vault/:id/details` · server/vault.ts L1159
- `GET /api/vault/:id/icon` · server/vault.ts L1215
- `POST /api/vault/:id/password` · server/vault.ts L1183
- `GET /api/vault/activity` · server/vault-access.ts L341
- `POST /api/vault/import` · server/vault.ts L1136
- `POST /api/webhooks/${providerId}` · server/integrations.ts L3064
- `GET /api/webhooks/:provider` · server/channels.ts L2242
- `POST /api/webhooks/:provider` · server/channels.ts L2242

## Serializable constructor inventory

Kotlin constructor fields below are grouped by the enclosing TypeScript declaration, schema or response object on the pinned tag. An AST pass compared keys within each object. The additional references cover inherited fields, conditional spreads, shorthand properties and cross-file projections. Source locations support review of key names only. They cannot prove the runtime type, optionality, authorization or presence in any particular response. Hand-built JSON and models outside these constructors need separate review. See [card evidence](CARDS.md).

SerialName maps last4Raw to last4 and timingLabel to when. Discovery paths combine alternative shapes. Message.kind is a client safety check. No action is inferred from it.

### Local state and navigation

- LibraryProtocol.kt L120 · AppSignIn · name, url, proposal, expiresAt, opened
- NodApp.kt L65 · Apps · proposal
- NodApp.kt L66 · Channel · provider
- ChatStorage.kt L23 · ChatStorage · bots, chats
- ChatStorage.kt L6 · SavedChat · botId, thread, cleared, rows, drafts
- NodApp.kt L59 · TaskDetail · id
- NodApp.kt L70 · TrustPage · segment
- WorkSummary.kt L5 · WorkSummary · botId, tasks, schedules, updated

### Attachment · ChatProtocol.kt L6

- shared/contracts.ts · Artifact · id L10, name L11, mimeType L12, size L13

### Suggestions · ChatProtocol.kt L9

- shared/onboarding.ts · TaskSuggestions · tasks L116, intro L115

### Suggestion · ChatProtocol.kt L10

- shared/onboarding.ts · SuggestedTask · title L106, request L111

### Bot · ChatProtocol.kt L12

- shared/bots.ts · Bot · id L32, name L33, job L34, instructions L35, status L39, model L37

### PhonePreferences · CompanionProtocol.kt L7

- shared/contracts.ts · Preferences · locale L432, timeZone L431, hourCycle L433, quietHoursEnabled L434, quietStart L435, quietEnd L436, proactivePaused L437, notificationRule L429

### OwnerSession · CompanionProtocol.kt L19

- shared/account.ts · SessionResponse · settings L26, capabilities L27

### OwnerSettings · CompanionProtocol.kt L20

- shared/account.ts · AccountSettings · theme L14, usageData L16, traces L17, onboardingCompleted L15

### OwnerCapabilities · CompanionProtocol.kt L21

- shared/account.ts · SessionResponse.capabilities · traces L30

### SpeechSettings · CompanionProtocol.kt L23

- server/speech-settings.ts · registerSpeechSettings.current · transcription L54, synthesis L57, speechVoice L59, speechReply L61, voices L58
- voicesError · server/speech-settings.ts L62

### SpeechVoice · CompanionProtocol.kt L33

- shared/speech.ts · SpeechVoice · id L2, name L3, engine L5, description L4

### PreparedWork · CompanionProtocol.kt L35

- shared/proactivity.ts · ProactiveIssue · title L94, draft L98, updatedAt L108, state L101, unknowns L99, sources L100

### PreparedSource · CompanionProtocol.kt L45

- shared/proactivity.ts · ProactiveIssue.sources · label L100, url L100

### FeedbackContext · CompanionProtocol.kt L47

- shared/feedback.ts · FeedbackContext · enabled L67, source L72, recipient L68, appVersion L69, appRelease L70, platform L74, development L71, appModified L73

### FeedbackReport · CompanionProtocol.kt L73

- shared/feedback.ts · FeedbackReport · id L84, content L85

### FeedbackReceipt · CompanionProtocol.kt L74

- shared/feedback.ts · FeedbackReceipt · status L111

### PrivacyNotice · CompanionProtocol.kt L108

- shared/privacy.ts · PrivacyNoticeResponse · content L2

### ComputerAccess · ComputerAccess.kt L7

- server/computer-use.ts · createComputerUse.status · available L1029, platform L1030, enabled L1031, keptOut L1032, permissions L1033

### Permissions · ComputerAccess.kt L15

- server/computer-use.ts · createComputerUse.status · accessibility L1034, screen L1035, ready L1036, sandboxed L1037

### ChromeAccess · ComputerAccess.kt L25

- server/chrome-browser.ts · createChromeBrowser.status · available L260, enabled L261, allowAllSites L262, chromeInstalled L263, connected L265, activeTab L268, bridgeError L270, allowedHosts L271, onceHosts L272

### Tab · ComputerAccess.kt L37

- host · server/chrome-browser.ts L292 via ../extension/chrome/background.js L209

### NodIntegration · LibraryProtocol.kt L9

- shared/contracts.ts · Connection · slug L229, name L230, status L233, connectionId L235, accountName L237, accountEmail L238, categories L232, description L243, canReconnect L225, reconnectRequired L227, canRename L226, disconnectPending L228, accessPaths L245, logoUrl L231

### IntegrationAccess · LibraryProtocol.kt L43

- kind · shared/contracts.ts L245

### AppSetup · LibraryProtocol.kt L91

- shared/contracts.ts · AppSetupStatus · completed L250, apps L251

### AppSetupLink · LibraryProtocol.kt L104

- shared/contracts.ts · AppSetupStatus.apps · hash L252, available L257, pairingConfirmed L256, error L258

### AppLaunch · LibraryProtocol.kt L109

- url · server/integrations.ts L1090
- attempt · server/integrations.ts L1091
- ok · server/discovered-connections.ts L797

### McpProposal · LibraryProtocol.kt L110

- id · server/discovered-connections.ts L460 and L1899–1916

### AppDisconnect · LibraryProtocol.kt L113

- ok · server/discovered-connections.ts L1431
- revocation · server/discovered-connections.ts L1432

### Discovery · LibraryProtocol.kt L133

- server/discovered-connections.ts · createDiscoveredConnections.registerRoutes · oauthError L1960, name L1951, paths L1975, setupUrl L1973, setupText L1974, callbackUrl L1963, authorizationUrl L1961, oauthStatus L1959, attempt L1962, credentialLabels L1954
- localAddress · server/discovered-connections.ts L1958
- needsAddress · server/discovered-connections.ts L1958

### DiscoveryPath · LibraryProtocol.kt L149

- server/app-access.ts · appAccessSchema · kind L70, auth L72, endpoint L71, clientIdRequired L75, scope L74
- command · server/app-access.ts L79
- env · server/app-access.ts L81

### ChannelSettings · LibraryProtocol.kt L155

- server/channel-settings.ts · createChannelSettings.status.result · ready L406, channels L407

### ChannelSummary · LibraryProtocol.kt L158

- shared/contracts.ts · ChannelSetupSummary · provider L460, enabled L461, managed L462, accountName L463, accountHandle L464, mode L465, connectionState L466, webhookStatus L467, webhookUrl L468, pairedUser L469, allowedUserId L471, pairingExpiresAt L472

### ChannelResult · LibraryProtocol.kt L184

- server/channel-settings.ts · createChannelSettings.restartPairing · channel L660, pairingUrl L661

### ChannelLink · LibraryProtocol.kt L186

- shared/contracts.ts · ChannelLinkStatus · state L443, pairingId L442, qr L451, expiresAt L452

### ArtifactPage · LibraryProtocol.kt L213

- server/artifacts.ts · createArtifactService.listArtifacts · artifacts L487, next L487

### ArtifactVersions · LibraryProtocol.kt L214

- server/app.ts · createApp · versions L1306

### ArtifactEntry · LibraryProtocol.kt L215

- id · shared/contracts.ts L24
- title · shared/contracts.ts L25
- type · shared/contracts.ts L26
- artifact · shared/contracts.ts L21
- createdAt · shared/contracts.ts L20
- version · shared/contracts.ts L19

### ArtifactVersion · LibraryProtocol.kt L219

- shared/contracts.ts · ArtifactVersion · version L19, createdAt L20, artifact L21

### ArtifactGroup · LibraryProtocol.kt L221

- shared/contracts.ts · Artifact.version · id L16, version L16

### ArtifactFile · LibraryProtocol.kt L223

- shared/contracts.ts · Artifact · id L10, name L11, mimeType L12, size L13, version L16

### Snapshot · Protocol.kt L77

- shared/contracts.ts · AppState · threadId L278, messages L286, turns L287, chatClearedAt L275, activity L288, verificationRequests L283, pendingAnswerChoiceMessageIds L282, hiddenMessageIds L281, bots L277, hasEarlierMessages L279, phoneOffer L289

### Verification · Protocol.kt L90

- shared/contracts.ts · VerificationRequest · turnId L97, botId L99, id L96, kind L98

### PhoneOffer · Protocol.kt L93

- shared/contracts.ts · PhoneOffer · channels L298, trigger L297, turnId L295, messageId L296

### Reaction · Protocol.kt L95

- shared/contracts.ts · Message.reactions · actor L50, reaction L50

### BotMention · Protocol.kt L96

- shared/contracts.ts · BotMention · botId L316, name L316, offset L316, displayOffset L316

### Turn · Protocol.kt L97

- shared/contracts.ts · Turn · id L102, status L104, botId L109, source L105, error L108, createdAt L106, handoffMessageId L103

### Page · Protocol.kt L105

- shared/contracts.ts · MessageHistoryPage · messages L301, hasMore L302

### ChoiceAnswer · Protocol.kt L106

- shared/contracts.ts · Message.choiceAnswer · choiceIds L56, text L56

### Work · Protocol.kt L107

- shared/contracts.ts · Message.work · kind L67, id L67, title L67

### Message · Protocol.kt L108

- shared/contracts.ts · Message · id L39, role L40, text L41, createdAt L45, turnId L44, streamId L48, displayText L42, replyToMessageId L51, botId L70, work L67, approval L63, answerChoices L54, answerChoicesPending L55, choiceAnswer L56, interaction L57, presentation L47, suggestions L53, attachments L46, reaction L49, passed L69, retryable L66, replyTo L52, speakerBotId L36, speakerName L37, reactions L50, mentions L38
- snippet · server/app.ts L646
- kind · Android guard only. Absent from shared/contracts.ts Message. Any non-null value forces unsupported content.

### Field · Protocol.kt L179

- shared/contracts.ts · MessageApproval.fields · label L81, value L81

### Approval · Protocol.kt L180

- shared/contracts.ts · MessageApproval · id L74, state L75, title L77, app L79, slug L80, fields L81, body L82, decline L78, cardQuestion L84, bodyCut L83, failure L76

### Interaction · Protocol.kt L227

- shared/contracts.ts · Message.interaction · id L58, status L59, selectedOptionIds L60

### Option · Protocol.kt L228

- id · shared/answer-choices.ts L13
- label · shared/answer-choices.ts L5
- description · shared/answer-choices.ts L6

### Choices · Protocol.kt L237

- shared/answer-choices.ts · answerChoicesSchema · options L12, multiple L16

### ActivitySummary · Protocol.kt L250

- shared/contracts.ts · Activity.recent · id L127, summary L127

### Step · Protocol.kt L251

- shared/contracts.ts · Activity · turnId L112, since L118, title L115, step L116, botId L114, background L124, taskId L113, runId L125, scheduleId L126, doing L119, tool L121, recent L127

### Event · Protocol.kt L278

- server/events.ts · DeltaEvent · type L5, threadId L8, turnId L9, streamId L12, botId L10, text L11, done L13
- items · server/events.ts L15

### Delegation · Protocol.kt L314

- shared/contracts.ts · Task.delegation · messageId L319, name L321

### Task · Protocol.kt L315

- shared/contracts.ts · Task · id L324, title L325, status L329, createdAt L336, updatedAt L337, now L327, result L328, doneWhen L326, question L330, steps L340, stepIndex L341, botId L345, model L344, scheduleModel L347, work L346, nextCheck L335, waitingFor L334, messageId L339, questionMessageId L331, finishMessageId L332, delegation L318, browserHandoff L333

### Schedule · Protocol.kt L337

- shared/contracts.ts · Schedule · id L372, title L373, enabled L379, nextRun L382, lastRun L383, botId L395, prompt L374, kind L375, cron L376, runAt L377, timeZone L378, revision L381, activeRun L384, monthlyUsd L393, runUsd L394, watch L391, model L392, needsInstruction L380

### Run · Protocol.kt L345

- shared/contracts.ts · ScheduleRun · scheduleId L404, status L410, createdAt L409, messagePreview L414, messageId L413, messageText L415, title L405, id L403, costUsd L418, error L411

### Runs · Protocol.kt L350

- shared/contracts.ts · ScheduleHistory · runs L421, nextCursor L422

### ReplyReference · Protocol.kt L352

- shared/contracts.ts · Message.replyTo · id L52, role L52, text L52, isQuote L52

### ScheduleDraft · Protocol.kt L353

- server/tasks.ts · createTasks.scheduleDraft · title L1226, prompt L1227, omittedSensitive L1228, hasAttachments L1229

### MemoryView · TrustProtocol.kt L18

- shared/memory.ts · MemoryView · saving L130, sensitive L131, notes L132, archive L133, skills L134, addedSkills L136, skillArchive L135
- imported · shared/memory.ts L147 and server/personal.ts L442

### MemoryNote · TrustProtocol.kt L31

- shared/memory.ts · MemoryNote · path L46, area L47, text L48, status L49, updated L50, expires L52, learnedFrom L53, sources L54

### MemorySource · TrustProtocol.kt L37

- shared/memory.ts · MemorySource · channel L38, at L37

### ArchivedNote · TrustProtocol.kt L38

- shared/memory.ts · MemoryArchived · path L60, area L61, text L62, archived L65, reason L63

### ImportedNote · TrustProtocol.kt L41

- area · server/memory.ts L46
- text · server/memory.ts L46

### ImportResult · TrustProtocol.kt L42

- shared/memory.ts · MemoryImported · added L140, existing L141, skipped L142

### LearnedSkill · TrustProtocol.kt L44

- shared/memory.ts · LearnedSkill · name L78, description L79, body L80, stale L87

### ArchivedSkill · TrustProtocol.kt L47

- shared/memory.ts · ArchivedLearnedSkill · name L92, description L93, body L94, archived L95

### SkillVersion · TrustProtocol.kt L50

- shared/memory.ts · LearnedSkillVersion · version L71, description L72, body L73, updated L74

### SkillHistory · TrustProtocol.kt L51

- shared/memory.ts · LearnedSkill · history L88

### AddedSkill · TrustProtocol.kt L52

- shared/memory.ts · AddedSkill · name L99, description L100, body L101, source L102, inUse L104, hash L105

### AddedSkillPreview · TrustProtocol.kt L56

- shared/memory.ts · AddedSkillPreview · name L109, description L110, body L111, source L112, hash L116, notes L114, warnings L115, leftOut L113, replaces L117

### ReplacedSkill · TrustProtocol.kt L61

- shared/memory.ts · AddedSkillPreview.replaces · description L117, body L117, source L117

### LocalSkill · TrustProtocol.kt L62

- shared/memory.ts · LocalSkill · path L121, name L122, added L123, problem L126

### TrustPreferences · TrustProtocol.kt L73

- shared/contracts.ts · Preferences · rules L430

### VaultStatus · TrustProtocol.kt L79

- shared/contracts.ts · VaultCardEntry · kind L139, id L140, label L141, brand L142, last4 L143
- unreadable · shared/contracts.ts L150
- origin · shared/contracts.ts L133

### VaultImportResult · VaultWrites.kt L37

- shared/contracts.ts · VaultImportResult · imported L218, existing L219, skipped L220

### PaymentDetails · VaultWrites.kt L38

- shared/contracts.ts · PaymentRequest · origin L475, amount L476, card L477

### TaskRecord · WorkProtocol.kt L11

- shared/contracts.ts · TaskDetail · task L350, events L351

### TaskEvent · WorkProtocol.kt L12

- shared/contracts.ts · TaskDetail.events · id L352, type L353, summary L354, site L355, createdAt L358

### TaskWait · WorkProtocol.kt L13

- shared/contracts.ts · TaskWait · who L313, via L314

### TaskCommands · WorkProtocol.kt L14

- server/tasks.ts · createTasks.registerRoutes · commands L1305

### WorkCommand · WorkProtocol.kt L15

- shared/contracts.ts · WorkspaceCommand · id L362, command L363, state L364, exitCode L365, output L366

### WorkUsage · WorkProtocol.kt L18

- shared/models.ts · WorkUsageResponse · tasks L152

### WorkCost · WorkProtocol.kt L19

- shared/models.ts · WorkUsage · agentUsd L133, otherUsd L134

### ActiveRun · WorkProtocol.kt L23

- shared/contracts.ts · Schedule.activeRun · turnId L386, status L387

### SchedulePreview · WorkProtocol.kt L24

- nextRun · server/schedules.ts L1715–1718

### ScheduleIdeas · WorkProtocol.kt L25

- server/schedule-ideas.ts · reply · ideas L14

### ScheduleIdea · WorkProtocol.kt L26

- server/schedule-ideas.ts · ScheduleIdea · title L9, when L9, app L9, sensitive L9

### LedgerCursor · WorkProtocol.kt L152

- at · shared/trust.ts L74
- id · shared/trust.ts L74

### TrustView · WorkProtocol.kt L153

- shared/trust.ts · TrustView · month L79, limit L93, taskUsd L94, preparation L95
- entries · shared/trust.ts L73
- next · shared/trust.ts L74

### SpendMonth · WorkProtocol.kt L157

- shared/trust.ts · TrustView.month · spentUsd L84, forecastUsd L85, planUsage L89, unpriced L88

### SpendLimit · WorkProtocol.kt L160

- shared/trust.ts · TrustView.limit · monthlyUsd L93, reached L93

### PreparationLimit · WorkProtocol.kt L161

- shared/trust.ts · TrustView.preparation · monthlyUsd L95, spentUsd L95

### LedgerPage · WorkProtocol.kt L162

- shared/trust.ts · TrustPage · entries L73, next L74

### LedgerEntry · WorkProtocol.kt L163

- shared/trust.ts · TrustEntry · id L59, at L61, title L62, source L63, costUsd L66, actions L69, error L65, pricing L68

### LedgerAction · WorkProtocol.kt L167

- shared/trust.ts · TrustAction · label L17, target L18, because L19

### LedgerReason · WorkProtocol.kt L168

- shared/trust.ts · TrustBecause · kind L11, text L11, whole L11

### LedgerCommand · WorkProtocol.kt L169

- command · shared/trust.ts L34 via shared/contracts.ts L361–370

### LedgerSteps · WorkProtocol.kt L170

- server/ledger.ts · createLedger.registerRoutes · steps L1450, total L1450

### LedgerStep · WorkProtocol.kt L171

- shared/trust.ts · TrustStep · at L26, kind L27, title L28, detail L29, because L30, costUsd L31, failed L33, command L34

### VaultPage · WorkProtocol.kt L175

- entries · shared/contracts.ts L207
- next · shared/contracts.ts L208

### VaultUse · WorkProtocol.kt L176

- shared/contracts.ts · VaultActivityEntry · id L185, at L186, action L187, origin L197, task L201, reason L202, itemKind L199, amount L200, because L203

### VaultAmount · WorkProtocol.kt L186

- shared/contracts.ts · VaultActivityEntry.amount · minor L200, currency L200

## Hand-parsed models

ModelProtocol.kt L90–136 reads JSON directly. The following locations in shared/models.ts cover the fields consumed by that parser.

| Android projection | Source and fields |
| --- | --- |
| ModelsSnapshot | ModelsResponse L320–330 includes connections, selection, selectionIssue, selectionChecking, routes, backups and light. The parser checks selectionIssue presence and omits the provider reason. |
| ModelConnection | ModelConnection L304–314 includes id, provider, method, label, status, models, managed and optional keyEnding. Missing ownership is treated as managed. |
| ModelChoice | ModelChoice L89–100 defines id, name, efforts, audio, textModelName and pricing. The host can also send variable pricing. The client cannot infer a zero price from a missing rate. |
| ModelSelection | ModelSelection L111–115 requires connectionId, modelId and effort. ModelEffort L51 enumerates the available values. Routes at L117–119 can use a selection or light. |
| Named workspace | ModelWorkspace L332–335 contains id and name. |

The service definitions for adding an account are a bundled host-derived list. A fresh GET /api/models supplies connected accounts and model options. The static mapping does not exercise credential exchanges, prices or tool access.
