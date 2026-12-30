# Phone profile and machine name

Tap the profile at the top of Settings. A blank name restores the session display name (or “You”), and a blank machine label restores the hostname. Settings → Server → Machine name edits the same label. The real address remains visible under Server. None of these edits change the host, pairing URL or token.

Android stores overrides per scheme, host and effective port in app-private, no-backup preferences. They survive disconnect and re-pairing at that origin. Clear the fields and remove the photo before disconnecting to forget them. The system image picker grants access to one image. The app saves a center-cropped JPEG up to 320 × 320, not a persistent URI, and never uploads it.

## Google sign-in gate

Nod v0.11.4 has **no Google owner sign-in contract**. In `src/server`, `account.ts:214` reads an already authenticated session and `:266` updates account settings. `access.ts:186` exchanges an access key for a browser cookie. The callbacks in `integrations.ts` and `models.ts` authorize apps and model providers, not Nod owners. See the [route register](HOST-ROUTES.md).

The profile therefore shows a noninteractive status, not a sign-in button. Offline is distinguished from a host that does not offer login. A proposed `owner-google-oauth-v1` entry in `/api/state` → `configuration.androidCapabilities` alone means that this client needs an update. It is not a shipped host capability. Never infer it from Google integrations, an email address or model OAuth.

Before enabling login, agree on an authenticated start operation bound to the paired origin, a system-browser authorization flow with state, PKCE and a verified app link, a single-use code exchange for the correct owner session, explicit cancellation, expiration and revocation. Keep tokens in Keystore-backed storage. Do not send a pairing key to Google, open arbitrary host-provided URLs or treat an account name as proof of login.

`ProfilePreferencesTest` checks scoping and validation. `ProfileShots.localProfileAndMachine` opens Settings at phone width, checks the gate, saves both names and reads them back. On device, cancel the picker, import a portrait, restart offline, then replace and remove it. Check that a second origin does not inherit the picture or labels.
