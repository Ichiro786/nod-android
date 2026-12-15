# Phase 5 · Trust · 0.8.0 (8)

## Delivered

- **Memory** groups notes by area, filters the three active stages and the archive, and searches by text. Owners can add and edit notes and expiry dates, confirm learned notes, archive, restore, and permanently forget. Memory settings control saving and sensitive topics. Import accepts pasted text or a UTF-8 file with an on-phone preview. Export saves Nod’s Markdown through the Android document picker.
- **Skills** opens from Memory or Settings. Learned skills can be written, edited, forgotten, and restored from version history. Archived skills can be restored or forgotten. Added skills can be imported from SKILL.md text, a phone file, or a file listed by Nod. The app shows the server’s reviewed instructions, warnings, omissions and replacement before submitting the reviewed hash. Changed skills can be reviewed and confirmed. Existing URL-backed or file-backed skills can be checked for updates.
- **Rules** edits the server’s rules preference, including clearing it. The save uses only the `rules` field and enforces Nod’s 4,000-character limit. **Usage and limits** opens Phase 3 Activity, where spending limits can be managed.
- **Vault** displays login and card status and paginated activity. Credential management, revealing secrets, saved sign-in approval and payment approval are computer only. The pinned server’s list response includes saved usernames and card expiry. Android discards those fields and uses only display metadata. No vault write or reveal routes were added.

## Deferred and limits

- The Markdown import brings in active note text and areas, including from Nod’s own exports. The server import takes only area and text and creates confirmed notes. Stage, expiry metadata, source references, archives and skills are not restored from the Markdown export. Skills are imported from SKILL.md in the Skills screen. Import preview shows the first 20 parsed notes and the total.
- The web API has no Android-scoped vault metadata response. Restricting the HTTP response itself requires a server change. Vault status and activity are read-only as specified in the audit.
- The Memory and Rules editors use sheets or inline fields and a visible “Let go” action. The concept’s swipe-to-forget gesture is deferred in favor of an explicit sheet action and confirmation.
- Local Android unit tests and APK assembly were blocked by the pinned Gradle distribution download. The installed SDK reports 37.0 and the project requires 37.2. The sandbox denied network access and the escalation request failed. The Trust data layer compiled with the cached Kotlin compiler against a transport stub, and import, filtering, rule payload, vault title and skill payload smoke checks passed. Compose compilation, serialization tests and the phone checks below still require CI or a local Android build.

## Concept fidelity checklist

| Screen | Treatment |
| --- | --- |
| Memory (p. 15) | Floating icon pill and avatar header, stretched Trust headline, three-way segmented control, Sunny mark, pill search and grouped rounded note cards with edit icons. |
| Vault (p. 16) | Same shell, offline subtitle, teal Clover lock panel, rounded login and card rows, computer-only status chip and separate activity rows. |
| Rules | Shared Trust shell and segments with rounded cards, Geist editor and pill save action. |
| Skills | Living avatar header with back action, Trust selected in the bottom pill, stretched headline, three-way segments, pill search and rounded cards. |
| Sheets | Shared Nod rounded sheets and palette, protected window for private note and skill details, explicit review and confirmation actions. |
| Activity and Settings (pp. 14, 18) | Usage and limits opens the existing Activity screen. Settings groups Memory, Rules, Vault and Skills in tappable rounded rows. |
| Other screens (pp. 01–13, 17) | The existing theme, floating shell, pairing, avatar poses, chat and approvals are carried forward. |

## Verified API contracts

Source is Nod tag `nod-v0.10.16` at `b90b956`. Paths below are relative to Nod’s repository.

