# Android 0.12 audit of e9f5f52

## Evidence and limits

The supplied 1080 × 2376 recording runs for 47.89 seconds of video. A pixel-difference pass covered 5,719 decoded frames, with visual inspection on a 4 Hz contact sheet and timestamp samples. Positions below are approximate source pixels, measured at 1/6 scale. They describe this recording, not physical dp or frame timings on another phone. No PDF or OpenBot build was present. The comparison criteria below come from the owner's brief. No concept dimensions or OpenBot measurements are inferred. Static analysis traversed all 140 Kotlin source and test files. Detailed review concentrated on the affected paths. Neither the static inventory nor synthetic fixtures constitute live sign-off.

## Recording checklist

| Item | Evidence in seconds | Change and acceptance criterion |
| --- | --- | --- |
| 1 | 1–47 · flat dark rails around floating controls | Replace opaque root fills including the independent pairing and model roots. Give haze a real tonal source. Preserve a black AMOLED centre. |
| 2 | 2.2, 14–18, 42–45 · text at y 130–330 under three header islands | Lazy contentPadding only protects the very first item. Protect the viewport itself. Mask the scrolling edges and keep both ends reachable. |
| 3 | 4 · user x 240–1030, assistant x 156–1032 with another 96 px text inset | Remove the permanent 36dp avatar gutter, ease the 80% cap, lighten long answers and retain sender grouping. |
| 4 | 4–5 · inset dark quote x 294–984 | Replace the nested fill with an inherited-color accent. Parse inline emphasis, truncate after formatting and keep jump and unavailable states. |
| 5 | 5.2–9.6 · menu roughly 750 × 1220, behind-text visible through panel | Replace seven rows with grouped icon actions, preserve selection, finger position, outside/back and swipe dismissal. |
| 6 | 8.3–10.9 · disconnected reaction strip and single chip | Selected toggle, accessible names, spring, grouped search and tone variants. Render actual actors. Handle failed writes. |
| 7 | 11–45 · live dot pill plus activity and stop surfaces | Bottom stack begins near y 1600, consuming 33% before header. One status with details on demand. A reaction can wake a new turn. Check ownership before calling this stale. |
| 8 | 2–10 · provider error takes about 1140 px | Classify failure streams and failed turns. Never use provider prose for display, quoting, read-aloud, copy or share. Provide model recovery. |
| 9 | 19.5–26 · teal wrapped identity and exposed account address | Short local identity, labelled status, tonal grouped rows, no account address in summary. |
| 10 | 36.4–39.7 · identity repeated, recent chat has no timestamp | Give shortcuts counts and groups. Use safe local recency only. Keep drawer drag. |
| 11 | 33.8–35.4 · plain attachment popup, detached mic and navigation | Join controls, preserve model picker, caption, voice, files, vault, clear confirmation, and reserve IME once. |
| 12 | 45.8–47.9 · offline panel masks older rows | Show compact connection state and progress with retry and server change. Recheck a cold launch offline. |

At 21.8, 24.3, 28.8 and 30.8 seconds controls from two destinations are visible simultaneously. The transition timing in NodMotion alone cannot protect a transparent destination during predictive back. Test slow drag, cancellation, and rapid switching separately. OpenBot quality checks are continuous stream identity, context retained during popouts and sign-in, immediate saved content and usable portrait takeover.

## Source surface inventory

The baseline uses Geist body and labels, Roboto Flex headings, 8/12/16/24/28dp shapes, 16dp side margins, 24/6dp grouped corners and 32dp sheet tops. Shared WorkRead retains a result only while composed, skips offline fetches and can leave a null result looking like perpetual loading. WorkSheet forces full expansion. WorkError hides retry while offline. Apply these findings to every consumer below. Unrecorded entries are source findings.

