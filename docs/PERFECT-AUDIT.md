# Daily agent audit · Android 0.19.8 (36)

2027-01-02 · Reassessment of [PARITY](PARITY.md), not a live host, device or CI verdict. Evidence names are Kotlin file stems under `app/src/main` and `app/src/test`. **Done** means a client path, an error or refusal path and relevant test coverage exist. It does not mean this build passed. **Shallow** means partial coverage or functionality. **Missing** means absent on the client. **Host-blocked** means the paired protocol lacks the required operation. Checked boxes cover the stated scope only. All device behavior remains unverified.

## Surface checklist: 20 Done / 6 Shallow / 1 Missing

PR A adds two-gate analytics consent, account opt-in and per-site refusal memory (`HostDiagnosticsTest`), shared Proactive work controls, partial-write verification and honest queue/search limits. Grades stay conservative pending host and device proof.

| Check | Surface | Grade | Evidence and boundary |
|---|---|---|---|
| [x] | Chat, streaming, quote, queue, steer, stop and retry | Done | `ChatScreen`, `NodRepository`, `ConversationTest`, `FailureCardTest`, `OfflineSendTest`: held messages and failure cards instead of blind resend. Retry is not editing. |
| [x] | Links, reactions, media and upload tray | Done | `ChatLinksTest`, `ReactionFlowTest`, `MediaPickerTest`, `UploadTrayTest`: bounded links and pending/failed uploads. Check camera/provider permissions on device. |
| [x] | Approvals, asks and AGUI | Done, device unverified | `ApprovalReviewTest`, `AnswerSafetyTest`, `AskKindTest`, `PresentationSafetyTest`, [AGUI](AGUI.md): invalid and expired choices blocked. Plain reads and a short list of reversible edits can be answered from title and question alone. The host withholds their arguments, so the card says so and word rules cannot prove what a tool does. |
| [x] | Tasks and delegation | Done | `ListScreen`, `TaskDetailScreen`, `TaskDetailTest`, `TaskRoutingTest`: stale list guard, retry and offline snapshot. |
| [x] | Schedules, runs and routines | Done | `ListScreen`, `ScheduleScreen`, `WorkTest`, `ListSyncTest`: load/error/empty, revision-gated changes, failed run details. |
| [x] | Activity, spend, ledger and export | Done | `ActivityScreen`, `SpendingTest`, `WorkWireTest`: spend unavailable, retry failed reads, export disabled during verification. |
| [x] | Avatar Activity, Browser and Work tabs | Done, device unverified | `AgentSheet`, `AgentSheetMorphTest`, `AgentShots`: offline explanations, shared 50dp mark endpoint, guarded close, model health and picker on main chat. Back gesture and frame continuity still require filming. |
| [x] | Artifacts, search and versions | Done | `ArtifactsScreen`, `ArtifactTest`: retry loads, distinguish empty library from filtered misses, clear filters. |
| [x] | Memory review, archive, settings, import/export | Done | `MemoryScreen`, `TrustWireTest`, `SecondaryShots`: read failures, offline write guards, clear search and filters, failed imports/exports. Not thread-private. |
| [ ] | Proactivity | Shallow | `PreparedScreen`, `InboxTest`, `CompanionWireTest`: shared optimistic switch in Settings, Notifications and Inbox. Prepared searches main and bot history, limited to host matches and loaded links. Unlinked items and item-specific feedback require `proactive-v1` (`HostExtensionsTest`). The budget comes from `TrustView.preparation` only. Next-check times are item-specific, not a global forecast. |
| [x] | Quiet hours and local alerts | Done, device unverified | `PhoneAlerts`, `PhoneAlertsTest`, `CompanionWireTest`: quiet-hours patch and notification eligibility. Check permission denial and overnight boundaries on phone. |
| [x] | Apps, channels and account MCP | Done, device unverified | `AppsScreen`, `LibraryWireTest`, `CompanionWireTest`: catalog retry, filtered misses, sign-in resume, failed MCP setup. Browser authentication still needs a real account. |
| [x] | Browser watch and offered handoff | Done, device unverified | `AgentSheet`, `BrowserAgentTest`, `HandoffTest`: foreground polling, private frame suppression and verified handoff. Missing metadata is not authorization. |
| [x] | Vault, sign-in, payment review | Done, device unverified | `VaultCardsTest`, `VaultWriteTest`, `VaultPaymentTest`: stale or uncertain writes, biometric and one-shot review paths. Verify lock, clipboard expiry and screenshot protection. |
| [x] | Desktop and local file access | Done | `ComputerAccessTest`, `LocalFilesTest`: read existing limits and gate unsupported controls. |
| [x] | Chat models, effort, routing | Done | `ModelsRepository`, `ChatModels`, `ModelsTest`, `RunFailureTest`: failed load retry and last request health. Old timeouts stop reading as current failures. Health is inferred from chat replies, since the host reports no live model status. |
| [ ] | Gemini and compatible bridge | Shallow | `ModelProviders`, `ModelForm`, `ModelsTest`: Google provider and compatible endpoint validation. No authenticated Gemini bridge round trip proved. A chat provider is not a voice credential. |
| [x] | Rich notifications and inline reply | Done, device unverified | `AlertReplyReceiver`, `AlertNotificationTest`, `AlertTargetTest`: recheck target and unlock, report uncertainty without automatic resend. |
| [x] | Recorded voice and spoken replies | Done, device unverified | `VoiceScreen`, `VoiceParityTest`, `SpeechTextTest`: voice message and playback paths. The composer mic submits a recording, not a draft-only transcript. Check denied mic and absent voice. |
| [ ] | Call, route and transcription | Shallow | `CallStage`, `CallAudio`, `CallRoute`, `CallService`, `GeminiTranscribe`, `CallModelTest`, `CallServiceTest`: separate client voice path. The key is Gemini **transcription** into Nod chat with Android speech output. Direct Gemini Live is also available with a key and host-routed actions. Leaving the chat screen, rotating or switching chats ends the call and releases the mic. Test barge-in separately for each call mode. No verified physical audio, key-backed session, lock-screen or interruption verdict. Never infer a successful connection from elapsed time. |
| [x] | Profile and photo grid | Done, device unverified | `ProfileSheet`, `ProfilePreferencesTest`, `ProfileShots`: failed picker launch, photo update or name save reports recovery. |
| [x] | Pair, reconnect and offline send | Done | `Connection`, `PairLinkTest`, `ReopenTest`, `OutboxTest`: bad pair links, saved state and held send recovery. |
| [ ] | Background continuation | Shallow | `ReplyService`, `RunLifecycleTest`: owner-started transfers only. Service stops on denied promotion or timeout. OEM restrictions and process death not proved. |
| [ ] | Message search and jump | Shallow | `ChatPanel.SearchChat`, `NodRepository.search`: debounced query, reconnect/retry and paged matches from host plus loaded messages (`MessageSearchTest`). Offline coverage depends on cached chat history. No server search cursor or exhaustive device verdict. |
| [x] | Settings, appearance and navigation | Done | `SettingsScreen`, `SettingsModelTest`, `SettingsChromeTest`, `ThemeShots`: offline summary fallback and destination-level errors. Verify large type and contrast. |
| [ ] | Localisation | Shallow | `AgentSheet`, `WorkUi` and other Compose screens still have literal English copy. Full resource migration needs translation and layout QA. |
| [ ] | Baseline profile for new interactions | Missing | `StreamCostTest` is not a compiled baseline profile. No profile producer module, managed emulator or collection workflow exists. No attached device or KVM here. Collect scroll, settle and call-start traces on a device before packaging a measured profile. |