| Routes | Server source and payload |
| --- | --- |
| `GET /api/memory`, `PATCH /api/memory` | `src/server/personal.ts:406–435`, `src/server/memory.ts:57–61,511–561`. Memory view with notes, archive and skills. Patch sends `{saving}` or `{sensitive}`. |
| `POST /api/memory/notes`, `PATCH/DELETE /api/memory/notes/:area/:slug` | `src/server/personal.ts:421–448`, `src/server/memory.ts:44–56,317–335,422–453`. Creation sends `{area,text,expires?}`. Patch sends changed text or expiry and optional `confirm:true`. An explicit null clears expiry. Delete has an empty body. |
| `POST /api/memory/notes/:area/:slug/archive`, `POST /api/memory/archive/{restore,forget}` | `src/server/personal.ts:450–458`, `src/server/memory.ts:57,456–509`. Archive has an empty body. Restore and forget send `{path,archived}`. |
| `POST /api/memory/import`, `GET /api/memory/export` | `src/server/personal.ts:426–443`, `src/server/memory.ts:45–47,337–385`, `src/shared/memory-export.ts:10–26,44–94`. Import sends `{notes:[{area,text}]}`, returns counts. Export returns `text/markdown`. |
| `POST /api/memory/skills`, `PATCH/DELETE /api/memory/skills/:name` | `src/server/personal.ts:482,506–510`, `src/server/learned-skills.ts:53–62,479–569`, `src/server/memory-tree.ts:68–73`. Create sends title, description and body. Edit sends description and body. Delete has an empty body. |
| `GET /api/memory/skills/:name/history`, `POST /api/memory/skills/:name/restore`, `POST /api/memory/skill-archive/{restore,forget}` | `src/server/personal.ts:459–481,500–505`, `src/server/learned-skills.ts:57–59,427–462,571–609`. Restore version sends `{version}`. Archived actions send `{name,archived}`. |
| `GET /api/memory/added-skills/local`, `POST /api/memory/added-skills/preview`, `POST /api/memory/added-skills` | `src/server/personal.ts:483–493`, `src/server/added-skills.ts:86–95,571–621,670–675,849–899`. Preview accepts exactly one of text, path or name. Add sends that same source field plus the preview hash. |
| `POST /api/memory/added-skills/:name/confirm`, `DELETE /api/memory/added-skills/:name` | `src/server/personal.ts:494–499`, `src/server/added-skills.ts:97,515–525,902–923`. Confirm sends the current review hash. Delete has an empty body. |
| `GET/PATCH /api/preferences` | `src/server/triage.ts:14,81–88`, `src/server/preferences.ts:14,100–133`. Read rules from preferences. Patch only `{rules}`. |
| `GET /api/vault`, `GET /api/vault/activity` | `src/server/vault.ts:367–376,439–449,501–524,1135`, `src/server/vault-access.ts:267–323,341–351`, `src/shared/contracts.ts:126–147,181–205`. List renders login/card status. Activity uses the existing `at`/`id` cursor. |

## Phone test list

1. Upgrade over 0.7.0 with the same signing key. Check that pairing persists and the Trust pill opens Memory in System, Light, Dark, AMOLED and Material You.
2. Add notes in different areas, search case-insensitively, switch stages, confirm a tentative note, change its expiry, archive and restore it, and confirm permanent forgetting. Check both memory switches.
3. Preview and import pasted notes and a UTF-8 file. Export, inspect the Markdown, and re-import it. Confirm source quotes and archived entries are skipped and duplicates are counted.
4. Create and edit a learned skill, inspect history, restore an old version and test the archive. Import SKILL.md from paste, phone file and Nod-discovered file. Inspect warnings and replacement, test a stale preview, and confirm a changed added skill.
5. Edit, clear and reopen Rules. Try 4,001 characters. Open Usage and limits from Trust and confirm the Activity limit editor loads.
6. Review Vault in dark mode, with empty and populated vaults. Load older activity. Check that the screen never presents credentials, reveal actions, or add/edit controls. Verify payment, saved sign-in, vault and ambiguous Chat approvals still offer computer-only handling.
7. Check loading and retry with Memory unavailable or the server offline. Compare pp. 15–16 at narrow width and large text. Verify that IME, TalkBack and Android Back work on every new sheet.

# Phase 4 · Apps, channels and artifacts · 0.7.0 (7)

## Delivered

