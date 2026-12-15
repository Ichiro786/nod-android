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
