# Follow-up rework: audit and concept inventory

**0.14.0 update:** See [the PR #20 review draft](PR20-POLISH.md) for current behavior and evidence. The inventory below is the historical 0.13.0 baseline. The owner's later ring-and-dot artwork supersedes the concept face, and both speakers now use chat bubbles.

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

## Concept inventory

"Before" is 0.12.0, the build in the recording. "Now" is 0.13.0. **Host limit** means the concept asks for something nod v0.11.4 has no data or route for, so the screen says so or leaves it out.

| Screen | Before | Now | Evidence |
| --- | --- | --- | --- |
| Welcome | Built | Complete | Concept art with the official mark, one main action, "Run Nod on a server instead" |
| Pair | Half-baked | Complete, one host limit | Scan first, server route behind one row, footer about secrets. Reused to find a computer whose address moved. **Host limit:** nothing is advertised on the local network, so there is no "Found on this Wi-Fi" |
| Model setup | Half-baked | Complete | Sign in, API key or local model, monthly limit slider saved to the host, check-in amount, Finish setup |
| Chat, light and dark | Half-baked | Complete | Brief card with rows, approval with reply chips, "2 running · 1 needs you", receipts with model and cost |
| Approval | Half-baked | Complete, one host limit | Yes, Edit, Skip this step, Stop the task. Springs up, folds to a receipt. **Host limit:** the source shown is the task, since approvals carry no row or page |
| Spending check-in | Half-baked | Complete, host limit | Amount, site, card, model spend, and where to finish. **Host limit:** no line items, and payment is status only on phones, so there is no Pay button |
| Tasks | Built | Complete | State groups, chips, search, new-work menu |
| Task detail | Half-baked | Complete, two host limits | Step checklist, wavy progress, cost, what Nod did, stop, ask. **Host limits:** no pause route. The live view shows only when the browser is provably on this task |
| Scheduled | Half-baked | Complete | Cadence, next run, monthly cost, pause switch, ideas from messages. A schedule the host hasn't priced says so |
| Activity | Half-baked | Complete | "Model spend this month" with limit, reset date and counts, then receipts by day with filters and Export. Says "Spend unavailable from your Nod" when there is no figure |
| Memory | Built | Complete | Search, provenance, swipe to Forget with a confirmation |
| Vault | Half-baked | Complete | Last use per login, cards, "Waiting for you", Add login split button. Writes stay behind biometrics |
| Rules | Built | Complete | Your rules, ideas to add, what always asks |
| Apps and channels | Built | Complete | Real marks, connect names its blocker, channels right after the apps |
| Settings | Built | Complete | Owner's name, computer awake or asleep, every row opens something |
| Style sheet | Half-baked | Complete | One motion file, two live blurs a screen, pressed corners, connected groups |
| Nod, alive | Half-baked | Complete | Six states on Canvas at 0.13.0. Superseded by the official ring with nine states at 0.14.0. |

| Component | Before | Now | Evidence |
| --- | --- | --- | --- |
| Morning brief | Half-baked | Complete | Rows for what needs you and what is running |
| Suggested reply chips | Half-baked | Complete | On approvals, briefs and questions. They write to the composer or answer |
| Menu for new work | Built | Complete | Watch a page, Daily brief, New schedule |
| Floating toolbar over the composer | Half-baked | Complete | Counts with Review or View. Hidden while the computer is away |
| Connected button group | Built | Complete | Selected stays round, neighbours square off |
| Split buttons | Half-baked | Complete | Export, Add login |
| Wavy progress | Half-baked | Complete | Spend, task detail, setup, loading |
| Status pill | Half-baked | Complete | Has its own room under the header |
| Receipts | Half-baked | Complete | Model, cost and steps in mono where the host reports them |

## Motion and gestures kept

Compared with 0.12.0 (`git diff 425f77e`), the lines removed that touch animation or gestures are in two places.

- **Navigation transitions**, replaced in Phase 3. The old ones let a back swipe draw two screens together. Back is still finger-tracked and can be cancelled.
- **The avatar**, redrawn in Phase 5 as asked. It keeps its state behaviour.

Not removed or replaced: the floating navigation, composer growth and send/stop morph, keyboard tracking, drawer, swipe to reply, long-press popout and peek, reaction row and picker, emoji picker.

## Late find in Phase 9

Frames from the dark themes showed the last of the ghosting: opening Settings made Chat lay itself out again while it faded, so its composer slid under the navigation pill and old messages showed through the header. A screen on its way out now keeps the room it had. `NavigationFramesTest.everyWayInDark` and `everyWayInAmoled` hold it.