- **Apps and channels** opens from Settings and the Nod menu. The Apps catalog uses server data for bundled apps and Composio, with All and Connected views, search, category filtering, and account details. Account management supports additional accounts, reconnect, disconnect and retrying an incomplete disconnect.
- App sign-in uses a Custom Tab. Android checks the exact setup link with Nod when the screen is visible, handles completion and expiry, and can cancel an attempt. The paired session keeps the attempt in memory through activity recreation. Discovery opens from Nod’s chat links and from a pasted setup link. Manual MCP setup supports OAuth, bearer tokens, API keys and pre-registered OAuth client IDs, plus renaming.
- Telegram setup walks through BotFather, verifies the bot token with Nod, opens a time-limited pairing link and checks whether pairing succeeded. WhatsApp supports linked-device QR setup, QR restart, phone pairing after linking and a Cloud API form with callback registration instructions. Both channels support reconnect and disconnect. Environment-managed channels show server-managed status.
- **Artifacts** opens from Settings, the Nod menu and the Chat attachment picker. It supports paginated search, type filters, sorting, version selection, preview, saving a copy, and confirmed deletion of the entire version group. Attaching uses the selected version’s file ID and adds it to the active Chat or bot draft for review before sending.
- The application ID, release signing configuration, pairing token encryption, appearance modes and six avatar poses carry forward. Payment, saved sign-in, vault and ambiguous approvals remain computer-only under the existing Chat rules.

## Deferred and limits

- WhatsApp cannot scan a linking code displayed on the phone running WhatsApp. Use Nod on a computer or another screen for the first scan. The phone pairing link works after the device is linked. Cloud setup requires registering the callback and subscribing to messages in Meta. The app provides the callback and manual steps.
- App OAuth requires a reachable public Nod origin and compatible provider redirect registration. A changed quick-tunnel hostname can invalidate the callback. The server offers no paste-callback route for apps. Android retains the pending capability in memory through rotation. If Android kills the process, re-open the discovery link or check the accounts list and restart setup if needed.
- Inline artifact previews cover bounded text, raster images and PDF pages. Text previews are shortened, PDFs and raster previews are capped at 12 MiB, and animated images use a still frame. Office documents, SVG, audio/video and other unsupported formats can be saved and opened in an appropriate app. Native renderers for those formats are deferred.

## Concept fidelity checklist

Source comparison against concept pages 01–18 and the supplied phone screenshots. Device screenshots and live visual checks remain pending.

| Concept | Screen treatment |
| --- | --- |
| 01–03 | The four floating icon tabs, six avatar poses and active status pill carry forward. New surfaces reuse the pink and teal palettes, Geist, Geist Mono, stretched Roboto Flex, rounded cards and sheets. |
| 04–06 | Welcome, pairing and model setup keep the existing flows. |
| 07–08 | The light and dark Chat composer keeps its floating treatment. Its plus button opens phone files or Artifacts, and the selected version appears as a removable attachment chip. |
| 09–10 | Chat approval and spending safety stay governed by the existing allowlist and computer-only handling. |
| 11–14 | Tasks, Scheduled, Task detail and Activity use their existing chrome and controls. |
| 15–16 | Trust, Memory, Rules and Vault keep their existing treatment and safety boundaries. |
| 17 | Apps and channels uses the frosted back-and-title bar, an adaptive grid of rounded app tiles with expressive glyphs, teal connection states, and rounded rows for phone, Telegram and WhatsApp. All/Connected and category/search controls extend the concept. |
| 18 | The Settings Nod group links to Apps and channels and Artifacts through the existing grouped rows. |
| Channel setup | Telegram and WhatsApp detail use the living avatar header and icon pill. Setup uses Nod sheets, segmented choices, protected secret fields and round actions. |
| Artifacts | The library uses the living avatar header and icon pill, a stretched headline, segmented sorting, rounded file cards, and a rounded detail sheet with versions and preview. |

## Verified API contracts

Read-only Nod tag `nod-v0.10.16`, commit `b90b956`. The Android client uses the existing authenticated API transport.

