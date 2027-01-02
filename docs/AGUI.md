# Android agent UI audit (0.19.5)

**B overall.** Strong for choosing from a short list, reviewing a proposed action and reading structured replies. This is a native renderer for a bounded protocol, not a remote app builder. A means the phone covers the narrow contract well, B means useful with meaningful constraints, C means preview or partial capability. Grades reflect source inspection, not a device or accessibility certification. Host baseline from the prior audit: `06ac45b1`. No new wire fields.

## Questions (`AskKind`, `ChoicesCard`, `Choices.answer`)

`answerChoices` provides 1–6 options and `multiple`, not a widget type. For two or more distinct short labels without descriptions the phone recognizes the following patterns. No control preselects an answer. Visual annotations never replace the label or ID on the wire.

| Control | Grade | Recognition and limits |
| --- | --- | --- |
| Switch | A | Single Yes/No, On/Off or True/False pair. Either label is tappable even before a selection. |
| Number slider | B | Strictly ascending plain decimals, single choice. Equal distance per option, not per numeric unit. Stop zero clears. |
| Date chips | B | Valid ISO `YYYY-MM-DD` only. Adds localized weekday without timezone conversion. |
| Time chips | B | Strict `HH:mm` 24-hour choices. No implied timezone. |
| Color chips | B | `#RRGGBB` swatch with text, not alpha or named colors. |
| Rating chips | B | Single choice of 1–6 filled ★ symbols, announced as counts. No inferred stars from bare numbers. |
| Connected segments | A | Other short single choices up to four, with measured row fallback. |
| Multi-toggle chips | A | Up to four short multiple choices unless date, time or color chips apply. |
| Radio / checkbox rows | A | One choice, descriptions, long labels or larger ordinary sets. Preserve captions. |
| Written response | B | Replaces a single selection or supplements multiple choices. Rejects `/clear`, NUL and oversized answers. Not a typed field. |
| Read aloud / dismiss | B | Open eligible asks only, speech requires availability and readable content. Dismiss is not undo. |

**Host contract: C for forms.** A host can issue successive questions, but no step order, dependencies, atomic form commit or backtracking contract exists. Do not group unrelated prompts. No arbitrary numeric/date/time/color input with typed validation, question-bound file upload (chat attachments are separate), or edit/retract after submission. Require explicit host support before enabling those. Clear and Undo clear affect only the current in-memory draft, until the next edit or card replacement.

## Presentation v1 (`PresentationCards`, `PresentationCard`, `ChatScreen`)

| Type | Grade | Phone behavior |
| --- | --- | --- |
| `image` | B | Artifact picture and supplied alt text. Depends on artifact availability. |
| `items` | A | Up to 20 titled rows, expandable list. |
| `schedule` | B | Up to 24 entries, not a calendar editor. |
| `facts` | A | Status, stats, fields, reference and validated actions. |
| `compare` | B | Up to four columns and 40 rows, flattened for phone width. |
| `map` | B | Up to 12 places. Maps intent with web fallback, no embedded map. |
| `flights` | B | Up to eight itinerary options, not ticketing. |
| `booking` | B | Summary and alternatives, not reservation submission. |
| `seats` | B | Availability and recommendation display, not seat assignment. |
| `chart` | B | Plots and text table. Large datasets are bounded. |
| `apps` | B | Up to three service entries, not embedded integrations. |
| `diagram` | C | Node and connection rows rather than a graph canvas. |
| `draft` | B | Recipient, attachment and body preview, not a send authorization. |
| `pass` | B | Explicit send to a known bot, with open-bot recovery on failure. |
| `bug-report` | B | Opens draft review online, including legacy draft references. |
| `schedule-run` | B | Outcome, reason and supported follow-up links. |
| Unknown / malformed | C | Bounded text or item preview where possible, otherwise no presentation. |

**Links: B.** Validated source URLs, facts actions and allowlisted app paths only. Phone routes open in Nod, unsupported app paths display guidance. No arbitrary intent or agent-defined callback. **Briefs, task shortcuts, suggested replies, attachments and failure recovery: B.** Companion chat UI, not custom form elements. Continue/retry depends on host and message eligibility.

## Trust and lifecycle

- **Validation: A for selection integrity.** Unique IDs and normalized captions, bounded lengths/counts, membership and cardinality checks. `CardSubmission` checks current message, thread, bot, submission state and duplicate interactions. Verified interaction selections use `interactions/{id}/select` with original IDs, never a silent fallback. Custom answers and plain questions use `messages` with `questionAnswer`.
- **Approvals: B.** Approve or skip after review. Gmail, Outlook and Slack require destination and body. Other apps require 1–6 distinct fields and a complete body. Sensitive, payment, credential, withheld and truncated requests belong on the computer. Fieldless MCP requests resemble saved sign-ins and settings actions. A narrow English read title with question text qualifies. Since 0.19.8 so does a short list of reversible edits, such as pin, star, create or rename, when the title and question are complete and mention nothing risky. The card says no tool details were sent. Wording is not proof of what a tool does. A trusted host operation type would be stronger.
- **Expiry: B.** Interaction expiry has a local timer and a fresh submission check. Other closures depend on host state. Device clock skew and remote races remain possible.
- **Receipts and errors: B.** Local answer on acceptance, host text or selected captions on refresh. Approved/working, done, skipped, expired and uncertain are distinct. An uncertain action may have run. Failures stay inline. Check chat before explicitly resubmitting, since a missing response is not proof of failure.
- **Notifications: B.** Private lock-screen previews that mask likely secrets. Single-choice questions offer their options as quick replies, and exact words select the original option ID. Approve/Decline open fresh review, not blind execution. Inline reply requires unlock and matching message, chat and session. No automatic resend on lost response. Delivery depends on push or polling.
- **Accessibility: B.** Choice roles, 48 dp minimum option height, wrapping chips, slider/switch state, textual color and star labels, and polite error/closure announcements. Verify TalkBack traversal, contrast, large type and RTL on device.
- **Motion and haptics: B.** Entry spring, size/shape/fill transitions, toggle feedback and slider ticks on changed selections. Verify reduced motion and disabled haptics on hardware.

Regression anchors: `AskKindTest`, `CardSchemaTest`, `PresentationCardsTest`, `AgentCardShots`. On device also clear and restore a mixed draft, expire it while open, then test offline recovery and stale notification review without duplicate submission.
