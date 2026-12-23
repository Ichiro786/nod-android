# Host cards at v0.11.2

Reference commit `7b3dfd32981f823ae57a878031615524ed57421e`. The examples in
`app/src/test/resources/presentations-v0.11.2.json` are synthetic, one for
each member of `src/shared/presentation.ts`’s presentation union. Each passed
the host’s exported `presentationSchema.parse` with Zod 4.6.7. No paired
session or customer data was used.

## Presentation fields

All 16 types share numeric version 1, title, optional caption and asOf, and
sources with label and URL. Line references below are in the pinned
`src/shared/presentation.ts`. Only paired-host UUIDs load pictures. The
fallback on unfamiliar versions and types has no actions or automatic loads.

| Type | Host lines | Android content |
| --- | --- | --- |
| image | 621–627 | Artifact ID and alt |
| items | 182–321 | Titles, status, tags, facts, routes, journeys, image, link, location, warning |
| schedule | 379–401 | Day, start, end, title, detail, clash and quiet indicators |
| facts | 402–460 | Status, stats, rows, reference, action |
| compare | 461–515 | String or object columns, subtext, image, link, winner, verdict, rows of values |
| draft | 517–536 | Status, via, from, to and cc lists, subject, body, attachment names, when, open |
| pass | 537–542 | Exact handoff body and a separate send action for the target bot |
| map | 628–644 | Named places, description, latitude and longitude, URL |
| flights | 40–149 | Options with journeys, segments, airport times, connections, stops and references |
| seats | 47–52, 646–677 | Section, row and grouped seat data, unknown availability, recommended section and seat |
| booking | 54–76, 678–683 | Venue and alternatives with independent status, facts, notes, photos, rating and links |
| chart | 684–709, 790–831 | Bar, line, pie and donut series with labels and numeric points. Sparse bars align by label |
| apps | 710–717 | Service slugs. Connection state belongs to the separate apps catalog |
| diagram | 718–724 | Node labels and details with directed edges |
| bug-report | 150–155 | Summary. Draft ID stays private |
| schedule-run | 157–181 | Outcome, due and start times, skipped runs, next run and reason |

Use facts or items for weather and scores. Neither has a separate type in this
union. Questions, approvals, credential and payment prompts, browser control
and file attachments have their own contracts outside this union.

## Interactions

- `src/shared/contracts.ts` lines 35–72 defines the message envelope. A
  question carries `answerChoices`, `answerChoicesPending` and optionally
  `interaction`. The latter contains an ID, status and optional
  selectedOptionIds and validUntil. Never derive option IDs from presentation rows.
- `src/server/thread.ts` lines 3770–3805 opens the interaction from the
  question’s options and multiple flag. The host strips legacy presentation
  pick data before validation.
- `src/server/app.ts` lines 775–827 and 1016 onward accept
  `POST /api/interactions/:id/select` with only `{"optionIds":[...]}` and
  `POST /api/interactions/:id/dismiss`. Android sends custom answers through
  the separate message path. `src/server/card-interactions.ts` validates
  selection IDs. The route accepts 1–6 IDs. The server checks single versus
  multiple selection, uniqueness, membership, expiry and task revision, and accepts an identical
  selection retry while selected. Selected, fulfilled, superseded, expired
  and cancelled are closed to new choices.
- `src/server/app.ts` lines 899–1015 handles `POST /api/messages/:id/pass`
  from the stored assistant presentation and deduplicates by message.
  Sending a handoff is explicit. The pass body is never posted as a new chat.

## Limits

Android uses the system maps app for coordinates. It does not assemble host
map tiles or draw comparison bars. Service connections open the Apps page.
Bug diagnostics remain on the host. The interaction UI uses the server’s
status and pending state, with expiry enforced by the host at selection time.
Live responses, rendering, TalkBack and gestures still need a paired device.

## Android 0.12 review

The 16 synthetic fixtures were rechecked with the exported Zod 4.6.7 schema
from the pinned tag. The reference test used Node 24 and a scratch copy of
presentation.ts and its local imports. All 16 distinct types parsed. There
were no live customer captures. The source index also covers the message
envelope, approvals, interaction state, waiting handoff and payment request
references.

A reaction is a separate message action. The host accepts a single emoji
or null to remove the owner's selection. A reaction may start a new turn.
The client overlays the pending selection locally, retains assistant
reactions and removes the overlay on completion or failure. It does not
infer a participant from a reaction count.

Provider failures use the stream prefixes in server/thread.ts L1990–1996.
The details action expands curated guidance only. Pending choices, approvals,
presentations, handoffs and payment verification rows are excluded from the
new disk transcript. Reconnect before acting. A service presentation opens
Apps for account setup. A card cannot grant permission to submit a password,
change a recipient or enter a payment code. Editing an approval in place
requires a host contract beyond the approved boolean in the current answer.