| Routes | Server source and payload |
| --- | --- |
| `GET /api/apps`, `GET /api/apps/catalog` | `src/server/integrations.ts:2625–2630`. The catalog merges provider entries and bundled apps at 517–565. The connections route excludes saved browser sign-ins. |
| `POST /api/apps/:slug/connect` | `src/server/integrations.ts:2778–2864`. The request uses `returnTo: "window"`, optional `connectionId`, and `newAccount: true` when adding from a discovered template. Provider callbacks use `/api/apps/callback` at 2865–2975. |
| `POST /api/apps/setup-status`, `POST /api/apps/setup-cancel` | `src/server/integrations.ts:2631–2726,2770–2777`. Status gets `{hashes:[sha256(url)],pairingUrl:url}`, cancel gets `{hash}`. Discovery status records are selected by the setup link hash at `src/server/discovered-connections.ts:335–366`. |
| `POST /api/apps/:slug/accounts/:connectionId/disconnect` | `src/server/integrations.ts:2976–2988`. The path contains the account UUID. The request body is empty. |
| `POST /api/apps/mcp`, `PATCH /api/apps/mcp/:service` | `src/server/discovered-connections.ts:1764–1849`. Create takes `{name,endpoint,auth,clientIdRequired?}` and returns a proposal `{id,name}` at 453. Rename takes `{name}`. |
| `GET /api/apps/discovery/:id`, `POST .../instance`, `POST .../authorize`, `POST .../complete` | `src/server/discovered-connections.ts:1850–1948`. Instance takes `{instanceUrl,token?,returnTo}` at 507–515. Authorize takes `{clientId?,returnTo,restart?,restartAttempt?}` at 894–907. Credential completion takes `{accountName,token}` with string or declared environment settings at 796–815. |
| `GET /api/channel-settings`, `PUT /api/channel-settings/:provider`, `DELETE /api/channel-settings/:provider`, `POST .../:provider/reconnect` | `src/server/channel-settings.ts:374–422,705–710,739–753`. Telegram sends `{botToken}`. WhatsApp linked sends `{mode:"linked",policyConfirmed:true}`. Cloud sends `{accessToken,appSecret,phoneNumberId,allowedNumber,verifyToken,policyConfirmed:true,webhookUrl}`. Schemas at `src/providers/chat-sdk/settings.ts:12–50,141–200`. Meta calls `/api/webhooks/whatsapp`, with access rules at `src/server/access.ts:105–110`. |
| `POST /api/channel-settings/telegram/pairing`, `POST /api/channel-settings/whatsapp/phone`, `GET/POST /api/channel-settings/whatsapp/pairing` | `src/server/channel-settings.ts:711–733,744–749`. Link issuance at 300–315 and 629–664. Linked QR restart sends `{pairingId}`. |
| `GET /api/artifacts`, `GET /api/artifacts/:id/versions`, `DELETE /api/artifacts/:id`, `GET /api/artifacts/:id` | `src/server/app.ts:1311–1346,1355–1400`. The list takes `q`, `type`, `sort` and `before`. Version and delete routes take the group UUID. Content takes the file UUID and supports Range. Query enums live at `src/shared/attachment-kind.ts:101–104`, and the list/versions shape at `src/server/artifacts.ts:479–535`. |
| `POST /api/messages` | `src/server/app.ts:1116–1119,1179–1195` and `src/server/audio-messages.ts:22–38`. The existing message payload accepts the selected file UUID in `attachmentIds`. The Android composer keeps the selected artifact in the draft until Send. |

## Phone test list

- Install 0.7.0 over 0.6.0 with the existing signing key. Confirm pairing, appearance and all four nav icons in light, dark, AMOLED and Material You. Check ordinary approvals and verify that payment and saved-sign-in requests still require the computer.
- Search Apps, select a category, switch All/Connected, and verify the live catalog and saved accounts. Connect a bundled and a Composio app. Rotate during the Custom Tab, complete or cancel sign-in, try an expired attempt, then add a second account and reconnect/disconnect one account.
- Open an agent-proposed setup link from Chat and paste the same link from Apps. Add and rename a manual MCP server. Exercise OAuth, bearer and API-key forms, including a pre-registered OAuth client ID where applicable.
- Connect and pair a Telegram bot, send a message, reconnect, and disconnect. Test an invalid bot token and an expired link. Scan WhatsApp’s linked-device QR from a second screen, restart an expired QR, and test the separate phone-pairing message. Configure a WhatsApp Cloud sender, register the Meta webhook and send a test message from the allowed number. Check that secure setup sheets and active linking codes are obscured in recent apps.
- Search artifacts while continuing to type through the debounce. Change sort and type, load another page, preview text, images and a multipage PDF, change versions, and save a copy. Attach an older version into main Chat and a bot Chat. Confirm the draft before sending, send it, then delete a group and verify all versions are gone.

## Verification

- The cached Kotlin/Compose compile check passed with substitutes for unavailable dependencies. It ran 46 JVM tests, including seven Phase 4 tests that use the locally available classes. AAPT2 compiled the Android resources.
- The pinned Gradle 9.6.0 download was blocked by the sandbox and the escalation request failed. This machine has Android API 37.0 while the project requires 37.2. CI still needs to run `./gradlew testDebugUnitTest assembleDebug`, including the three new serializer fixture tests. Phone and live tunnel checks are pending.
- The local commit was blocked because Git metadata is mounted read-only and the escalation request failed.

