# PR #20 · Android 0.18.1 (26)

Fixes from the review of `d8a23d3`.

- **Voice sends:** the avatar swipe stays locked while a clip records, uploads or transcribes, not just while the meter runs. The check repeats at release, so a send started mid-gesture is safe too. A locked swipe no longer counts as a tap that opens the agent sheet.
- **Slow links:** chat, message and task snapshots no longer have a 12 s total limit. They fail after 12 s without any data, with the same 6 s connect limit and recovery.
- **App logos:** Jira, Asana, Trello, Zoom, ClickUp, Supabase and GitHub marks ship offline. Other provider SVGs can use linear gradients, inline fill styles, basic transforms and short hex colors. Art that can't be drawn is cached as a miss and tried again when that expires. Mostly dark logos get a light plate on dark themes.
- **Motion and feedback:** a reordered bot springs from where it was dropped into its slot. The swipe haptic fires on crossing the commit point, once per gesture.
- **Sidebar and profile:** the search hint names only what it searches. Closing the profile sheet or leaving Settings no longer cancels a photo or name save.
- **Animation deletion check from `d8a23d3`:** no motion removed. The reorder settle is new, and the swipe keeps its existing springs.

Regressions: `BotSwitchShots`, `SnapshotTimeoutTest`, `ProviderLogosTest`, `LibraryIconTest`, `ProfileShots` and `HomeShots`. Haptic feel, real microphones and slow mobile links still need a phone.

## Previous build · Android 0.18.0 (25)

### Launch and motion

- The supplied 5.52 s recording shows two openings. Sampling at 10 fps, the full-frame mean RGB level (0–255) reaches 230 and 226 around 0.7 s and 3.9 s, then settles at 23 in chat. Both flashes start while the launcher is expanding the mark, before Compose. The old splash used `#F1F1F1` day and night.
- The launcher and default starting window now use a muted rose or dark backdrop, a contrast-matched Nod ring and the same pink dot. On Android 12+ Nod asks Android to remember the launch theme, including explicit Light/Dark, AMOLED and wallpaper neutrals. System variants still change with the device while the process is stopped. The first start after upgrading from 24, and pre-12 platform starting windows, use device day/night resources before the app can read preferences. A launcher can also cache or recolor the adaptive icon independently.
- The app window takes the resolved Compose background, including true black. Launch waits for a committed pairing, setup or navigation screen, not a server round-trip. The mark eases back with a 220 ms fade over the app. Animation scale zero skips this exit. Tab width and fill now update in measurement and drawing without recomposing the row every tick.
- **Animation deletion check from `8ced84b`:** the pill still uses both existing springs, selection haptics, glass and slide/fade. Predictive back, swipe reply, long-press blur, reaction controls, composer morph, dots pill, pink orbit and all nine avatar poses are intact.

### Verification

`LaunchThemeTest` resolves and draws the actual Android resources. In `launch-day.png` and `launch-night.png` rows are System, Light and Dark. Columns are default, AMOLED, dynamic and dynamic + AMOLED. The phone fixtures also check that each startup path releases the gate. These are not device launch recordings.

On a phone, upgrade over build 24, then try force-stop and relaunch, Recents, a pairing link and offline resume. Test opposite device/app modes, toggle device night mode while Nod is stopped in System, repeat with AMOLED and Material You, then disable animations. Check the status and navigation bars and first chat frame at high refresh. Also try rapid tabs, cancelled predictive back, swipe reply and reactions under the frosted chrome.

## Previous build · Android 0.17.0 (24)

Target: Nod `nod-v0.11.4` (`06ac45b`). Install the `nod-signed-arm64-apk` artifact from [the PR checks](https://github.com/Ichiro786/nod-android/pull/20/checks) on a 64-bit ARM phone. The universal `nod-signed-apk` and bundle remain available. Same package and release key. No host deployment or merge.

### What to try

1. Record a voice message. The 16 kHz PCM microphone feeds a single peak envelope shared by the mic morph, scrolling waveform and listening pose. The 64 ms sample cadence is independent of frame rate. A bounded circular history interpolates in drawing, not layout. Silence keeps its baseline. With animation scale zero, the recording shows elapsed time and a static hint instead. Cancel and Send remain separate.
2. Open the frosted sidebar. Search, filters, pinning, long-press previews and the machine footer work from existing local data. Recent chats now reflects visits, not the whole directory. The **Workspace** shortcuts are Apps (including channels) and Artifacts. Neither is in the bottom pill. Tasks, Activity and Trust stay in the pill only.
3. Tap the top-right profile, then edit the profile or use Server → Machine name. Clear the alias to restore the hostname. Choosing a picture stores a private crop, not a link to a file or a remote upload. See [local identity and the proposed Google contract](PROFILE.md). Stock Nod has no Google owner login. No integration or model-provider login is used as a substitute.
4. Use **Bots → View all**. Drag a handle or use its Move up/down accessibility actions. The encrypted drawer record stores IDs on drop. The order ignores stale and duplicate IDs, appends new bots, and stays independent of pins and visits. Lift the center chat avatar about 20 dp to move through that order and back to Nod. Reverse before release to cancel. Tap still opens the agent sheet. A recording or attachment tray disables the shortcut. Text drafts stay in memory per pairing, bot and thread.
5. Check Apps, channels, setup and discovery. Sixteen stock service marks ship offline. Other icons come from validated paths on the paired host or the two Composio logo endpoints allowed by the host, with bounded decoding, coalesced requests and per-pairing cache entries. The separate provider client never receives a pairing token, cookies or referrer and follows no redirects. It accepts slug-matched logo URLs and a limited static SVG subset. Missing, invalid or unsupported images fall through to a connection icon, server mark or initial.
6. Interrupt a reply, switch networks, then resume. The host writes a keepalive comment every 15 seconds. Android isolates SSE, pings HTTP/2, bounds silent reads, backs off with jitter, and rechecks state independently when events fail. A slow task list no longer holds the next chat snapshot. Only successful snapshots establish connection health. An authorization rejection does not enter the retry loop. No automatic transport replay of mutations.

### Evidence and limits

- Regressions: `VoiceMeterTest`, `ListeningShots`, `HomeShots`, `BotOrderTest`, `BotSwitchShots`, `ProfilePreferencesTest`, `ProfileShots`, `HostExtensionsTest`, `LibraryIconTest`, `AppImageTest`, `ProviderLogosTest`, `EventTransportTest`, `HostRecoveryTest`, `OfflineSendTest` and `ReopenTest`. The screen artifact uses a fake host. Check `listening`, `voice-listening`, `drawer-amoled`, `drawer-order`, `drawer-peek`, `local-profile`, `apps` and `reply-dots-task`.
- **Animation deletion check from `9b0a8a8`:** inspected removed lines in `git diff 9b0a8a8 -- '*.kt'`. The header keeps the same `NodAvatar` and agent clock inside the sliding handoff. The frosted recording row moved to `RecordingPill`, and mic interpolation still uses the motion scheme. The navigation pill, predictive shrink, swipe reply, blur popout, reactions, three dancing dots, orbit and nine pose implementations are intact. Tool progress assertions now read accessibility descriptions rather than requiring text in the dots pill.
- Physical checks remain: install over build 23, microphone levels and latency, 120 Hz frame pacing, large fonts and TalkBack, photo picker grants, and Wi-Fi/mobile handover on a real paired host. Screens and simulated events cannot establish these results.

## Historical review · Android 0.16.0 (23)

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
