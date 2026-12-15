# Android v1 scope · 0.2.0 (2)

## Implemented

- Welcome, QR, paste and manual pairing. HTTPS only, system trust roots, no redirects,
  encrypted DataStore pairing excluded from backup and device transfer. Settings can
  recheck a new URL with the saved token or disconnect. Appearance settings persist separately.
- Main chat with optimistic text sends, retry, history, Markdown, replies, Stop,
  foreground SSE with reconnect and snapshot refresh, offline banner and Retry.
  Presentation cards use message text. Unknown kinds or missing content get a computer card.
- Pending actions have a Chat dot. Approval buttons lock during submission, use a stable
  client message ID for retries of the same decision, give success haptics and reflect
  server state. Choices support single, multiple and written answers. Payments,
  saved sign-ins and ambiguous approvals show “Finish this on your computer”.
- Read-only task groups and details, schedules and last runs, schedule prompt shortcut,
  activity and pull-to-refresh. Times use the phone's time zone.
- Splash and adaptive icon, six avatar poses, spring transitions, reduced motion,
  accessibility labels and a step pill for Thinking and Working.
- Unit tests and CI build paths for a debug APK or a minified signed release APK and bundle.

## Compatibility assumptions

Checked against the read-only sibling checkout at Nod v0.10.16, commit
`b90b9561ba98358f7d8e383f96bc23a18cb8a501`. Pin this server revision for testing.
The internal API has no version handshake. Recheck these contracts before upgrading.

| Source in ../nod | Client assumption |
| --- | --- |
| `../nod/src/server/network.ts:11-34`, `../nod/src/server/access.ts:43-68,102-127,155-174` | HTTPS origin, public Host, bearer token of at least 43 URL-safe characters, no Origin header |
| `../nod/src/server/account.ts:138-161,197-200` | A successful session probe returns user and settings objects |
| `../nod/src/server/app.ts:564-661,722-748`, `../nod/src/shared/contracts.ts:35-127,269-297` | State includes the latest main messages, turns, pending question IDs, payment verification requests and activity. Page backwards with before, beforeId and threadId |
| `../nod/src/server/app.ts:1223-1243,1264-1298`, `../nod/src/web/lib/streams.ts:63-117` | JSON data frames, refresh on connection, append delta chunks by stream and retire on done or persistence |
| `../nod/src/server/audio-messages.ts:22-43`, `../nod/src/server/thread.ts:995-1026,1100`, `../nod/src/server/app.ts:1211-1222` | Strict payloads, clientMessageId deduplication and main-chat Stop with an empty object |
| `../nod/src/server/app.ts:261-276`, `../nod/src/server/action-presentation.ts:35-78`, `../nod/src/web/components/action-card.tsx:178-198,293-324`, `../nod/src/web/pages/chat.tsx:2728-2742` | The private action ID is stripped. Saved sign-in has a title only. Detail approval uses the first word, choice approval the full title |
| `../nod/src/web/pages/chat.tsx:2654-2685`, `../nod/src/shared/answer-choices.ts:24-48`, `../nod/src/server/thread.ts:1058-1068` | Pure open selections use the interaction endpoint. Other pending question answers use ordered captions and optional custom text |
| `../nod/src/server/tasks.ts:1064`, `../nod/src/server/schedules.ts:1659,1708`, `../nod/src/shared/contracts.ts:310-410` | Task and schedule lists are arrays. Schedule history wraps runs in an object |

## Limits and deferred work

- Main chat only. Bots have separate history, routing and stop scopes. Activity is
  the latest 200 observed steps in memory. Foreground events have no replay or push.
- Approval support is deliberately conservative. Recognized Gmail, Calendar, Slack
  and schedule actions can be answered. New titles, incomplete details and sensitive
  content may require the computer. Text filtering is heuristic. Never paste secrets
  into chat. Nod enforces the final decision and deduplicates retries.
- V1 uses text fallback for rich presentations, including draft cards. Sending a
  draft directly from a presentation needs a complete review UI. Voice, files,
  memory, model setup, Vault, browser handoff and task or schedule edits stay
  on the computer to keep this release focused on text and read-only lists.
- No server, tunnel or credentials were provisioned. Live proxy streaming, device
  behavior, signed upgrades and screenshots need a paired phone.

## Build and verification

CI runs `testDebugUnitTest`. Runs with access to repository secrets use
`NOD_KEYSTORE_BASE64`, `NOD_KEYSTORE_PASSWORD`, `NOD_KEY_ALIAS` and
`NOD_KEY_PASSWORD`. The runner decodes the keystore to a temporary file, passes
its path as `NOD_KEYSTORE_PATH` to Gradle and deletes the file on exit.
Download `nod-signed-apk` for installation or `nod-signed-aab` for distribution.
Runs missing any secret (for example fork PRs) build `nod-debug-apk`. Invalid signing material
fails the release step. Keep signing files and credentials outside the repository.

**First signed install:** Android may require uninstalling a CI debug build once
because its ephemeral signing key differs. This clears the pairing and preferences.
Pair again after installation. Keep the same release key for subsequent updates.

Local SDK platforms 36 and 37 are present, but 37.2 and Build Tools 36.0.0
are missing. The sandbox blocked downloading Gradle 9.6.0 and the network approval
request failed. Full Gradle tests, Compose compilation, R8, signing and packaging
remain unverified pending CI. All 16 protocol and state tests passed using the bundled Kotlin compiler and
JUnit with temporary network/storage stubs for the repository. AAPT2 resource
compilation and a workflow shell check with dummy data and a simulated build also passed.
These checks do not exercise the Android runtime or generated serializers.

## Phone checklist

1. Install the APK, check icon and splash. Reject HTTP, a bad token and a wrong
   Host. Pair by QR, paste and manual entry across disconnects. Force-stop and
   reopen. Try a failing URL change, then a trusted replacement with the same token.
2. Switch System, Light, Dark, AMOLED and Material You. Verify persistence and
   legibility. Enable TalkBack and disable system animations. Check static poses,
   a single polite NeedsYou announcement and changing step text.
3. Watch **Idle** breathe and blink. Send a long request for **Thinking** before
   the first activity, then **Working** during tools or streaming. Check the pill
   appears only in those poses. Finish successfully to see **Done** for about
   three seconds. Trigger a question for **NeedsYou**. Disconnect the network for
   **Asleep**, restore it and tap Retry.
4. Check Markdown, reply, Stop, history, scrolling during streaming, foreground
   reconnect and a failed send retry. Verify one final copy per reply, including
   after reopening. Check unknown cards and presentation text fallback.
5. Double-tap a harmless approval, then try a separate decline. Verify one recorded
   decision, progress, a success haptic and a locked card after refresh. Test
   server rejection, concurrent desktop answers, single/multiple choices and custom
   text. Confirm payment and saved sign-in prompts offer no phone action.
6. Inspect task groups, steps and local times. Pull to refresh, check last schedule
   results and tap + for a focused “Schedule ” draft. Check live activity order,
   empty lists, offline messages and recovery. Disconnect and verify Welcome.