# Phase 3 · Tasks, Scheduled and Activity · 0.6.0 (6)

## Delivered

- Today, All and Scheduled share the Tasks destination. Search matches visible task and schedule text. Status groups use labeled pills and expressive shapes. The task detail has a checklist, wavy progress, recent steps, 30-day recorded cost, rename, model selection and reset, workspace commands, Stop and an Ask Nod composer action.
- Scheduled lists upcoming runs, previous outcomes and monthly estimates where Nod provides them. The editor supports one-time, daily, weekdays, weekends, weekly, monthly and five-field cron timing. It uses the schedule's timezone and sends only changed fields with the original revision. The schedule sheet has Run now, Stop run, pause/resume and paginated history. Run now reuses its request ID after an uncertain result within the paired session. Stop confirms a specific turn.
- The Scheduled FAB opens the native editor, schedule ideas and Chat prefills for assisted scheduling, page watches and daily briefs. Ask Nod to schedule preserves the original `Schedule ` prefix and opens the keyboard. Prefills require the user to send the message.
- Activity has live steps, a wavy spend ring, forecast, All/App actions/Sign-ins/Card uses filters, a merged trust and vault activity feed, expandable statement steps, and monthly, task and preparation limits. Export shares the server CSV through a read-only Android content URI. Its menu also supports date ranges. The server applies those dates in its configured timezone. Settings and Trust link to Activity.
- Task and schedule controls do not answer approvals. Phase 2's allowlist still governs Chat decisions, with payment, saved sign-in, vault and ambiguous approvals reserved for the computer. Pairing, Keystore token storage, package and signing configuration, appearance modes and the six avatar poses are preserved.

## Deferred and limits

- **Custom cron preview before creation or conversion from a one-time schedule.** The server preview requires a saved schedule ID and keeps its current kind. Standard presets and one-time timing have a local estimate. The server validates new custom cron at save and previews it once saved. The local estimate can differ around DST. One-time entry rejects clock times that are skipped or repeated by a DST transition.
- **Task detail live browser tile and pause control (p. 12).** There is no task pause route in this tag. Browser live view and handoff remain deferred. The live browser can include private-entry screens. Task cost is labeled as a 30-day window because the work ledger route aggregates 30 days.
- **Scheduled integrations.** Connector-triggered watch selection, schedule deletion and per-schedule model overrides sit outside the Phase 3 editor. The editor preserves existing trigger configuration when timing stays recurring. The Watch a page and Daily brief actions prefill Chat. The ideas API can return an empty list while it generates ideas or when memory is off. Android hides ideas marked sensitive and blocks reusing verification or sensitive task/schedule text.
- **Native schedule creation after a lost response.** The create API has no idempotency key. Check the refreshed Scheduled list before resubmitting. Run now has explicit server-side idempotency.
- **CSV size.** The phone accepts up to 16 MiB per export. Use the date-range menu for a smaller file. Cached CSVs are eligible for app cache eviction, and the next export removes files over one day old. The server supplies its existing escaped CSV output. Android removes the paired token if it appears in the returned file.
- **Trust, vault and browser roadmap.** Memory, Skills, Rules editing and Vault status management are Phase 5. Vault reveal, secret entry and approval remain computer-only. Browser handoff is a separate Phase 7 decision.

## Concept fidelity checklist

Source comparison only. Device and visual comparisons remain pending.

