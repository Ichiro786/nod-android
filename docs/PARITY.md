# Android 0.19.7 (35) against Nod 0.11.4

Checked GitHub `releases/latest` and [the tag](https://github.com/n8n-io/nod/releases/tag/nod-v0.11.4) on 2026-12-30: `06ac45b156f514ab4f60ff5d8f19924de22c90ce`. This is a source and fixture audit, not a claim about a particular paired server. The [180-method register](HOST-ROUTES.md) is separate from the feature counts below. A supported operation does not imply all optional fields, policy cases or device paths work.

## Current grade: 20 Done / 6 Shallow / 1 Missing

Use the 27-surface [daily audit](PERFECT-AUDIT.md), not the historical principal-path count. Shallow: proactivity, compatible bridge, calls, background continuation, message search and localisation. Missing: measured baseline profile. At least 11 host gaps remain, including Google owner sign-in, draft-only transcription/native live transport and the three restrictions below the extension list. The route register counts 177 Done and 3 host-owned, not 180 complete features.

PR A (2027-01-02) verifies both analytics gates before sharing an origin, remembers declined sites and supports account opt-in. Proactive work shares one settings state across Settings, Notifications and Inbox. Digest center → Prepared merges loaded links, main and bot search results and an advertised queue. Search pages local matches and can load older history, with retry and offline cache fallback. These are not exhaustive server indexes. PR B (host queue and feedback enforcement) and PR C (push provisioning and sender) are separate.

## Principal paths (historical inventory, not grades)

Done = principal client path exists. Shallow = partial. Missing = not implemented on Android, including deliberate exclusions. Host-blocked = no matching owner API. Tests named below are evidence for the implemented part, not live-device sign-off.

| Surface | Status | Evidence or remaining gap |
|---|---|---|
| Pair, reconnect, unpair | Done | `Connection`, `PairLinkTest`, `ReopenTest` |
| Offline queue, encrypted snapshots | Done | `NodRepository`, `OutboxTest`, `OfflineSendTest` |
| Chat and SSE | Done | `NodRepository`, `ConversationTest`, `VoiceParityTest`: web event variants, planning, pending questions, speaker, caption and transcript. Display redactions win. |
| Terminal states, stalled run recovery, model preflight | Done | `LivenessTest`, `RunLifecycleTest`, `ModelsTest` |
| Retry, switch model, safe details | Done | `HttpFailureTest`, `FailureCardTest` |
| Reply dots through first content, avatar orbit and sheet | Done | `BrowserAgentTest`, `AgentShots`, `NodLogoTest`, `AvatarShots` |
| Search, pins, reactions | Done | `messages/search`, `ReactionsTest`, `ReactionFlowTest`, `HomeShots` |
| Reply and quote | Done | `ConversationTest`, `ChatScreen`: select a range in loaded text. Enforce 4,000 UTF-16 units and reject stale targets. |
| Queue, steer, stop | Done | `NodRepository`, `ConversationTest`: immediate steer vs held follow-up, recovery, stop by chat or all. Interrupted or newly gated work requires review. |
| Sent edit, delete or native regeneration | Host-blocked | Need revision-checked PATCH/DELETE `messages/:id` and POST `turns/:id/regenerate`. Retry is not editing |
| Approval and presentation cards | Done | [Card targets](CARDS.md), `AnswerSafetyTest`: native destinations, receipt states, closed/expired choices. No blanket authorization of redacted actions. |
| Tasks and delegation | Done | `TaskDetailTest`, `TaskRoutingTest`, `TeamTest`: event groups, helper run IDs, commands, output state, rename and suggestions. |
| Artifacts and versions | Done | `LibraryRepository`, `ArtifactTest` |
| Models, effort, routing and pricing | Done | `ModelsRepository`, `ModelsTest` |
| Voice in and out | Done | `VoiceParityTest`, `VoiceScreen`: local preparation, locale-aware preview, PCM WAV, captions, transcript and reply modes. |
| Photos, video, files, camera, multiselect, previews, uploads | Done | `MediaPickerTest`, `PickerThemeShots`, `UploadTrayTest`. Check provider permissions and retry on phone |
| Spend, ledger, activity export | Done | `WorkWireTest`, `ActivityScreen`, `Spending`: daily and work splits, budget, fees, ledger details and CSV by session/date. Unknown prices stay unknown. |
| Apps, channels, settings | Done | `LibraryWireTest`, `CompanionWireTest`: channel status and setup, account paths, preferences and paired raster icons. OAuth callbacks stay in the browser. |
| Per-bot MCP grants | Host-blocked | Need GET/PUT `bots/:id/grants` with service IDs and revision |
| Memory search, review, edit, archive, delete, import/export | Done | `MemoryScreen`, `TrustRepository`, `TrustWireTest`, `SecondaryShots` |
| Thread-private memory | Host-blocked | `memory` has no thread isolation. Need scoped reads and writes plus host retrieval isolation. Bot work notes are not thread privacy |
| Vault login and card CRUD, reveal, copy, expiry and age hints | Done | `VaultCards`, `VaultCardsTest`, `SecondaryShots`. Secure sheet, strong biometric reveal, 30 s window, stop invalidation. Clipboard cleanup is best effort |
| Agent login requests and payment checks | Done | `HandoffTest`, `VaultPaymentTest`: login takeover, secure payment review, fresh request/details, biometrics, one-shot code entry and uncertain outcomes. No automatic purchase. |
| Desktop, Chrome and local file access | Done | `ComputerSheet`, `LocalFilesSheet`, `ComputerAccessTest`, `LocalFilesTest` |
| Create file or desktop keep-out | Host-blocked | Add POST `local-files/keep-out` with path and `computer-use/keep-out` with bundle, currently tool-only |
| Routines, schedule runs and check-ins | Done | `InboxTest`, `WorkTest`, `CompanionWireTest`: digest and prepared links, recurring account watches, run history, delivery and schedule ideas. |
| Proactive issue list and snooze | Host-blocked | `prepared/:id` only. Need GET `proactive` and POST `prepared/:id/feedback` with action and optional until |
| Quiet hours and local alerts | Done | `PhoneAlerts`, `AlertOptions`, `PhoneAlertsTest` |
| Remote push | Host-blocked | Need authenticated device register/revoke and a sender. Data-only wake should trigger authenticated refresh |
| Browser watch, timeline, chat card | Done | `browser`, `browser/screen`, `AgentShots`, `BrowserAgentTest` |
| Offered takeover and hand back | Done | `browser-handoff`, `HandoffTest`. Secure viewer, tap, scroll, keyboard, back/reload and done |
| Forced takeover, pause/resume, cursor and origin guarantees | Host-blocked | [Gated contract and fixture](BROWSER.md). Asking in chat is not authority |
| Feedback drafts, diagnostics, traces, sleep notice | Done | `FeedbackDraftTest`, `HostDiagnosticsTest`, `ConversationTest`: review, send/retry, diagnostic and trace summaries, mark sleep notice seen. |
| Onboarding campaigns, surveys and link telemetry | Done | `OnboardingCampaignsTest`, `HostDiagnosticsTest`: optional profile, welcome, suggestions, email consent, eligibility and seen IDs. Matched questionnaires open in Nod web by consent. No background click reporting. |
| Conversation reset and restart context | Done | `ConversationTest`: gated reset or forget, and restart only on the current recovery turn. Separate from Clear chat. |

### Required host extensions (not in Nod 0.11.4)

Android 0.19.7 includes clients, disabled controls and synthetic tests, **not** server implementations. Except for the separate [browser handshake](BROWSER.md), advertise the exact string in `GET /api/state` → `configuration.androidCapabilities` (array of strings). Example: `{"configuration":{"androidCapabilities":["bot-grants-v1"]}}`. No inference from server version, untrusted chat content or probing. Require bearer authentication, current owner and thread, UUIDs for resource identities, and nonnegative integer revisions. Paths below are relative to `/api/`. Mutations require an explicit `{"ok":true}` response. Reject stale revisions with 409 and unauthorized requests with 403, never partially apply a write. `HostExtensionsTest` exercises missing, stale and enabled cases. See `HostTools` in Settings and revision controls in message details.

1. **`message-revisions-v1`**: include `revision` with stored messages. PATCH `messages/:id` with `{expectedRevision,text}`, DELETE with `{expectedRevision}`, POST `turns/:turnId/regenerate` with `{expectedRevision}` referring to the displayed assistant message. Authorize original role and chat. Do not replay tools, purchases or approvals implicitly.
2. **`bot-grants-v1`**: GET `bots/:id/grants` → `{botId,revision,services,available}`. Both lists contain service IDs. PUT `{expectedRevision,services}` replaces this bot’s grants only. Enforce at MCP invocation, not just in UI.
3. **`thread-memory-v1`**: GET `memory?scope=thread&threadId=:id` → `{scope:"thread",threadId,revision,notes:[string]}`. PATCH `memory` with the same scope, thread and replacement notes plus `expectedRevision`. Isolate storage, retrieval, indexing, export and deletion. No global fallback.
4. **`file-exclusions-v1`** and **`desktop-exclusions-v1`** are independent. POST `local-files/keep-out` with `{path}` (absolute path) or `computer-use/keep-out` with `{bundle}` (bundle identifier). Host must canonicalize paths, enforce exclusions before access and reflect them in subsequent reads. Existing DELETE support is not an advertisement.
5. **`proactive-v1`**: GET `proactive` → `{issues:[{id,title,actions:["dismiss","snooze"]}]}`. POST `prepared/:id/feedback` with `{action:"dismiss"}` or `{action:"snooze",until:"2027-01-02T12:00:00Z"}`. Only expose `useful` and `not_useful` if explicitly included in that issue’s `actions`, sent as `action` without `until`. Enforce offered actions and future UTC deadlines in subsequent delivery.
6. **`push-refresh-v1`**: POST `devices` with `{deviceId,provider:"fcm",token,wake:"refresh"}` (upsert token), DELETE `devices/:deviceId` with `{}`. Require explicit enrollment, a Firebase-configured build and authenticated sender. Send only FCM data `{wake:"refresh",deviceId}`. No notification payload, destinations or actions. Revoke old bindings and expire abandoned ones. The phone matches the local pairing generation and performs authenticated refresh under local notification rules. A local disconnect cannot prove remote deletion while offline.
7. **`browser-control-v1`**: see [browser contract](BROWSER.md) for the current-browser advertisement, forced takeover request, pause/resume, frame metadata, cursor, origin and input preconditions.

The count is by principal client path, not a percentage of device behavior or a guarantee that every external service will accept a request. The stock host does not expose a native questionnaire feed, raw arguments for withheld approvals, or Claude plan sign-in off desktop. Android uses the consented web questionnaire and preserves these security boundaries. [Fixture screenshots](screens/pr20-parity.webp) show opt-in controls and the unextended-host state.

### PR #20 device verdict: pending

- Install over 0.15.0. Pair and drop connectivity mid-reply. Check two sends, delegated tasks, first token, terminal failure and Stop. No running-count pill, no duplicate dots. Toggle message details.
- In light, dark and AMOLED check all nine poses, idle corner, wind-up, orbit and coast. Swipe Activity / Browser / Work and cancel predictive back mid-gesture. Check reduced motion, large type, TalkBack and frame time on 120 Hz hardware.
- Check denied/partial media permission, camera cancellation, mixed upload failure and retry. Try voice cancel, long press, reactions and swipe reply with IME visible.
- Watch a page, switch tabs, test hidden and stale frames. Check ownership before input, hand back, expire a handoff and try a stale action. No real purchase required.
- With dummy credentials check failed biometrics, backgrounding during reveal, timeout, screen capture protection and clipboard replacement. Verify memory export and quiet hours on a paired host.

Motion diff from `9f0460f`: the count pill and its scroll shortcut were removed. The avatar's angle animation and separate dot loops were replaced by a continuous pose clock and shared dots. The sheet uses its own morph and predictive back. Composer, drawer, reply, reactions, navigation pill and popout were not replaced. Fixture frames cannot prove smoothness.

## Historical baseline through Android 0.14.1

The following notes describe earlier builds. The matrix above supersedes older restrictions on vault reveal, card entry and local file rules.


The reference is n8n-io/nod tag nod-v0.11.4. Phases 0 to 7 below were checked at nod-v0.11.2 (7b3dfd3), and the section on 0.11.4 lists what changed since. New fields are optional in the client, so a v0.11.2 server still works. Checks below use source-derived fixtures. No production response captures or phone verdict are implied.

## Phase 0 · Protocol changes

Compared with nod-v0.10.16 (b90b956), direct get/post/put/patch/delete registrations under src/server grew from 171 to 180. No removals. This count excludes route objects and audit-log prefixes. The added methods are

- GET and PATCH /api/chrome-browser, POST on its connect, disconnect and stop paths and POST and DELETE on allow-host
- PUT /api/artifacts/:id and PUT /api/models/connections/:id/pricing

Both releases have phone-offer, bot deletion, browser handoff, vault and payment routes. Existing GETs alone miss the following changes.

- src/shared/contracts.ts and src/server/app.ts distinguish delegated speakers from chat ownership. The old client lost attribution, mentions, task delegation, the first-answer offer trigger and event revision. Schedule needsInstruction was already handled.
- src/server/audio-messages.ts accepts structured mentions. Plain text cannot reliably address a bot.
- src/server/thread.ts only exposes a live handoff on a waiting question with a browser and no superseding turn. Activity may trail completion. Android now filters late activity and deltas against the snapshot and retains the server's explicit handoff message and payment request IDs.
- src/server/card-interactions.ts stores option IDs, multiplicity and status. Only open choices are actionable. The client sends optionIds to select and uses questionAnswer for custom answers. Presentation data alone never authorizes an action.

## External verification

- A live GCP upgrade, re-pair and smoke test require access to the deployed instance and phone. The local tag is a read-only reference.
- Firebase registration, a sender and device binding are needed for remote alerts. JobScheduler is best effort.
- A named tunnel, Cloudflare Access compatible with native bearer requests and token rotation require deployment and owner coordination. A token grants full owner access.
- Encrypted Drive signing backup and a physical install-over test remain owner checks. Keep the existing application ID and CI signing identity.

## Phase 1 · Providers and connectors

- The connected model list, account labels, selection, supported efforts and pricing come from GET /api/models. Only the add-provider catalog uses the 42 definitions in src/shared/models.ts. Server models.ts service.view does not export unconnected providers. Matching mask assets and notices come from public/logos and web/components/models.tsx.
- Model favourites are local to the phone. The lightning control selects the lowest advertised reasoning effort. The strict modelSelectionInput schema has no fast-mode flag. Compatible endpoints support the four-rate pricingInput, explicit free option and reset.
- ChatGPT and OpenRouter sign-in attempts are Keystore-encrypted for ten minutes. The pasted callback is intentionally memory-only. models.ts begin and complete reject Claude plan sign-in outside desktop Claude Code. Anthropic keys and workspaces remain available.
- MCP grants per bot have no host route or editable bot field. OAuth return, provider-side revocation and account switching still need live account verification.

## Phase 2 · Browser and computer

- The chat action requires an active turn and its exact handoffMessageId. The secure viewer decodes the big-endian image stream, ignores zero nudges, bounds dimensions and bytes, acknowledges each frame, and forwards taps, wheel scroll, keys, masked HTTPS text, Back and Reload. Closing the view cancels the stream. Hand back resumes the turn. A separate biometric action sends only turnId if the server offers a login save.
- See src/server/app.ts browser-handoff handlers, src/server/thread.ts activeHandoffSql and src/shared/browser-handoff.ts. Live input latency and credential capture need a paired browser. The host rechecks turn identity but provides no origin precondition for text input. Verify the displayed site before typing. Dragging page elements and remote clipboard transfer are unavailable in this client.

## Phase 3 · Cards and vault

- [Card contracts and fixtures](CARDS.md) document the presentation union and interaction routes. No general password or arbitrary form schema exists. Use the explicit vault action from the attachment menu or Trust. Assistant content cannot prefill credentials.
- Strong biometrics gate direct writes to vault and vault/import. Import accepts the strict JSON object with a logins array containing label, origin, username and password per item. Only full HTTPS origins are accepted. Use the computer for password manager CSV, authenticator keys, card entry, or secret reveal. Metadata and activity stay separate from write forms.
- src/server/payments.ts accepts only a security code for submission. Android reads status and pending details, never submits a code. Completion is on the computer. Account, biometric cancellation and backgrounding require a device check.

The computer settings panel uses src/server/computer-use.ts and chrome-browser.ts. After granting a Mac permission or installing the Chrome extension, refresh status. Only removal is exposed for existing app keep-out rules. Create new exclusions through Nod. Local file rules are a separate permission system.

The host omits action identifiers and can replace approval titles. Complete recipient and body previews are required for supported mail and Slack operations. Outlook uses the shared mail projection and still needs a live fixture. Missing targets, calendar changes, deletion, unknown apps and sensitive requests stay on the computer. See src/server/action-presentation.ts and app.ts.

## Phase 4 · Teams

- Main-chat picks pin botId, name and UTF-16 offset in the strict messageInput schema. src/server/thread.ts resolves typed names with src/shared/bot-mentions.ts. Per-bot chats do not include these pins. An assistant’s valid pass presentation can be sent once to the named bot. There is no arbitrary cross-chat forwarding route. Remove bot uses DELETE /api/bots/:id after confirmation.
- Phone offers use the host's advertised channels and POST /api/phone-offer. Shared notes follow src/web/components/meet-nods.tsx. Work notes and files remain bot-specific.

## Phase 5 · Alerts

Activity shows a chat-scoped inbox of pending decisions and delivered schedule messages. The list is built from synchronized messages and runs. Nod has no independent inbox or FCM device-registration route.

The optional Android Firebase configuration is app/google-services.json for io.github.ichiro786.nodandroid. Keep it out of git. The service treats a data-only wake as an instruction to schedule an authenticated refresh. It ignores all supplied destinations, text and approval data. Use data-only delivery, since Firebase notification payloads may display directly. There is no sender or relay configured, so scheduled checks are the default. Device binding, delivery, wake latency and quiet hours need an end-to-end test with the registered project.

## Phase 6 · Speech and artifacts

- Read aloud uses a local Android voice for an explicitly selected message, waiting question or live reply. Backgrounding stops playback. Voice messages send the recording, caption and selected mentions through the host audio route. The host has no live call transport.
- The grid editor saves a new artifact revision. It requires the complete latest file up to 1 MiB. CSV and TSV preserve untouched bytes. Simple single-sheet XLSX supports ordinary string and numeric cells. Formula, protected, merged and complex workbooks are read-only or require saving a copy to avoid rewriting unsupported data. Preview limits bound inflated bytes, rows, columns and cell counts.
- The system document picker handles uploads and exports. Chat media uses bounded downloads with playback progress. Large files need Save a copy. Upload status is indeterminate because a content provider may not report a length.

## Android 0.12.0 (18)

- `/schedule-runs` is fetched when `/schedules` or a schedule turn in the snapshot changes, when a screen asks, and after a failure. `/tasks` is still fetched on every refresh, because a bot's delegated task can start needing you without a turn in this chat.
- Reactions are held back while a question is open, since the host turns a reaction into a reply and that reply would answer it.
- Message edit and delete are absent from the menu because the host has no route for them. A failed send can be retried, edited and sent again, or discarded, since it exists only on the phone.
- Screens are checked with rendered phone-width images from fixtures (`app/src/test/.../screens`). No device or emulator was available. See `docs/screens`.

## Android 0.13.0 (19)

Checked against the v0.11.4 source and fixtures. Not tried against a live server.

- The host sends no terminal event for a run, only `refresh`. The phone reads `/state` again on a growing interval while a run is live and settles on the turn’s own status. A run with no progress for its limit is shown as timed out, with Retry, Switch model and Stop. Stop calls `/thread/stop` and settles here even when the host can’t be told.
- A failed reply is recognised by its `streamId` prefix, not by its prose. The raw text sits behind Details with tokens and keys removed. Model health is learned from those failures and from replies that worked.
- Model spend is `/trust` `month.spentUsd` against `limit.monthlyUsd`. Without a `month` the screen says spend is unavailable. Costs per task come from `/usage/work`, which covers the last 30 days. A plan connection reports no price, and the screen says so.
- The live view appears only when `/browser` names a browser whose title matches the task’s own request, because the host doesn’t say which task owns it.
- Edit on an approval sends the owner’s wording as a reply. The host treats that as a no to the draft plus a new instruction, then asks again. Nothing is sent by the edit itself.
- Payments stay status only. The host gives the amount, the card and the site, with no line items. It accepts only a security code, which this app never asks for or sends.
- Messages written while the computer is away wait on the phone and go out in order on reconnect. One written for a chat that was cleared since asks first. A bot’s messages go out when its chat is next opened.
- After a tunnel address changes, pairing to the new address keeps those messages if it is the same thread.
- The host advertises nothing on the local network, so “Found on this Wi-Fi” from the concept can’t be built. Tasks can be stopped but not paused, because there is no pause route.

## Nod 0.11.2 to 0.11.4

Compared from source, with no live host. The server adds and removes no routes between the tags.

| Host change | Android |
| --- | --- |
| Approvals carry `reason` and `trustCheck` | The card says why Nod asked. It never changes which approvals can be answered here |
| Tasks carry `cancelReason` | A stopped task shows the reason when it has no result |
| Schedule runs carry `delivery` and `modelFailed` | Run history says where the result went and marks a model failure |
| `month.proactiveUsd` replaces `backgroundUsd` and `outside`. `preparation` adds `exhausted` | The split shows only when the server sends the new figure, because the old one counted differently |
| Account setting `toolOutputRetentionDays` (0, 7, 30, 90) | Settings row with a confirmation, since shortening deletes at once. Hidden when the server doesn’t report it |
| Presentation `schedule-run` adds `acted` | Warning to check outside Nod before running again |
| Vault activity reasons `check_failed`, `answer_rejected` | Worded in the vault activity list |
| Memory review on the web client | Review card for tentative notes. It uses `confirm`, which v0.11.2 already accepts |
| Model lists reload daily on the server, and the newest Opus becomes the Anthropic default | New models appear when Models loads. Reload models on a connection asks at once |
| Artifacts | No contract change for this client |

Unknown codes are ignored or shown without a reason. `analyticsId` is not read.

## Phase 7 · Android 0.11.5 (17)

- Reviewed the 18-page concept and host tag 7b3dfd3. The app keeps the floating header, avatar poses, drawer and predictive navigation. This pass adjusts chat grouping, the composer, reply and reaction gestures, reasoning selection and shared segments. Main Tasks includes delegated work. Show in chat uses the host question, finish or starting message and its owning chat. A browser request still requires the exact live handoff.
- A phone can defer model setup without completing account onboarding. Back leaves model sign-in resumable. App sign-in can pause locally. Explicit cancellation still contacts the host. Verify OAuth return, account switching, revocation and browser input with live accounts.
- The host message contract has no individual edit/delete API, edited timestamp or read receipt. Sent reports delivery to the host. Clear chat requires confirmation and leaves earlier messages searchable. Message pins and unread markers are local session state. Messages the host hasn’t confirmed are kept on the phone, encrypted with the pairing key, and sent again under the same id. The last timeline of each chat and the drawer’s pinned and recent chats are kept on the phone, encrypted with the pairing key, and cleared on unpair. No automatic external link previews are fetched because the contract has no trusted preview metadata and fetching would disclose browsing activity.
- Phone-only actions and limitations from phases 1–5 and [card limits](CARDS.md) still apply. The host does not provide a general form or per-bot MCP permission API. Payment entry, unsupported approvals and secret reveal stay on the computer. Browser control supports taps, scrolling and keyboard input. Remote clipboard transfer and dragging page elements remain outside the viewer.
- Device verdict pending. No attached phone or emulator was available for screenshots, physical install-over, TalkBack, large fonts, reduced motion, gesture feel, keyboard resizing or predictive back. Recheck these in light, dark and AMOLED themes. Test two rapid sends, a dropped stream, a waiting card, task jumps, voice, sheets and biometric cancellation after pairing. No pixel match or live host sign-off is claimed.

### Retry on host v0.11.4

The host deduplicates saved `clientMessageId` values. Context recovery is not turn regeneration. Retry, safe stalled restart and model-switch resend therefore create a new host request. Host history and other devices can show both requests. This phone stores an encrypted, pairing-specific mapping of attempt IDs to the original bubble key and renders only the newest attempt in the chat. Discarding a failed resend reveals the original. Only retries of unconfirmed deliveries reuse their transport ID.
