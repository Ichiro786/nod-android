# Android compatibility with Nod 0.11.2

The reference is n8n-io/nod tag nod-v0.11.2 (7b3dfd3). Checks below use source-derived fixtures. No production response captures or phone verdict are implied.

## Android 0.12.0 (18) · current status

This section supersedes the historical milestone notes below. See the [recording audit](AUDIT-0.12.md), [route and field inventory](HOST-0.11.2.md), [card matrix](CARDS.md), [verification record](PR-0.12.md) and [device checklist](DEVICE-0.12.md).

### What changed

- Shared pink, dynamic and AMOLED surfaces use ambient color. The floating status combines connection, activity and Stop with details on tap. The transcript masks scrolling edges and measures the composer. Navigation yields to the keyboard. Android motion scale and an avatar preference control avatar motion. Haze falls back to tint where platform blur is unavailable.
- Wider grouped replies, a formatted quote accent, code labels and copy actions, anchored icon menu, grouped emoji search, reaction overlay with rollback and reactor inspection replace the recorded treatments. Known failure prefixes and failed turns give safe guidance. Normal conversation text is still user and model content.
- The app coalesces 16 ms network batches, samples live Markdown at 32 ms and reveals short bursts on display frames. Complete paragraphs can keep their composition. No frame-rate guarantee follows from these constants.
- Vault metadata requires biometrics. Settings and the drawer present local identity, connection state and richer navigation. The drawer uses local previews, times and pins. Task rows show step counts where available. The default artifact page stays in memory for this pairing. Images have bounded thumbnails and a protected full-screen zoom view. Apps can use allowlisted host raster icons with bundled art or initials as fallback. Browser zoom and pan are local. The host input union supports taps, wheel and keyboard events.
- Recent eligible rows and outgoing messages use pairing-bound Keystore encryption. Up to 40 source rows per recent chat are considered, with a 16,000-character cap per cached message. Hidden rows, known failures, pending payment turns, handoffs, choices, approvals and presentations are filtered. Chat files themselves are not persisted. Work summaries remain encrypted. The in-memory bitmap cache is capped at 16 MiB per API instance.