| Concept | Screen treatment |
| --- | --- |
| 01 | Chat opens first. Four icon-only destinations retain the floating pill. Tasks and Scheduled share a destination. |
| 02 | Phase 3 surfaces reuse Nod pink, teal, Geist, Geist Mono, stretched Roboto Flex, 28 dp cards, 32 dp sheets and compact status chips. |
| 03 | The floating header keeps the six centre avatar poses and live status pill. Task detail uses a back chevron. |
| 04 | Existing Welcome treatment retained. |
| 05 | Existing pairing screens and scanner retained. |
| 06 | Existing model setup retained. Task model selection reuses the connected model picker. |
| 07–08 | Light and dark Chat carry the existing brief, composer, Review and pill treatments. Prefill actions use the same composer. |
| 09 | Existing approval card and conservative action rules retained. |
| 10 | Spending check-ins and private entry remain on the computer. |
| 11 | Expressive Tasks heading, search icon, Today/All/Scheduled segments, grouped status pills and shape marks. The pill and FAB share a row when width permits. |
| 12 | Status pill, headline, teal wavy progress, checklist, monospaced cost and fixed bottom Ask Nod/Stop actions. See the live browser and pause limits above. |
| 13 | Scheduled menu uses frosted list backdrop, pink floating actions and a maroon close action. Schedule editor and history use Nod sheets, themed fields and status cards. |
| 14 | Activity uses a wavy spend ring, split export action, filter chips, day groups and icon rows. Trust steps and limits use rounded sheets. The ring card displays the forecast and live limit status from the ledger. |
| 15–16 | Trust retains Memory, Vault and Rules segments. The Activity link opens the Phase 3 statement. Existing vault boundaries apply. |
| 17 | Apps and channels remain Phase 4. |
| 18 | Settings adds a Spending link to Activity. Appearance controls remain in their existing section. |

## Verified API contracts

Read-only Nod tag `nod-v0.10.16`, commit `b90b956`. Paths are relative to the server checkout.

| Request | Payload and source |
| --- | --- |
| GET /api/state, GET /api/events | Existing state and SSE refresh paths. Refresh reloads task/schedule lists and visible ledger screens. `src/server/app.ts:564–661,1223–1298`. |
| GET /api/tasks | Closed and open tasks. `src/server/tasks.ts:1064`. |
| GET /api/tasks/:id, GET /api/tasks/:id/commands | Task and timeline events. Commands are a separate list with state, exit code and server-recorded output. `src/server/tasks.ts:1088–1136`, `src/server/workspace-commands.ts:16–26`, `src/shared/contracts.ts:304–357`. |
| PATCH /api/tasks/:id, POST /api/tasks/:id/stop | Rename sends trimmed `title` of 1–160 characters. Stop is task-scoped, with an empty JSON object. `src/server/tasks.ts:1065–1078,1137–1146`. |
| PUT /api/tasks/:id/model, GET /api/models | `model` is null for default or contains `connectionId`, `modelId` and `effort`. The existing catalog supplies model choices. `src/server/tasks.ts:1079–1087`, `src/server/models.ts:79–85,1899`. |
| GET /api/usage/work | Per-task cost sums `agentUsd` and `otherUsd` over the trailing 30 days. `src/server/ledger.ts:968–1019,1430`, `src/shared/models.ts:125–152`. |
| GET /api/schedules, POST /api/schedules | Reads revision, timezone, next/active/latest runs and estimated cost. Create sends `title`, `prompt`, `kind`, `cron`, `runAt`, `timeZone` and optional `botId`. Timing fields use null for the other kind. `src/server/schedules.ts:78–119,306–332,1096–1153,1659,1687–1691`. |
| PATCH /api/schedules/:id | Sends changed title, prompt, timing or enabled state with `expectedRevision`. Sending prompt replaces stored instructions, so name/timing edits omit it. `src/server/schedules.ts:111–119,1174–1195,1511–1556,1692–1697`. |
| POST /api/schedules/:id/preview | `cron`, `runAt`, `timeZone`. Returns `nextRun` for the saved schedule kind. `src/server/schedules.ts:1667–1686`. |
| POST /api/schedules/:id/run, POST /api/schedules/:id/runs/:turnId/stop | Run sends `requestId` and `expectedRevision`. Stop targets the active turn ID and sends an empty JSON object. `src/server/schedules.ts:517–580,1660–1666`. |
| GET /api/schedule-runs, GET /api/schedules/ideas | History uses `scheduleId` and opaque `cursor`; the existing brief lookup still uses `limit`. Ideas return title, when, optional app and a sensitive flag. `src/server/schedules.ts:120–127,827–879,1708`, `src/server/schedule-ideas.ts:9,157–177`. |
| GET /api/trust, GET /api/trust/entries | Month accounting, limit state and statement entries. History accepts paired `at` and `id` cursor fields. `src/server/ledger.ts:1154–1161,1259–1362,1391–1406`, `src/shared/trust.ts:58–95`. |
| GET /api/trust/entries/:id/steps, GET /api/trust/commands/:id | Offset-paginated steps and total; retrieves recorded command output by ID when an expanded step references a command. `src/server/ledger.ts:1407–1428`. |
| PUT /api/trust/limit | Changed fields from `monthlyUsd`, `taskUsd` and `preparationUsd`. Month and task accept null; non-null amounts are at least one USD and use whole cents. `src/server/ledger.ts:49–72,1429,1433–1484`. |
| GET /api/vault/activity | Activity metadata and optional paired `at`/ `id` cursor. No password, card number or code endpoint is used. `src/server/vault-access.ts:267–306,341–353`, `src/shared/contracts.ts:163–205`. |
| GET /api/trust/export | Authenticated CSV stream. Optional `from` and `to` dates are inclusive in the server timezone. The server escapes spreadsheet cells. `src/server/activity-log.ts:119–125,287–297`, `src/server/ledger.ts:57–63,1210–1231`. |
| POST /api/messages | Chat prefill itself sends no request. If the user sends, the existing conversation flow handles it. `src/server/app.ts:1116–1157`. |

