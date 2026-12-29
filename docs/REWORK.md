# Follow-up rework: audit and concept inventory

The spec is `Nod_for_Android_concept.pdf`. The host contract is n8n-io/nod v0.11.4. This file is updated as each phase lands.

## Audit of 0.12.0 (what the recording showed, and why)

| Question | Finding |
| --- | --- |
| Where is run state derived? | Six places in `Home` (`working`, `streaming`, `stoppable`, `needsYou`, `state`, `step`) from raw sets (`turns`, `current`, `streams`, `outgoing`), plus a second guess in `WorkingRow` and a local pose in every streaming bubble. None of them knows when the run started or last moved, so none can time out. |
| Where can a terminal event be lost? | The host has no terminal event. It broadcasts `refresh` and the client re-reads `/state`. If that one frame is lost (buffering tunnel, half-open socket kept alive by pings) nothing else re-reads while a run is active, so Thinking stays until the next unrelated event. Also: between a 200 from `POST /messages` and the next snapshot no state exists, and `offline()` drops the run instead of reconciling it. |
| Why do two destinations draw at once? | Navigation 2.10 added `predictivePopEnterTransition` and `predictivePopExitTransition`. The NavHost here never set them, so a back swipe used the library default: scale the outgoing screen to 70% with **no fade and no background**, over the screen underneath. The recording shows the edge arrow in both ghosting frames. Reproduced by `NavigationFramesTest`. |
| Where is error text assembled? | On the host (`thread.ts` `failTurn`): prose, provider payload and a markdown link in one message body. The phone rendered it as an ordinary reply. The message can be recognised without reading its prose: its `streamId` is `model-failure:`, `offline-failure:`, `context-failure:` or `failure:` and the turn id. |
| What is the plus picker? | A `DropdownMenu` that launches the system document picker (`OpenDocument`, `*/*`), one file per message. Nothing in-app. |
| Where does Activity's number come from? | `GET /api/trust` → `month.spentUsd`, `month.forecastUsd`, `limit.monthlyUsd`: what the host recorded for model calls this month. A ChatGPT plan reports usage but no price, so $0.00 is what the host knows, not what the work cost. |
| How far is the avatar from the mark? | Same component everywhere already, with six states. The body uses Material's shallow `Cookie9Sided`, not the deeper scallop of the mark, the dark theme swaps it to `primary`, and the face weights differ from the drawing. |

## Concept inventory (state at 0.12.0)

| Screen | 0.12.0 | Evidence |
| --- | --- | --- |
| Welcome | Built | "No nod, no action", three benefits, two routes |
| Pair | Half-baked | Scan and server route exist; no "Found on this Wi-Fi" |
| Model setup | Half-baked | Opens the provider list; no three-way choice, monthly limit or check-in |
| Chat, light and dark | Half-baked | Brief card has no item rows; no receipts on finished work; status pill covers text |
| Approval | Half-baked | Yes / Skip / Stop; no Edit, no separate source citation |
| Spending check-in | Half-baked | Status card only; no items, no model-spend context, reason not stated |
| Tasks | Built | State groups, chips, search, FAB menu |
| Task detail | Half-baked | No step checklist, no live view card, no running cost line |
| Scheduled | Half-baked | Cost and next run shown; cadence, pause state and ideas missing from the list |
| Activity | Half-baked | Ring present; unlabelled as model spend, no reset date or counts, receipts log hidden behind "View all" |
| Memory | Built | Search, provenance, edit; Forget only inside the editor |
| Vault | Half-baked | Logins and cards; no usage per login, no "Waiting for you" |
| Rules | Built | Editable rules, limits link |
| Apps and channels | Built | Real marks, connect, reconnect, channels |
| Settings | Built | All rows navigate |
| Style sheet | Half-baked | Colour, type and shape match; ad-hoc tweens remain, approvals do not spring up |
| Nod, alive | Half-baked | Six states, wrong silhouette |

| Component | 0.12.0 | Evidence |
| --- | --- | --- |
| Morning brief | Half-baked | Text only |
| Suggested reply chips | Half-baked | Only when the host sends suggestions, and on briefs |
| FAB menu for new work | Built | Watch a page, Daily brief, New schedule, ideas |
| Floating toolbar over the composer | Half-baked | "n running · n needs you" with Review, hidden unless something waits |
| Connected button group | Built | Segments and approvals |
| Split buttons | Half-baked | Export only; Add login is a plain button |
| Wavy progress | Half-baked | Spend ring and setup; not on task detail |
| Status pill | Half-baked | Overlaps timeline text |
| Receipts | Half-baked | Approval receipts only; no model · cost · steps |
