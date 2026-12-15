# Phase 2 · Chat and bots · 0.5.0 (5)

## Delivered

- Main chat opens by default. Use the header menu for Chats and Search chat. Switching reloads the selected history, clears transient composer state and scopes activity, verification, streams, replies, choices, uploads attached to messages, Stop and subsequent pages. Removing the active bot returns to Nod.
- Create a named bot with an optional model. Edit its job, instructions, name or model after creation. Removal requires confirmation and warns about schedules and workspace retirement.
- Local date separators, a morning brief from delivered schedule runs, server suggestions and starter chips. Chips fill an empty composer for review. The floating Review action jumps to a pending decision or opens Tasks. Tap an assistant response for Reply and emoji reactions. Tapping the selected emoji removes it. Nod can start work on a reaction, so reactions are disabled during pending decisions.
- The document picker uploads one file at a time before sending. Remove the chip to omit the file. Nod expires unused uploads. Voice recording requests microphone permission on demand. Cancel or backgrounding discards an active recording. Send transcribes and posts in one request. An uncertain result prompts a chat check before retrying.
- Items, compare, schedule, facts and image cards use the original message alongside structured content. Unsupported and malformed cards fall back to the message or a computer notice. Images load by UUID from the paired origin with redirects disabled. External picture URLs are ignored.
- Approval cards show the actual app, channel, question, fields, draft and work title when present. The primary label follows the action, including “Yes, reply”. “Skip this step” submits a negative answer using the server’s label. “Stop the task” requires a matching task. Existing deterministic answer IDs and submission locks remain. Slack replies require the exact app, a known title, a channel and a complete body. Truncated recipient lists and mismatched app names fail closed.
- Package, signing configuration, pairing, Keystore storage, appearance and avatar implementations remain unchanged.

## Deferred and limits

- **Edit** cannot mutate a pending approval in v0.10.16. Only a boolean decision is supported. Ask Nod for a revised draft separately. There is no individual task Stop for an unlinked approval. No invented source attribution or controls.
- Payments, saved sign-ins, vault actions and ambiguous approvals stay on the computer. This includes schedule approvals with empty app and slug because MCP and saved sign-in actions share those identifiers and the server can override the title. The phone cannot inspect the original action. Matching is intentionally conservative and can suppress ordinary messages mentioning sensitive topics.
- The schedule list omits the default key and the initial onboarding brief. Recurring briefs are identified by “morning brief” in the title or prompt, then linked by run message ID. The first brief uses the server’s known run title and a matching chat message. Renamed or translated briefs without these signals remain normal messages. Only the latest 100 runs plus schedule last runs are fetched.
- No separate transcription preview exists. Android records AAC/MP4. One attachment or one recording per send. Large files can hit proxy limits. The inline image preview caps encoded input at 8 MiB and uses sampled Android bitmap decoding. Unsupported formats use alt text. Other presentation families, interactive maps, artifact management and full link actions remain outside the five Phase 2 renderers.
- Search displays up to 50 server snippets. Navigation to surrounding history, persistent per-bot drafts, custom avatar uploads and automatic upload renewal are outside this implementation. The server picks bot avatars. The switcher uses initials.

## Concept fidelity checklist

Implementation review only. Device comparisons remain pending.

| Concept | Screen treatment |
| --- | --- |
| 01 | Chat stays home with the four floating destinations. |
| 02 | Existing pink, teal, Geist, Geist Mono, stretched Roboto Flex, 28 dp cards, 32 dp sheets and compact chips. |
| 03 | Centre living avatar and work pill use the active chat. Six existing poses retained. |
| 04 | Welcome unchanged. |
| 05 | Pairing, QR and manual connection unchanged. |
| 06 | Existing model setup retained. Bot editing reuses the connected model picker. |
| 07 | Light chat uses the brief card, date labels, suggestions, asymmetric user bubble, Nod mark, frosted Review and composer, plus, mic and up arrow. |
| 08 | Dark chat uses the same components with themed roles, including AMOLED and Material You. |
| 09 | Rounded approval panel, app mark, Needs your nod chip, emphasized question, inset draft, mono origin, primary and connected secondary actions. See limits above. |
| 10 | Computer notice only for private entry and payment. |
| 11 | Review can open the active chat’s task list. |
| 12 | Existing task detail retained. Linked approvals support task-specific Stop. |
| 13 | Scheduled stays inside Tasks. Runs supply the chat brief. |
| 14 | Existing activity list follows the active chat. |
| 15 | Trust and Memory unchanged. |
| 16 | Vault unchanged. No new secret access. |
| 17 | Apps and channels unchanged. |
| 18 | Settings and appearance unchanged. |
| Chats, bot editor, search | Rounded sheets over the existing shell, pink selection, shaped initials, emphasized headings, themed fields and confirmation for removal. |

## Verified API contracts

