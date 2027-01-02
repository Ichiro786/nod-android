# Changelog

## 0.19.8 (36)

- Pin, unpin, star or unstar a GitHub repository in chat or from the notification, when the question names it and asks for nothing else. Nod's missing tool details are stated on the card. Every other edit without details stays on the computer.
- Say which rule sent an approval to the computer instead of one generic message. Hidden content is never repeated.
- Count each waiting item once. A task and the card it waits on are one item. Similar requests each show and count, because details Nod withheld may differ.
- Explain why an approval can't be answered when Nod sent copies that don't match.
- Read older waiting approvals again on refresh, so settled ones stop asking. Show closed and working approvals as receipts.
- Post a waiting notification again when its request changes, so its buttons keep working.
- Stop showing an old timeout as a current model failure. Usage limits clear after a day, and a successful connection refresh clears earlier sign-in errors and outages for good.
- Show the computer's own reason when a send or answer is refused, and stop calling every server error unreachable.
- Show provider errors as readable lines instead of raw JSON, including schedule runs.

## 0.19.7 (35)

- Check account usage data and host analytics before sharing a site. Enable usage data in the dialog or remember a refusal until reset in Settings.
- Control Proactive work in Settings and Inbox. See quiet hours, reconnect guidance and host errors. Verify partial saves without resetting the switch.
- Reload proactive state on each visit and after returning to the app. If a save loses its reply, show what the host kept or say it is unconfirmed. Show budget pauses.
- Skip the site sharing prompt when the host cannot share.
- Search main and bot history for prepared links. Show the queue, feedback and snooze choices only where supported by the host.
- Search cached chat offline, retry failed searches and page through matches or older messages.

## 0.19.6 (34) — first public release line

- Full-ring Nod mark everywhere: launcher (light/dark/themed), splash,
  avatar, notification and Live Alert icons. No notch where the dot sits.
- Gemini Live direct voice calls with fetched models/voices, barge-in,
  transcripts in chat, and host-routed actions; on-device fallback.
- Android 16 / ColorOS 17 Live Alerts for Working / Needs you / Replied.
- Notification reply previews always shown; no lingering generic alerts.
- Adaptive chat bubbles that hug short replies.
- AGUI audit: date/time/color/rating chips, written responses, draft undo.

## 0.19.4 (32)

- Floating dock: pill nav truly floats 8dp under a one-bar composer, hides
  on scroll, composer drops to the bottom.
- Duet-style composer: dictation mic + live-call button morphing to Send.
- Model picker by swipe-up / long-press on the composer.
- Voice call stage with reactive Nod ring/waveform and ended-duration card.
- Avatar sheet close animation lands exactly on the header mark.
- Muse-style soft top fade; daily-agent completeness audit.

## 0.19.3 (31)

- In-app M3E approval cards for complete, safe, read-only approvals.
- Dynamic AGUI asks mapped to real host options; bounded agent cards.
- Rich notifications with previews, actions, and validated inline replies.

## 0.19.2 (30)

- Tappable, copyable link pills in chat; host-relative sign-in links open.
- Needs-you avatar: still centered ring, heartbeat ball in the middle.

## 0.19.1 (29)

- Profile photo picker that survives ColorOS; dark sheet contrast fix.
- Background continuation with completion notification.
- Retry-in-place without duplicate bubbles; distinct thinking/working motion.
- Browser handoff visible while streaming.

## 0.18.2 (27)

- Sidebar reorganization, bot switch/reorder, profile photo and name,
  stronger connection handling, themed splash with no white flash.