The release and test APKs compiled locally. The 284 JVM tests passed. Five Compose checks ran in an isolated Robolectric copy. Static [simulated previews](../README.md#screenshots) use synthetic data. Physical screenshots and the device verdict remain outstanding.

### Remaining gates and gaps

| Area | Exact limitation and next evidence needed |
| --- | --- |
| Source, recording and visual reference | Only the 47.89-second MP4 was supplied for this run. All decoded frames were processed for differences. Visual review sampled the timeline. The two PDFs and OpenBot Native source or comparable device captures are unavailable. Concept dimensions, direct comparison and visual review of every individual frame and unrecorded state remain open. The baseline Kotlin inventory was automated with focused source review, without manual line-by-line sign-off for every file. |
| Host and fixtures | Tag 7b3dfd3 was examined read-only. The field index traces 494 constructor members including an Android guard across 108 shapes. It does not prove all optionality, URL encodings, hand-built JSON, conditional response variants or model account parsing. No authenticated v0.11.2 deployment, test accounts or sanitized real payload set was provided. SSE reconnect, around/search, reaction and approval races, upload limits, bot delegation, tasks, schedules, memory, trust, feedback, channels, phone offers, speech, spreadsheet conflicts and all other live routes still need captures. There is no real fixture per defect or full UI regression coverage. |
| Chrome, accessibility and performance | The shared kit reaches the shell, menus and many surfaces. Some secondary dialogs, selection, attachment menu and editors retain stock controls. Full hero transitions, gesture-driven detents, predictive popout exit and every reduced-motion path are incomplete. No attached phone or accelerated emulator is available for physical insets, blur, haptic, IME, TalkBack, 48dp target, font scaling, contrast, screenshot, cold start, power or 90/120 Hz frame checks. The checklist specifies tests. |
| Chat | The excerpt formatter handles common inline syntax and elides long text. Nested Markdown, complex tables and partial spans need more coverage. The stream splitter still scans the source string. A done event closes a stream before a delayed snapshot can arrive. The pinned SSE route supplies no resumable event ID. Reconnection refreshes the snapshot. Full lossless mid-token resume and absence of a visual gap are unproven. Stop lives in the header, not the input action. Only one attachment is selected at once. Voice uses recorded messages and local read-aloud, without a live call transport. |
| Offline and security | Only established chats queue safe plain text offline. Commands, code-like text, files and voice require connectivity. Retry is explicit, preserves the message ID and rechecks eligibility. Never assume an uncertain write failed. There is a window before the async local save completes. Process death during save, low storage, encryption failures, large histories, expired uploads and server conflicts need fault injection. No persistent unsent voice/file bytes. Changing pairing clears drafts. The filters protect known protocol errors, not arbitrary text typed by users or returned by a model. No exhaustive log or crash audit on a device. |
| Screens and cached content | The shared treatment is broader than the screen-specific changes. Drawer swipe actions, durable pins and unread state, profile photos, fully editable bot avatars, complete rail conversions and a bespoke redesign of every bot, schedule, spend chart, skill, channel, voice, notification, pairing and setup screen remain unfinished client work. Those surfaces retain earlier controls and need a separate implementation and device pass. Authoritative cold caches for all account, catalog, detail, activity, trust and settings pages are absent. Protected data and actions require live verification. |
| Apps and models | Most authentication, callback, provider, pricing, favourite, team and MCP paths reuse prior implementations. Account tool availability, OAuth return, cancellation and remote revocation require live provider accounts. Direct provider and channel setup need a paired host. External SVG and arbitrary remote logo URLs are not loaded. Host v0.11.2 lacks a complete unconnected provider catalog, per-bot MCP grants and an independent fast-mode flag. Lightning uses the lowest supported effort. |
| Approvals, browser and vault | Host authorization constrains edits and multi-select. No generic form schema, arbitrary cross-bot forwarding or editable approval answer. Unknown and sensitive requests stay on the computer. Vault secret reveal, CVV and unsupported imports remain computer-only. New keep-out rules need the computer. Browser-disabled diagnosis for every bot, remote pinch, drag, clipboard and live login capture are incomplete or unsupported. Test the exact handoff and Chrome permissions on the deployed machine. See CARDS.md for rendering limits. |
| Files, notifications and identity | Save a copy remains the general file export. Direct sharing for every artifact and complex workbook editing are unfinished. No Firebase project configuration, authenticated sender, registration route or device binding was available. Data wakes schedule an authenticated refresh. Polling has no delivery guarantee. The host has no per-phone owner-token revoke operation or confirmed installed-version property on the health response. About shows the target. Disconnect clears local credentials. Rotate compromised owner tokens on the server. |
| Delivery and deployment | GitHub CLI authentication returned HTTP 401 and Git HTTPS could not obtain a username. No connected GitHub write tool was available. Push, PR, GitHub CI, merge, signed artifact, release checksum, Actions URL and on-device upgrade remain blocked until write access and the existing workflow are available. Keep signing secrets in custody. GCP upgrade, re-pair, named tunnel, Cloudflare Access policy, Firebase registration and encrypted Drive key backup need owner infrastructure access. Browser-based Access challenges are unsupported. |

## Historical milestones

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

## Phase 7 · Android 0.11.5 (17)

- Reviewed the 18-page concept and host tag 7b3dfd3. The app keeps the floating header, avatar poses, drawer and predictive navigation. This pass adjusts chat grouping, the composer, reply and reaction gestures, reasoning selection and shared segments. Main Tasks includes delegated work. Show in chat uses the host question, finish or starting message and its owning chat. A browser request still requires the exact live handoff.
- A phone can defer model setup without completing account onboarding. Back leaves model sign-in resumable. App sign-in can pause locally. Explicit cancellation still contacts the host. Verify OAuth return, account switching, revocation and browser input with live accounts.
- The host message contract has no individual edit/delete API, edited timestamp or read receipt. Sent reports delivery to the host. Clear chat requires confirmation and leaves earlier messages searchable. Reaction history, pins, unread markers, chat cache and the outbox are local session state. Process death can lose unsent messages. No automatic external link previews are fetched because the contract has no trusted preview metadata and fetching would disclose browsing activity.
- Phone-only actions and limitations from phases 1–5 and [card limits](CARDS.md) still apply. The host does not provide a general form or per-bot MCP permission API. Payment entry, unsupported approvals and secret reveal stay on the computer. Browser control supports taps, scrolling and keyboard input. Remote clipboard transfer and dragging page elements remain outside the viewer.
- Device verdict pending. No attached phone or emulator was available for screenshots, physical install-over, TalkBack, large fonts, reduced motion, gesture feel, keyboard resizing or predictive back. Recheck these in light, dark and AMOLED themes. Test two rapid sends, a dropped stream, a waiting card, task jumps, voice, sheets and biometric cancellation after pairing. No pixel match or live host sign-off is claimed.