Read-only Nod tag nod-v0.10.16, commit b90b956. Paths below are relative to src/. All requests use the existing paired client.

| Request | Payload and source |
| --- | --- |
| GET /api/state and /api/events | Main messages, bots, turns, pending IDs and verification. SSE refresh, activity and bot-scoped deltas. server/app.ts:83–119,232–284,551–661,1223–1298. |
| GET /api/messages and /api/bots/:id/messages | before and beforeId, plus threadId for main. Returns messages and hasMore. server/app.ts:722–784. |
| GET /api/messages/search | Encoded q of 1–200 characters, optional botId. server/app.ts:662–704. |
| POST /api/messages/:id/reaction | reaction is one emoji or null. server/app.ts:785–800, shared/emoji.ts:1–9, server/thread.ts:1469–1549. |
| POST /api/messages | text, attachmentIds, clientMessageId, threadId, chatClearedAt for main or botId for bots, optional replyToMessageId. approvalAnswer contains approvalId and approved. questionAnswer contains choiceIds and/or custom. server/audio-messages.ts:22–43, server/app.ts:1116–1210, server/thread.ts:880–895,983–1090, web/pages/chat.tsx:2728–2742. |
| Approval rendering | server/app.ts:103–119,260–275, server/action-presentation.ts:6–77,289–313,361–395, web/components/action-card.tsx:178–240. |
| POST /api/interactions/:id/select | optionIds for open, pure selections. server/app.ts:819–869. |
| POST /api/thread/stop and /api/tasks/:id/stop | Empty object for main or task stop. Thread stop takes botId for bot chat. server/app.ts:1211–1222, server/tasks.ts:1137–1146. |
| GET /api/tasks, /api/schedules, /api/schedule-runs?limit=100 | Task and schedule arrays, paginated runs with delivery IDs. server/tasks.ts:1064, server/schedules.ts:54–70,121–126,269–289,827–870,1117–1152,1659,1708, shared/morning-brief.ts:1–8. |
| POST /api/uploads | One multipart file, 90 MiB maximum, returns an artifact. server/app.ts:510,1299–1303, server/artifacts.ts:276–286, shared/files.ts:1. |
| POST /api/messages/audio | Multipart file of type audio/mp4 plus message JSON string with clientMessageId and threadId. Maximum 25 MiB. server/audio-messages.ts:78–145,208–308. |
| GET /api/artifacts/:id | UUID, image bytes only. server/app.ts:1355–1378. Cards and suggestions follow shared/presentation.ts:31–37,187–204,227–307,377–510,619–625 and shared/onboarding.ts:104–119. |
| POST /api/bots, PATCH and DELETE /api/bots/:id | Create with name and optional model. Patch name, job, instructions and changed model. Delete without body. server/bots.ts:31–39,96–145,203–246,315–377, shared/bots.ts:36–70. |
| GET /api/models | Reused connected model picker. Model selection includes connectionId, modelId, effort. server/models.ts:79–85,1561–1592,1899. |

## Phone tests

1. Install the signed update over 0.4.0. Verify pairing survives, cold start opens Nod and all appearance modes retain the avatar, header and nav. Check large text and the keyboard on a narrow phone.
2. Compare light and dark chat with pages 07 and 08. Test no schedule, paused schedule, a real delivered brief, date changes, filling a draft, scrolling during streaming and Review on a pending card.
3. On disposable test tasks verify safe Slack reply, Skip and task-specific Stop separately. Check repeat taps, stale answers and lost network. Verify no affirmative control on payment, sign-in, vault, unknown, truncated or unlinked ambiguous requests.
4. Pick, cancel, remove and send a file. Retry a failed send. Check oversized files and denied access. Deny microphone permission, then allow it. Cancel, background and send separate clips. Verify transcript, missing transcription setup and offline behavior.
5. Exercise all five card types, a broken image, an external URL and unknown JSON. Search both chats, tap a reply to react, remove the reaction, and confirm changes after refresh.
6. Create two bots, edit name, model, job and instructions, switch during streaming, load older pages and stop one bot. Verify no cross-chat replies or payment prompts. Cancel removal, then remove a disposable bot and confirm fallback to main.

## Verification

- 33 JVM tests passed with the cached standalone Kotlin compiler, Android platform jar, Kotlin serialization runtime, JUnit and temporary transport signatures. This exercises protocol, repository state, cards, bot payloads, model logic and approval guards. The separate generated-serializer fixture in ChatWireTest requires the Gradle serialization plugin and awaits CI.
- Kotlin syntax parsing and Android resource compilation passed. Standalone resource linking could not resolve AndroidX splash-screen attributes without the dependency.
- The requested Gradle test and assemble command could not download Gradle 9.6.0 in the sandbox. The elevated request failed. The available platform is 37.0 and the project requests 37.2. CI must verify Compose, OkHttp, serialization and the complete Android build. No live device or tunnel run.
