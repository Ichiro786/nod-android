<p align="center"><img src="docs/assets/banner.svg" alt="Nod for Android" width="100%"></p>

<p align="center">
  <a href="https://github.com/Ichiro786/nod-android/actions/workflows/android.yml"><img alt="Android CI" src="https://github.com/Ichiro786/nod-android/actions/workflows/android.yml/badge.svg"></a>
  <img alt="Version 0.19.6" src="https://img.shields.io/badge/version-0.19.6-ff9ebc">
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3ddc84">
  <img alt="Kotlin Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff">
</p>

**Nod for Android** is an unofficial, native Android client for
[Nod](https://github.com/n8n-io/nod), n8n's open-source personal agent. Your
self-hosted Nod server runs the agent; this app is the polished phone remote
for it: chat, approvals, browser handoffs, voice calls, tasks, memory, vault,
models, and proactivity, designed feel-first with Material 3 Expressive.

> The Nod name and logo belong to n8n. This project is independent of n8n.
> It targets Nod **v0.11.4** (v0.11.2 servers still work) and Android **8.0+**.

## Highlights

- **Feel-first chat** — streaming Markdown, swipe-to-reply, long-press blur
  popout with reactions and emoji, queued follow-ups, steering, retry-in-place
  (one bubble, no duplicates), tappable link pills, adaptive bubbles, and a
  nine-pose living avatar (thinking, working, listening, needs-you heartbeat…).
- **Floating dock** — one-bar composer with dictation mic and live-call button
  that morphs into Send as you type; the pill nav floats, hides on scroll, and
  returns on idle. Swipe up or long-press the composer for model & reasoning.
- **AGUI in chat** — agent questions render as native controls: switches,
  segmented pills, toggle chips, sliders snapped to real host options,
  date/time/color/rating chips, and bounded agent-generated cards. Malformed
  cards degrade to inert text, never to unsafe actions.
- **Approvals that respect you** — complete, safe, read-only approvals
  (including MCP) can be approved in-app; credential, payment, sign-in, and
  ambiguous requests stay on your computer. Biometric vault and payment sheets.
- **Rich notifications + Live Alerts** — reply previews, Approve/Decline, and
  validated inline replies from the lock screen; Android 16 promoted ongoing
  notifications surface Working / Needs you / Replied as a live activity
  (ColorOS 17 Live Alerts included, OEM permitting).
- **Gemini Live voice calls** — optional, with your own Google AI Studio key:
  direct audio-to-audio talk, fetched models and voices, barge-in, transcripts
  mirrored into chat, and actions routed through your Nod host so tools work.
  No key? Honest on-device speech fallback.
- **Browser work, visible** — live browser cards while streaming, handoff and
  takeover through the verified Browser pane.
- **Background continuation** — replies keep streaming after you leave the app,
  with a completion notification when they're ready.
- **Everything else** — bots and delegated tasks, apps/channels, schedules,
  memory and trust controls, skills, artifacts, spending and Activity,
  model/provider management (including OpenAI-compatible endpoints),
  light/dark/AMOLED/Material You themes, and reduced-motion support.

## Screenshots

<p align="center">
  <img src="docs/screens/after/chat-working.webp" width="24%" alt="Chat">
  <img src="docs/screens/after/cards-approval-dark.webp" width="24%" alt="Approval card">
  <img src="docs/screens/after/tasks.webp" width="24%" alt="Tasks">
  <img src="docs/screens/after/settings.webp" width="24%" alt="Settings">
</p>
<p align="center">
  <img src="docs/screens/after/drawer.webp" width="24%" alt="Sidebar">
  <img src="docs/screens/after/trust-vault.webp" width="24%" alt="Vault">
  <img src="docs/screens/after/activity.webp" width="24%" alt="Activity">
  <img src="docs/screens/after/amoled-chat.webp" width="24%" alt="AMOLED chat">
</p>

## Pair your phone

1. Run Nod in **self-hosted server mode** and configure a model. The desktop
   app's local-only mode cannot accept a phone connection; your computer needs
   to stay online.
2. Set `NOD_PUBLIC_URL` to the HTTPS origin your phone can reach (for example
   `https://nod.example.com`), keep `NOD_AUTH_TOKEN` enabled, restart, and
   confirm Nod opens from the phone.
3. In the app, tap **Start nodding** to scan a privately generated QR code, or
   **Connect to a Nod server** and paste a pairing link:

   ```text
   nodpair://v1?u=https%3A%2F%2Fnod.example.com&t=<NOD_AUTH_TOKEN>
   ```

4. The app verifies `/api/session` before storing the pairing encrypted with
   an Android Keystore key.

The token and QR grant full owner access: never share them or put them in
screenshots. **Disconnect** removes the local pairing; if the phone or token
is lost, rotate the server token and pair again.

### Cloudflare Tunnel

Route a stable HTTPS hostname through cloudflared to `http://127.0.0.1:4310`,
keep the port on loopback, match `NOD_PUBLIC_URL` exactly, and allow streaming
on `/api/events`. A public hostname exposes the agent to the internet:
restrict access and rate-limit authentication. The app uses bearer auth and
cannot complete a browser-based access challenge.

## Build

JDK 17, SDK Platform 37.2, Build Tools 36.0.0. Set `ANDROID_HOME` or
`local.properties`, then:

```sh
./gradlew testDebugUnitTest assembleDebug
```

CI builds and tests every push and pull request, and produces signed release
artifacts (universal + arm64 APK, AAB) when signing secrets are present.
See [PR notes](PR-NOTES.md) for signing and phone checks.

## Documentation

| Doc | What's inside |
| --- | --- |
| [Parity](docs/PARITY.md) | Host compatibility and feature parity |
| [AGUI](docs/AGUI.md) | Dynamic asks, cards, and their safety bounds |
| [Cards](docs/CARDS.md) | Presentation card schema |
| [Browser](docs/BROWSER.md) | Browser pane, handoff, takeover |
| [Live Alerts](docs/LIVE-ALERTS.md) | Android 16 / ColorOS 17 live activity |
| [Perfect audit](docs/PERFECT-AUDIT.md) | Daily-agent completeness audit |
| [Changelog](CHANGELOG.md) | Release history |

## Status

`0.19.6` is the first public release line: feature-complete against the
v0.11.4 host for daily personal-agent use, with a small set of host-blocked
items capability-gated until Nod's host advertises them (see
[Parity](docs/PARITY.md)). Device feel is the verdict; reports with
screenshots or video are gold.

Geist, Geist Mono, and Roboto Flex are bundled under the SIL Open Font
License 1.1; see [licenses](licenses/).
