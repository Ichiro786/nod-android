# Phase 0 · Foundation · 0.3.0 (3)

## Delivered

- Chat, Tasks, Activity and Trust share the four-icon frosted navigation pill. The selected item widens and the Tasks icon carries the pending-action badge. Tasks contains Today, All and Scheduled. Today keeps work that is running, queued or awaiting a nod alongside tasks updated on the phone’s current calendar day. All retains access to older tasks.
- The existing activity feed, task detail, schedule list, last run and **+** shortcut to a Chat draft are available through the new navigation. Trust has Memory, Vault and Rules segments plus working links to Activity and Settings.
- The pink schemes use the concept’s maroon, Nod pink and teal status roles. Geist and widened Roboto Flex remain the UI faces. Geist Mono covers compact task and activity metadata and the server token field. The variable font and its OFL license come from the [Google Fonts distribution](https://github.com/google/fonts/tree/main/ofl/geistmono).
- Welcome has separate QR-first and manual-server entry points. Google Code Scanner requests the `barcode_ui` module and accepts QR codes only. A valid QR starts the session check immediately. Pasted links fill the form for review. Invalid addresses, rejected tokens and connection failures have separate messages. The scanner reports module unavailability, and paste and manual entry remain available. [Google Code Scanner setup](https://developers.google.com/ml-kit/vision/barcode-scanning/code-scanner)
- Settings mirrors Nod’s General, Notifications, Models, Voice & audio, Memory, Skills, Computer use, and Privacy & data sections. Theme, AMOLED, Material You, server URL change and disconnect work. The other rows give their phase or computer-only status without acting as controls.
- Package identity, signing configuration, encrypted Keystore pairing, main chat and the conservative approval decision logic carry forward from 0.2.0.

## Concept fidelity checklist

| Concept pages | Phase 0 treatment |
| --- | --- |
| 01–03 · App structure, style and avatar | Four-route frosted icon pill, wide selection, attention dot, light/dark pink and teal roles, mono metadata, rounded tokens, existing six poses and working-step pill. AMOLED and Android 12+ wallpaper color still work. |
| 04 · Welcome | Layered Material shapes, living pink mark, widened headline, three benefit rows and two working entry actions. |
| 05 · Pairing | Rounded back bar, dark QR viewfinder entry and manual fallback. Google Play services supplies the live camera. The concept’s Wi-Fi discovery and two-step progress are deferred. |
| 06 · Model setup | Models settings preview. Interactive model setup arrives in Phase 1. |
| 07–08 · Light and dark chat | Living header, four-icon pill and shared palette and type. Morning brief, suggested replies and composer additions arrive in Phase 2. |
| 09 · Approval | Existing working approval, decline and question flows in the shared theme. Expanded card layout and action labels arrive in Phase 2. |
| 10 · Spending check-in | Computer-only notice for payment and private-entry prompts. |
| 11 · Tasks | Today, All and Scheduled connected segments, shaped task rows and status colors. Search and expanded task controls arrive in Phase 3. |
| 12 · Task detail | Read-only status, teal wavy progress, checklist and updated time. Live browser preview and task actions are outside this phase. |
| 13 · Scheduled | Read-only schedules and last results under Tasks. The existing **+** opens a Chat draft. Schedule editor and speed dial arrive in Phase 3. |
| 14 · Activity | Recent server steps, pulse icons and Geist Mono timestamps. Spend ring, filters and export arrive in Phase 3. |
| 15 · Trust / Memory | Memory segment, concept headline and sunny accent. Real notes and editing arrive in Phase 5. |
| 16 · Trust / Vault | Teal privacy panel and planned-status copy. Vault metadata arrives in Phase 5. Secret entry and reveal stay on the computer. |
| 17 · Apps and channels | Labeled Settings row. Interactive app and channel setup arrives in Phase 4. |
| 18 · Settings | Frosted back header, server status and grouped settings cards. Working appearance controls and server pairing actions. |

## Server contracts

Checked against the read-only Nod `nod-v0.10.16` checkout at `b90b9561ba98358f7d8e383f96bc23a18cb8a501`. Phase 0 uses the existing API surface.

| Request | Server source and contract |
| --- | --- |
| HTTPS Bearer authentication | `src/server/network.ts:11–34`, `src/server/access.ts:43–68,95–127,150–162`. Public Host must match. Nod returns 403 for a disallowed Host and 401 for failed authentication. |
| `GET /api/session` | `src/server/account.ts:138–159,197–200`. Pairing and URL changes require a JSON response with `user` and `settings` objects before saving. The `nodpair://v1` envelope is parsed locally. |
| `GET /api/state` | `src/server/app.ts:564–661`, `src/shared/contracts.ts:269–297`. Main chat snapshot includes messages, pending choices, turns, verification and live activity. |
| `GET /api/events` | `src/server/app.ts:1223–1243,1264–1298`. SSE JSON frames carry refresh, activity, delta and trace. Activity uses the current and recently observed steps. |
| `GET /api/messages?before=…&beforeId=…&threadId=…` | `src/server/app.ts:722–748`. Cursor-based chat history. |
| `POST /api/messages` | `src/server/audio-messages.ts:22–43`, `src/server/app.ts:1116–1143`, `src/server/thread.ts:995–1026,1058–1068,1100`. Chat sends `text`, `attachmentIds`, `clientMessageId`, `threadId` and `chatClearedAt`. Replies add `replyToMessageId` and may include `approvalAnswer` or `questionAnswer`. The approval ID and boolean decision use the existing allowlist and stable retry ID. |
| `POST /api/interactions/:id/select` | `src/server/app.ts:819–839`. Pure open selections send the strict `{optionIds}` payload. |
| `POST /api/thread/stop` | `src/server/app.ts:1211–1222`. Empty object stops main chat. |
| `GET /api/tasks` | `src/server/tasks.ts:253–271,1063–1064`, `src/shared/contracts.ts:304–335`. List includes closed tasks, with ISO update times and optional checklist fields. Detail in Android uses the existing list fields. |
| `GET /api/schedules` and `GET /api/schedule-runs?limit=100` | `src/server/schedules.ts:120–127,827–829,869–879,1058–1065,1658–1659,1708`, `src/shared/contracts.ts:355–410`. Schedules return an array and run history wraps its list in `runs`. |

## Deferred and computer-only

- QR LAN discovery and a live preview embedded in the app are outside the HTTPS server pairing flow. The model step and onboarding progress can be added when model setup lands in Phase 1.
- Phase 1 covers providers, model selection and phone model setup. Claude plan sign-in requires Nod’s desktop runtime.
- Phase 2 covers the morning brief, composer attachments and microphone, full approval presentation and richer chat. Approval receipt motion follows the expanded card work.
- Phase 3 covers task search and management, schedule editing and run controls, plus the Activity statement, spend, filters and export. Phase 4 covers Apps, Channels and Artifacts.
- Phase 5 covers Memory, Skills, Rules and read-only Vault status. Phase 6 covers notification and quiet-hour preferences, region and time display, voice, privacy and expanded onboarding. Nod currently provides no mobile push API.
- Payments and CVV, saved sign-in approvals, ambiguous approvals and Vault secret management stay on the computer. Computer-use permissions, local files and remove-all-data require desktop adapters. Browser handoff is a separate Phase 7 decision.

## Verification and signing

- Local JUnit ran all 19 protocol and state tests using the bundled Kotlin compiler and the app’s `Home` state. This includes the three new tests for field validation, session failure categories and Today around a time-zone boundary. AAPT2 compiled the app resources.
- `./gradlew testDebugUnitTest assembleDebug` stopped while downloading the pinned Gradle 9.6.0 distribution. The sandbox blocked the download and automatic approval review rejected the retry because the approval request failed. SDK 37.2 and Build Tools 36.0.0 are also absent locally. Compose compilation, the DataStore appearance test, packaging, minified signing and live device behavior remain for CI and phone verification.
- CI uses `NOD_KEYSTORE_BASE64`, `NOD_KEYSTORE_PASSWORD`, `NOD_KEY_ALIAS` and `NOD_KEY_PASSWORD` for signed release builds. The first upgrade from a differently signed debug build can require reinstalling and pairing again. Use the existing release key for an in-place upgrade.

## Phone checklist

1. Install the signed upgrade over 0.2.0 and verify that pairing and appearance settings persist.
2. Use both Welcome entry points. Scan a valid QR and observe the connection start. Try invalid QR content, a non-QR barcode, scanner cancellation and an Android device with the scanner module missing. Rotate while the scanner is open and check the result after returning. Test the paste and manual paths.
3. Submit an HTTP or malformed URL, a malformed token, a rejected token, a forbidden Host, an unreachable endpoint and a redirect. Verify field highlights, automatic scrolling to errors and a working retry. Change server URL successfully after a rejected change, force-stop and reopen, then try disconnecting.
4. Switch through all four tabs, using the pill, top menu and Trust’s Activity link. Check pending badge color and TalkBack labels. Confirm Today includes an older needs-your-nod item and All still shows historical tasks. Check task checklist, refresh, Scheduled last runs and the `Schedule ` draft.
5. Check Activity and Trust in light, dark, AMOLED and Material You on Android 12+. Verify Tasks and Trust selections, Settings scroll and theme sheet, touched areas at larger font size, and the frosted fallback below Android 12.
6. Exercise Chat streaming, reconnect, history, reply and retry, six avatar poses, normal approvals and choices. Check that payment, saved sign-in, vault and ambiguous prompts expose no phone approval action.