## Phone tests

1. Install over the Phase 2 APK using the same signing key. Verify the existing pairing, model, theme, AMOLED and Material You selections and the avatar poses.
2. Search Today, All and Scheduled. Open working, waiting, completed and stopped tasks. Check ordering, status pills, checklist progression, timeline, model costs, rename, default/custom model, command output and task-scoped Stop. Confirm protected approvals still open on the computer.
3. Create a one-time schedule and a weekday recurring schedule in another timezone. Preview, edit, pause and resume a future schedule. Edit a schedule from another client while Android's editor is open and verify the previous revision cannot overwrite it. Check new custom cron validation and an existing custom cron preview.
4. Run a schedule, inspect the updated history and stop a long-running turn. Test a retry after dropping the network and confirm no duplicate run. Check that a confirmation for a finished turn cannot stop a subsequent turn.
5. Open the FAB. Select Ask Nod to schedule, Watch a page, Daily brief and an eligible idea. Confirm the prefill is editable, the keyboard opens and no message is sent automatically.
6. Compare spend and forecast with the server. Filter App actions, Sign-ins and Card uses, load older rows, and expand a statement and its command step. Set and clear limits. Share the full CSV and a date range, checking date boundaries, spreadsheet escaping and the target app's ability to open the URI.
7. Review pages 11–14 on a narrow and regular-width phone in light, dark and AMOLED modes. Check large fonts, TalkBack navigation, keyboard clearance and empty/offline states.

## Verification

- 39 JVM tests passed with the cached Kotlin/JUnit toolchain, including schedule timing, revisions, budget validation and filter state. Cached Compose and Android libraries compiled the new screens and work transport with local dependency signatures. Android resource compilation passed.
- The pinned `./gradlew testDebugUnitTest assembleDebug` could not download Gradle 9.6.0. Sandbox escalation failed. The locally installed SDK is API 37.0 and this project requires 37.2. CI must run the complete build and the fixture tests that require generated serializers. No device or live tunnel test was run.

## Phase 6 (0.9.0/9) - partial, Codex credits exhausted mid-run
Implemented before cutoff: preferences sections, voice screen/audio, setup/onboarding screens, feedback sheet, prepared-work screen, companion protocol/repository + wire tests. Not completed: README screenshots/release prep, signing Drive backup (coordinator/user step), full motion/accessibility pass verification, concept-fidelity checklist update. Deferred explicitly, not silently chopped. CI is the compile gate.

## P1 chat truth (0.9.1/10)
- Chat text is never masked by keywords. The `sensitive` regex now only guards structured approval fields (`Approval.allowed`). Replies, streams, briefs, search results, tasks, schedules, activity and vault titles show verbatim, including server model errors that mention an API key.
- Computer-only is structural: an approval the phone can't verify (`Message.computerOnly`) shows its text plus "This approval needs your computer: <title>"; a pending payment verification shows a payment notice and the composer refuses code-like text and voice until it's done.
- Working, the running bar and Stop follow only this chat's owner turn: activity with `background`, `taskId` or `runId` and turns with a non-owner `source` never count (same rule as the web chat). A failed owner turn with no reply shows `Turn.error` verbatim.
- The composer locks only while this chat's message is sending or its reply is streaming.
- Stopgap from P2: relative chat links resolve against the paired server and a link no app can open no longer crashes.