| Entry points, overlays and states | Findings and checks |
| --- | --- |
| Welcome, scan, manual, pair-link review, replace, probe, model onboarding | Separate opaque roots. Preserve secure edits, denied scanner fallback, keyboard access, cancellation and saved setup. Avoid tinted scanner text with insufficient contrast. |
| Chat, bot switcher, search, create/edit/remove, mentions, pass and phone offer | Check empty suggestions, loading history and cross-bot jumps. Keep explicit identity pins. Preserve confirmation on deletion, offer only advertised channels. |
| Bubble, reply swipe, reaction picker, selection, attachment preview, recording and speech | Keep threshold haptic, tone picker, selection and bounded media. Check display at 200% and IME. Keep private payment turns out of menus. |
| Brief, suggestion rail, choices, approval prompt and receipt, payment, sign-in and browser handoff | Preserve structural authorization. Unknown or incomplete action goes to computer. Verify multi-select, closed, conflict, offline, secure surface and cancellation. |
| All sixteen presentations, image, rows, code, seats, charts, maps, service links | See CARDS.md. Verify missing assets and unknown versions, horizontal overflow, sparse plots, external link consent and nonvisual labels. |
| Tasks Today/All/Scheduled, search, add menu, detail, rename, model, commands, stop, schedule draft | Teal empty state at 28.5. Retain task row grow origin, cached list and distinct load error. Long step labels and FAB clearance need scaling checks. |
| Schedule editor, timing menu, preview, ideas, history, delete and run controls | Preserve revision, time zone, skip and DST validation. Check conflict and dual run taps. |
| Activity, usage, inbox, filters, export, statement, vault activity, limits | Spend card loads after inbox at 30.5, moving controls. Keep incomplete costs explicit. Exports need deliberate sharing. |
| Trust, notes, search, archive, edit, import, rules, vault list, add and import | A biometric write gate alone leaves metadata visible. Keep secrets out of saved state, require identity checks, test app-switch. |
| Skills, learned, added, history, archive, local import, preview and review | Dense sheet stacks. Keep digest binding, bounded text, retry and deletion confirmation. |
| Apps, catalog, MCP, discovery, account sign-in, cancel and disconnect | Check empty and reconnect states separately. Protect callback text. A stored account need not be usable. |
| Channels, Telegram QR, WhatsApp pairing and cloud form | Preserve timed expiry, field checks, reconnect and explicit removal. Never cache QR or secrets in a transcript. |
| Model overview, provider search, key/workspace, OAuth, accounts, selection, backups, schedule routes, pricing and effort | Separate chrome and error handling. Keep pending sign-in encrypted across switching. Use only advertised efforts. |
| Browser, login save, computer permissions, keep-out and Chrome controls | Require exact waiting turn and secure viewer. Check landscape letterboxing, keyboard, stream loss, input coordinates and hand back. |
| Artifacts, sort/type, detail, versions, Save copy, Markdown, PDF, media, table and revision editor | Teal empty flower at 40.5. Respect read-only complex workbooks, upload/download bounds and revision conflicts. |
| Settings, appearance, regional choices, server change, disconnect, privacy, feedback and prepared content | Initial summaries flash placeholders, repeated fetches and clashing tertiary color. Ensure long translations wrap within rows. |
| Notifications, quiet hours, prompt, alert review, pause, voice and preview | Distinguish checks from push. Check permission denial, notification replay, local voice absence and playback lifecycle. |

## Host and security

[Static route and field index](HOST-0.11.2.md) covers 180 literal direct registrations, the interpolated provider webhook and four method/path pairs on route objects. The follow-up type index matches member names inside TypeScript declarations and response objects. Its local state section separates Android-only values. A match does not verify runtime semantics. SerialName maps last4Raw to last4 and timingLabel to when. Discovery shorthand localAddress and authorizationUrl are in server/discovered-connections.ts. No new speculative payloads. See PARITY.md for unverified families.

- shared/contracts.ts L9–72 gives attachment size, actor, reaction, reply and interaction fields. server/app.ts L742 accepts a single nullable reaction and can wake the agent. server/thread.ts L1990 and L2067 tie failure streams to turns. The two old verbatim-error tests actively protect the recorded defect.
- shared/files.ts caps files at 90 MiB. server/audio-messages.ts L108 caps audio at 25 MiB. Keep the client's conservative 24 MiB recorder ceiling. Browser frames are a separate bounded binary transport. No arbitrary remote shell.
- Preserve user confirmations and Keystore custody. Verify thread, clear timestamp, bot and idempotency key before replay. No notification payload may authorize an approval. Never synthesize host fields for fast mode, MCP grants, or a per-phone token revoke endpoint.

## Performance and accessibility budget

Measured in source before changes. Shell strips token text, SSE batches for 16 ms, Markdown refreshes at 100 ms, a full body per refresh. Stable keys alone do not prevent replacement of the streaming subtree. Chat history is memory-only, summaries encrypted, active list refreshes fetch all work, and each busy event resets a coroutine. Keep avatars static in long lists and bound image memory by bytes. Benchmark process start to first saved row, long-history scroll and streaming frame percentiles at 90/120 Hz with the same device, theme and data. No Android runtime is attached. No measured latency or jank claim.

Check 48dp action bounds and independent focus, semantic names for custom drawings, status announcements, contrast over both gradient ends and black, 200% text, TalkBack order, animation scale zero, and predictive back with keyboard and sheets. Exercise at 320dp width and on a tablet. Tests cannot establish physical gesture feel.

### Candidate palette check

The source colors in NodTheme.kt were converted from sRGB to relative luminance. For background text, the table gives the minimum contrast across the solid base and each independent radial center from Backdrop.kt, using standard alpha compositing. This is a static sample. It excludes dynamic color, crossed gradients, image content, actual haze output, disabled states and the display color profile.

| Theme | onPrimary on primary | onSurface on background | onSurfaceVariant on background | primary on background |
| --- | ---: | ---: | ---: | ---: |
| Pink light | 7.21 | 13.32 | 7.21 | 5.59 |
| Pink dark | 7.97 | 10.29 | 7.79 | 7.79 |
| Pink AMOLED | 7.97 | 14.05 | 10.64 | 10.65 |

These samples exceed 4.5 to 1 for normal text. Test the remaining states on hardware.
