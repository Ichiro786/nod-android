# Nod for Android

An unofficial native Android client for [Nod](https://github.com/n8n-io/nod).
The Nod name and logo belong to n8n. This project is independent of n8n.

The app connects to your self-hosted Nod server. Your computer runs the agent and
needs to stay online. This client targets Nod **v0.11.4**, still works with
v0.11.2 servers, and needs Android 8.0 or newer. The v0.11.4 support was checked against
Nod's source, not yet against a live v0.11.4 server (see `docs/PARITY.md`).

## Features

- Main and bot chats with streaming Markdown, swipe to reply, long-press reactions,
  quote selection, queued follow-ups, steering, retry, attachments, captioned audio and offline read-aloud.
- Pick a bot with @, review delegated tasks and jump to the question or result in chat.
  Use **+ → Clear chat** in the main conversation to start fresh.
- Approve supported actions, answer questions, and take control of the browser
  when Nod requests it. Add logins through a biometric vault form. Review eligible payment checks in a secure biometric sheet.
  Finish unsupported or ambiguous requests on your computer. Never send codes in chat.
- Manage model connections and reasoning, apps, channels, tasks, schedules, memory,
  skills and alert preferences. Review spending and pending decisions in Activity.
- Preview artifacts and save new versions of supported CSV, TSV and XLSX sheets.
- A nine-pose avatar, floating navigation, system, light, dark and AMOLED themes,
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
   to go straight to the manual form. Paste a link in this format or enter the
   HTTPS origin and token.

   ```text
   nodpair://v1?u=https%3A%2F%2Fnod.example.com&t=<NOD_AUTH_TOKEN>
   ```

4. For pasted or manual details, check the address and tap **Connect**. The app verifies `/api/session` before
   storing the pairing encrypted with an Android Keystore key.

The token and QR grant full owner access. Never share them or put them in screenshots.
Use **Settings → Change server URL** only for a trusted new address of the same
server. It sends your saved token to that address. **Disconnect** removes the
local pairing. If the phone or token is lost, rotate the server token and pair again.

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
./gradlew testDebugUnitTest assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` for development.
See [PR notes](PR-NOTES.md) for CI signing, compatibility and phone checks.

## Screenshots

Phone screenshots will be added after device testing.

Geist and Geist Mono (Vercel) and Roboto Flex (Google) are bundled under the SIL Open Font
License 1.1. See [licenses](licenses/).
