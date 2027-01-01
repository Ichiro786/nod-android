# Host cards at v0.11.2, checked against v0.11.4

Between the two tags `src/shared/presentation.ts` gains one optional field, `acted: true` on `schedule-run`. Android then
adds a warning to check outside Nod before running the schedule again. The line numbers below are for v0.11.2.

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

## Android 0.16.0 safety boundary

`AnswerSafetyTest`, `ArtifactTest` and `FeedbackDraftTest` use synthetic payloads. The native page allowlist covers Tasks, Apps (including channels), usage, artifacts, Vault, prepared work by UUID, settings sections and chat. Other targets must pass the relevant HTTPS or preview checks. Coordinates open the system map app. A bug-report card opens a draft, not a send action. Review diagnostics and consent before sending.

Expiry is checked locally and by the host. Only unique, current options can be submitted. Missing/malformed fields, truncated or withheld bodies, payment/credential requests and unknown integrations do not become one-tap approval actions. The server projection omits raw action arguments. Android requires complete reviewable Gmail/Outlook recipients or a Slack channel and a bounded body. Since 0.19.3 some other complete or read-only approvals can be reviewed on the phone. See [AGUI.md](AGUI.md). Login and payment have separate secure review paths, not chat replies. Payment submission confirms entry of a code, not completion of a purchase.
