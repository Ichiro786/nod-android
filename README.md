# Nod for Android

An unofficial native Android client for [Nod](https://github.com/n8n-io/nod).
The Nod name and logo belong to n8n. This project is independent of n8n.

The app connects to your self-hosted Nod server. Your computer runs the agent and
needs to stay online. This client targets Nod **v0.11.2** and Android 8.0 or newer.

## 0.12.0 candidate

The [recording audit](docs/AUDIT-0.12.md), [host source index](docs/HOST-0.11.2.md)
and [phone checklist](docs/DEVICE-0.12.md) track this release. The compatibility
target is a source pin. Live host and device verification are pending.

## Features

- Main and bot chats with streaming Markdown, swipe to reply, long-press reactions,
  ordered sends, retry, camera and file attachments, audio messages and local read-aloud.
- A single header status with stop and connection controls. Long-press an
  ordinary message for grouped actions or hold a reaction for its participants.
- Encrypted recent text history and unsent drafts for known chats. Review and
  retry an offline message after reconnecting. Files, commands and code-like
  text require a connection.
- Pick a bot with @, review delegated tasks and jump to the question or result in chat.
  Use **+ → Clear chat** in the main conversation to start fresh.
- Approve supported actions, answer questions, and take control of the browser
  when Nod requests it. Add logins through a biometric vault form. Finish payments
  and sensitive or ambiguous actions on your computer.
- Manage model connections and reasoning, apps, channels, tasks, schedules, memory,
  skills and alert preferences. Review spending and pending decisions in Activity.
- Zoom image previews and save new versions of supported CSV, TSV and XLSX sheets.
- A six-pose avatar, floating navigation, system, light, dark and AMOLED themes,
  and Material You on Android 12 or newer.

Live updates use SSE. Optional background checks use Android JobScheduler. See [compatibility and release checks](docs/PARITY.md).

## Pair your phone

1. Run Nod in self-hosted server mode and configure a model on your computer.
   The desktop app's local-only mode cannot accept a phone connection.
2. Set `NOD_PUBLIC_URL` to the HTTPS origin your phone can reach, such as
   `https://nod.example.com`. Keep `NOD_AUTH_TOKEN` enabled. Restart the server
   and check that Nod opens from the phone.
3. Tap **Start nodding** to scan a privately generated QR code. A valid scan
   starts connecting immediately. Tap **Connect to a Nod server** from Welcome
   to go straight to the manual form. Paste the private pairing link from a trusted source or enter the
   HTTPS origin and token in the separate fields. Check incoming link prompts
   before accepting them.
4. For pasted or manual details, check the address and tap **Connect**. The app verifies `/api/session` before
   storing the pairing encrypted with an Android Keystore key.

The token and QR grant full owner access. Never share them or put them in screenshots.
Use **Settings → Server address** to enter a trusted new origin and a fresh
token. A successful change or **Disconnect** clears saved chats and unsent drafts
on the phone. Disconnect is local. Rotate the owner token on the server if a
phone or credential is lost.

## Cloudflare Tunnel

A private HTTPS network is also suitable. For a named Cloudflare Tunnel, route a
stable HTTPS hostname through cloudflared to `http://127.0.0.1:4310` on the
server host. Keep the port bound to loopback. Preserve the public Host header,
match `NOD_PUBLIC_URL` exactly and allow streaming on `/api/events`.
A public hostname exposes the agent to the internet. Restrict access and rate-limit
authentication attempts. The app supports bearer authentication and cannot complete
a browser-based access challenge. If a temporary hostname changes, update Nod,
restart it and change the URL on the phone.

## Build

Use JDK 17, SDK Platform 37.2 and Build Tools 36.0.0. Set `ANDROID_HOME` or
configure `local.properties`.

```sh
./gradlew testDebugUnitTest assembleDebugAndroidTest lintDebug assembleDebug
./gradlew assembleRelease bundleRelease
```

Install `app/build/outputs/apk/debug/app-debug.apk` for development.
Run `./gradlew connectedDebugAndroidTest` on a separate test device or emulator.
The debug package uses a different certificate. Keep it off the phone used
for upgrade testing. Release builds filter native libraries to arm64-v8a.
Only the existing signing workflow produces the trusted APK and AAB when all
four signing secrets are configured. Local unsigned outputs cannot be installed.
See [release evidence](docs/PR-0.12.md) for verification status.

## Screenshots

These are Compose renders from Robolectric on simulated Android 15 with
synthetic data. Device screenshots are pending. The renders omit system
bars and the paired model control.

<p>
  <img width="230" src="docs/previews/chat-light.png" alt="Light chat with formatted reply">
  <img width="230" src="docs/previews/chat-working.png" alt="Dark chat with a single Thinking and Stop control">
  <img width="230" src="docs/previews/chat-drawer.png" alt="Sidebar with two bots and recent chats">
</p>

[Reaction menu](docs/previews/menu.png) · [Offline chat](docs/previews/chat-offline.png)

Geist and Geist Mono (Vercel) and Roboto Flex (Google) are bundled under the SIL Open Font
License 1.1. See [licenses](licenses/).