## Host-blocked checklist (at least 11)

These are not client toggles. See [host routes](HOST-ROUTES.md), [parity gaps](PARITY.md) and [card contracts](CARDS.md). Keep unsupported actions absent or explicitly unavailable.

- [ ] **Host-blocked: sent edit, delete and native regenerate.** Need revision-checked message mutations and a regenerate action. Do not implement as a second send.
- [ ] **Host-blocked: per-bot MCP grants.** Account connections do not provide versioned bot permissions. `AppsScreen` explains scope.
- [ ] **Host-blocked: thread-private memory.** Requires scoped retrieval and writes, not a client filter over shared notes.
- [ ] **Host-blocked: creating desktop/file keep-outs.** Existing restrictions are not an owner write API.
- [ ] **Host-blocked: proactive list and snooze.** A prepared item ID is not an index or a feedback endpoint with a wake time.
- [ ] **Host-blocked: remote push.** Requires authenticated device registration, revocation and sender. Local notifications are not remote delivery.
- [ ] **Host-blocked: forced browser takeover.** Request/pause only when advertised. Require the offered handoff and verified origin, never bypass private/payment policy.
- [ ] **Host-blocked: draft-only host transcription and native live-call transport.** Posting a voice message is not transcribe-only. Phone recognition or Google transcription plus host chat and playback is not a duplex host audio stream.

- [ ] **Host-blocked: Google owner sign-in.** App OAuth is not owner authentication.
- [ ] **Host-blocked: native questionnaire feed.** Consent opens web questionnaires.
- [ ] **Host-blocked: raw withheld approval arguments.** Do not infer missing details.
- [ ] **Host-blocked: Claude plan sign-in off desktop.** Use the supported desktop flow.

## Release checks still open

- [ ] **Avatar:** record ten cycles at 60fps, reopen mid-close, cancel and commit predictive back, rotate and resize. Check one mark only, 56→50dp monotonic close, final frame within 1px. `AgentShots` captures transitions, not a physical pixel verdict.
- [ ] **Dock:** 320/364dp, 640dp cap, landscape, split screen, gesture/three-button/hidden hint, IME, five lines, reply plus uploads, recording, stop and call. Track a list item's root Y through idle settle (0px drift). Check Tasks FAB, resting titles and error banner against both fades.
- [ ] **Model discovery:** swipe up on bar without invoking Home, long-press +, picker row, avatar → Activity and Settings. Verify paste/selection still work, bot guard, offline retry, haptic once and TalkBack action.
- [ ] **Calls:** no key, rejected key, no recognizer or voice, denied/revoked mic, network loss, mute, end twice, speaker/Bluetooth, focus loss, incoming call, background, lock, rotation and kill. Verify mic indicator stops, no phantom connection, no duplicate turn, no voice approval. Inspect logs, backup and diagnostics for credential exclusion using a dummy sentinel only.
- [ ] **Accessibility and performance:** TalkBack order, hidden nav absent from semantics, 48dp targets, 2× text, animations off, light/dark/AMOLED. Check 120Hz fling, settle and speaking frame times. Run unit, render and lint gates centrally before sign-off.
