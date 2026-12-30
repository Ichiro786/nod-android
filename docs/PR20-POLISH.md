# PR #20 · Android 0.16.0 (23)

See [the feature register](PARITY.md), [the host API inventory](HOST-ROUTES.md), [card targets](CARDS.md) and [browser controls](BROWSER.md). Build 23 uses the existing app ID and release workflow. No change to keystore configuration.

![Optional campaigns, conversation controls and gated features at phone width](screens/pr20-parity.webp)

These are Robolectric fixture captures, not a live Nod account. `SecondaryShots` covers the three panels. Review device-only checks separately. `HostExtensionsTest` and `BrowserAgentTest` supply capability-positive and capability-negative cases without claiming server availability.

**Motion compared with `e49a315`:** The spend breakdown now opens for additional receipt data with the same spatial and effect specs. The microphone reads real levels from PCM instead of the previous AAC encoder and retains the same morph and haptic transitions. No deletions of the navigation pill, frosted chrome, predictive back, swipe reply, long-press blur, reactions, avatar orbit, poses or dancing dots. The supplied adaptive ring and dot, high-contrast backing, reduced-motion behavior and pose previews are retained.

## Historical review, superseded by build 23

### Android 0.14.0 (20)

Continues `c368d4f` on `claude/gifted-dirac-6fudb3`. No application ID or signing configuration change. No merge or deployment.

## What changed since the phone recordings

- **Identity:** the supplied ring and pink dot override the older concept face. Android foreground, monochrome mask, splash, notification, welcome, loading, header, empty states and main-chat identity use the mark. Dark surfaces get a light backing. Android tints monochrome assets. The ornamental shapes on initials and task categories are not alternate Nod logos.
- **Motion:** Settings → Nod in motion previews idle, thinking, working, listening, speaking, needs you, done, error and asleep. This is a preview, not an override of live status. The run drives the header except while recording or reading aloud. The mark respects disabled animation and lifecycle, and history has no looping avatar per row.
- **Chat:** wider, grouped tonal bubbles on both sides, the same surface during streaming and after save, a dock fade, and more room for typing. The 48 dp sparkle exposes model and health to accessibility services and opens the full model and reasoning sheet. Mic press, capsule, real audio levels and send arrow use one transition. Cancel restores the mic, with separate feedback for start and stop.
- **Attachments:** the recordings show an exit to the launcher, not an exception trace. Guarded permission, settings, system photo, document and camera launches. A failed launch stays in the sheet. Photo/video grants are rechecked separately, valid items survive unreadable siblings, repeated provider rows no longer create duplicate grid keys, and a repeating page terminates pagination. Empty, partial, denied and error paths retain alternatives. No new permission or host access.
- **Drawer:** cached search, status filters, a pinned rail with View all for multiple pins, bot shortcuts, recent chats and paired-server controls. Long-press previews the chat with contextual actions without navigating. The pin and close targets remain separate.

## Evidence and inherited scope

0.13.0 above, 0.14.0 below: chat, pinned drawer and picker recovery. Rendered with the fake host at phone width.

![Before and after: chat, drawer and media access](screens/polish-comparison.webp)

[OLED, sidebar peek, all nine poses, model sheet, message popout and selection tray](screens/polish-detail.webp)

[Concept screen and component inventory, plus original failure analysis](REWORK.md) · [Host contract](PARITY.md) · [PR checks and artifacts](https://github.com/Ichiro786/nod-android/pull/20/checks)

The earlier phases on this branch already cover run reconciliation and timeout, model health, redacted error cards, single-destination navigation, offline queue, host-backed Tasks, Activity, Trust, model setup, apps and channels. This pass builds on them, not a second set of state owners. The host contract is unchanged.

- Compare [0.13 chat](screens/after/chat-idle.webp), [drawer](screens/after/drawer.webp) and [picker](screens/after/picker-light-rationale.webp) with the current `nod-screens-<run number>` artifact. These are **fake-host Android renders**, not owner data or physical-device captures. The workflow retains frames for seven days. Download `nod-signed-apk` for the phone, not the AAB or the debug fallback.
- Frame index: `avatar-*`, `chat-*`, `dark-chat`, `amoled-chat`, `voice-listening`, `drawer-*`, `picker-*` (including opening, blocked, partial, peek, upload failure and back), `long-press`, `reaction-*`, `nav-rapid-*`, `nav-back-*`, `failure-*`, `run-*`. Concept surfaces: `setup-*`, `cards-*`, `tasks*`, `task-*`, `activity*`, `trust-*`, `apps*`, `models*`, `artifacts`, `settings*`.
- `MediaPickerTest` injects an activity registry that throws on Continue and the fallback picker, checks Files and the draft after Back, and exercises duplicate rows and grant loss. `HomeShots` covers drawer filtering, peek, the compact model control and voice cancel. `NodLogoTest` and avatar fixtures cover the new identity and audio precedence.
- **Motion diff vs `c368d4f`:** retained floating pill, frosted chrome, IME tracking, composer growth and send/stop, swipe to reply, predictive back, message popout, reactions, emoji, drawer and picker springs. Replaced the face drawing and moved animated status out of the message gutter. Bubble corners still spring. The drawer reuses the glass popout. The dock fade adds no blur pass. Frame inspection is not a refresh-rate benchmark.

## Device checks still needed

- [ ] Install the signed update over 0.13.0. Check retained pairing, themed launcher, splash, light/dark/OLED, TalkBack, font scaling and animation scale zero.
- [ ] On the recording phone try Continue, denial, limited selection, revocation, system picker, Files, camera, video, zoom, multi-select, send and failed-upload retry. If the launcher exit recurs, collect an exception trace with personal content redacted. No OEM trace was supplied, so the precise device trigger remains unconfirmed.
- [ ] Record, cancel, send, read aloud, and check actual mic amplitude and haptics. Exercise a broken model, Switch, Retry, Stop, dropped connectivity and recovery. Check Activity spend against the paired host.
- [ ] Rapidly switch tabs and settings, cancel predictive back, peek a pinned chat, swipe to reply, long-press, react and search emoji. Profile long chats, picker scrolling and blur on a high-refresh device. No physical phone or live host was connected here.

## Deferred, with blockers

- Host v0.11.4 supplies no Wi-Fi discovery advertisement, granular approval provenance, itemized purchase or phone-payment contract, or active-task pause route. Payments remain status-only. Live view requires a bound browser. Missing model/schedule prices are not inferred.
- GCP host update, re-pair and live smoke require host access and owner participation. Firebase push requires project credentials. Named tunnel, Cloudflare Access, token rotation and live OAuth require the respective accounts and configuration. Signing-key Drive backup requires an approved private destination and key custody. Release preparation and deployment are outside this unmerged PR.
