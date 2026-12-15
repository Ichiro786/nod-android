# Phase 1 · Models and providers · 0.4.0 (4)

## Delivered

- Settings opens a catalog of all 42 model providers in Nod v0.10.16. Search matches names and IDs, five featured providers lead the catalog, and a connections filter shows providers already on the server.
- The 40 API key forms include OpenAI’s 11 regions, Anthropic workspace discovery and manual ID entry, and the Bedrock, Azure and Cloudflare fields. Bundled catalogs explain when access is checked. Bifrost and OpenAI-compatible forms accept a server-reachable endpoint and optional key.
- OpenRouter and ChatGPT open in a browser Custom Tab. The app polls the active attempt and accepts pasted callbacks. ChatGPT’s browser page normally ends at the phone’s loopback address. OpenRouter requires the advertised HTTPS callback origin to match the paired address, including after a quick tunnel URL change.
- Select the chat model and reasoning effort, choose up to three ordered backups, and route schedules and preparation to Chat, the server’s light model, or a specific text model. Account details show status and key endings. User-managed connections can refresh or be removed with confirmation. Server-managed connections are read-only on the phone.
- A new pairing checks for a chat model. A server with a usable chat selection opens Chat directly. A missing selection or a model issue opens the skippable model step. A failed check offers Retry and Set up later. Setup remains available in Settings.
- Keys and pasted callbacks use transient masked fields and secure windows. Model requests use the paired HTTPS client with redirects disabled. Nod handles provider calls, OAuth exchange, and credential storage.

## Concept fidelity checklist

| Page | Treatment |
| --- | --- |
| 01 · Overview | Model setup uses the established Settings entry. Chat, Tasks, Activity and Trust keep the floating icon-only pill. |
| 02 · Style sheet | New screens use the existing light and dark pink and teal roles, widened Roboto Flex headings, Geist body, Geist Mono for keys and prices, rounded cards and compact provider chips. |
| 03 · Living avatar | The main floating header carries forward its six poses and working-step pill. Setup and Settings use the concept’s rounded back header. |
| 04 · Welcome | The layered shapes, avatar, benefit rows and both pairing entry points carry forward. |
| 05 · Pairing | Adds the Step 1 of 2 label and half-complete wavy progress. The existing QR and manual flows carry forward. Wi-Fi discovery is outside the HTTPS pairing scope. |
| 06 · Bring your own model | Frosted step header, full wavy progress, wide headline, three selectable cards, pink expanded panel, inline provider chips and a masked key field. The finish action follows model selection. Spending controls are scheduled for Phase 3. |
| 07–08 · Chat light and dark | Living header, floating pill, palette and type carry forward. Morning brief, reply chips and composer additions are scheduled for Phase 2. |
| 09 · Approval | Allowlisted approval and choice flows carry forward. The expanded card is scheduled for Phase 2. |
| 10 · Spending check-in | Payment and private entry stay on the computer. |
| 11 · Tasks | Today, All and Scheduled carry forward. Task search and management are scheduled for Phase 3. |
| 12 · Task detail | The read-only checklist and wavy progress carry forward. Task controls are scheduled for Phase 3. |
| 13 · Scheduled | The read-only list and last runs carry forward. Schedule editing and the speed dial are scheduled for Phase 3. |
| 14 · Activity | Recent activity carries forward. Spending, filters and export are scheduled for Phase 3. |
| 15 · Trust / Memory | The segmented Trust surface carries forward. Memory editing is scheduled for Phase 5. |
| 16 · Trust / Vault | The teal privacy panel carries forward. Read-only vault metadata is scheduled for Phase 5. |
| 17 · Apps and channels | The Settings entry carries forward. Connections are scheduled for Phase 4. |
| 18 · Settings | The Models group opens the live manager and summarizes the chat selection. Overview, catalog, forms, connection details, sign-in and pickers share the frosted header, rounded groups and emphasized type. Server and appearance controls carry forward. |

## Verified server contracts

Source is the read-only Nod tag nod-v0.10.16 at b90b9561ba98358f7d8e383f96bc23a18cb8a501.

| Request | Payload and server source |
| --- | --- |
| GET /api/session | Existing pairing checks the user and settings objects before saving. src/server/account.ts:138–159,197–200. |
| GET /api/models | Connections, selection, selection status, backups, routes and light model. src/server/models.ts:1561–1592,1899 and src/shared/models.ts:89–118,312–343. |
| POST /api/models/keys | Provider and key plus the relevant fields: region, workspaceId, url/model/deployment, or accountId/gatewayId. Returns model state. Anthropic discovery can return 400 with a workspaces array of ID/name objects. src/server/models.ts:66–78,168–226,1648–1679,1888–1904 and src/providers/pi/models.ts:865–938. Provider IDs, key links, regions and catalog flags come from src/shared/models.ts:1–65,345–547. |
| GET /api/models/azure | Models array with ID/name objects. src/server/models.ts:1905–1910. |
| POST /api/models/endpoints | URL, provider (compatible or bifrost), and an optional key. Returns model state. src/server/models.ts:137–155,1682–1700,1911–1922. |
| PUT /api/models/selection | connectionId, modelId and effort. Returns model state. Audio choices require a text companion reported as textModelName. src/server/models.ts:79–85,262–276,1564–1580,1702–1715,1923–1926 and src/shared/model-defaults.ts:69–74. |
| PUT /api/models/backups | Backups array of selections. Maximum three, ordered, with duplicates removed by connection and model. Returns model state. src/server/models.ts:122–123,850–862,1508–1524,1927–1931. |
| PUT /api/models/routes | Lane is schedule. Route is null, light, or a selection. Returns model state. src/server/models.ts:122,1525–1555,1932–1939 and src/shared/models.ts:156–177. |
| POST /api/models/connections/:id/refresh | UUID path and empty body. Returns model state. src/server/models.ts:1103–1143,1947–1952. |
| DELETE /api/models/connections/:id | UUID path. Clears affected selection, routes and backups and returns model state. src/server/models.ts:1743–1771,1940–1946. |
| POST /api/models/oauth | Provider with optional connectionId for reconnection. Returns URL and attempt ID. Nod sets ten-minute expiry. src/server/models.ts:1256–1326,1954–1963. OpenRouter uses src/providers/pi/authorize.ts:3–15 and src/providers/pi/models.ts:1158–1183. ChatGPT’s authorization URL contains the advertised loopback listener port. src/providers/pi/models.ts:688–725,763–805. |
| GET /api/models/oauth/status/:attempt | Waiting, connected or failed with an optional error. src/server/models.ts:1144–1151,1180–1223,1964–1975. |
| DELETE /api/models/oauth/:attempt | Cancels the attempt and returns model state. src/server/models.ts:1976–1988. |
| POST /api/models/oauth/complete | URL containing the pasted callback. Nod checks state and exchanges the code. Returns model state. src/server/models.ts:1153–1179,1989–1996. |
| Browser GET /api/models/oauth/callback | OpenRouter returns to Nod’s public HTTPS callback. Android sends its bearer token to the paired API. src/server/models.ts:1299–1302,1997–2010 and src/server/access.ts:95–176. |

## Deferred and computer-only

- ChatGPT WebView interception is deferred. An embedded web view would let the app observe the provider sign-in page and its credentials. The external browser and paste flow use Nod’s existing loopback exchange. Form fields and active OAuth attempts are transient. If Android kills the app, restart sign-in in Models. [RFC 8252](https://www.rfc-editor.org/rfc/rfc8252.html#section-8.12)
- Claude plan sign-in is computer-only. Nod v0.10.16 requires its desktop runtime and Claude Code. src/server/models.ts:1256–1261.
- Spending limits and check-ins belong to Phase 3. Speech-only ElevenLabs belongs to Voice & audio in Phase 6. Per-task, per-schedule and per-bot overrides belong with their owning screens.
- Payment approvals, CVV, saved sign-ins, ambiguous approvals and vault secrets remain computer-only.

## Phone checklist

1. Install a signed upgrade over 0.3.0. Check that pairing, theme, AMOLED and Material You survive. Exercise Chat, the six avatar poses, ordinary approvals and computer-only prompts.
2. Pair by QR and by HTTPS address. Try a server with a chat model and one without. Verify direct Chat on the configured server, setup on the unconfigured server, Retry after a failed model check, Set up later, and reopening Models from Settings.
3. Search for featured, regional and endpoint providers. Toggle Connections and verify that accounts display separately. Check that server-managed account details expose no credential or modification controls.
4. Connect an OpenAI key in its region, an Anthropic key with multiple workspaces, a bundled provider, and an endpoint. Try Azure, Bedrock and Cloudflare validation. Verify workspace rediscovery after entering a different key. Check keyboard insets, rotating with a key entered, and TalkBack.
5. Complete OpenRouter in the browser, then test paste fallback with a fresh attempt. For ChatGPT, paste the browser’s loopback callback address. Try an old attempt, cancellation, expiration and a changed tunnel host. Rotate while the browser is open and return to the same app process.
6. Select a chat model at a supported effort. Add, replace and remove backups. Choose schedule defaults and a specific text model. Refresh a connection, confirm removal, and check routing and selection against the Nod web UI.
7. Review light, dark, AMOLED and wallpaper colors. Check the wavy indicators, pink option cards, teal connection accents, widescreen layout, and large system font sizes.

## Verification

- The local Kotlin/JUnit run passed 27 tests covering the model catalog, forms, snapshot parsing, usable model selection, backup edits, OAuth callback validation, and existing pairing and chat protocol logic. The model repository also passed a Kotlin type check against the transport signatures. AAPT2 compiled the Android resources.
- The `./gradlew testDebugUnitTest assembleDebug` run stopped at the Gradle 9.6.0 download. The sandbox blocked network access and automatic approval review failed to authorize the retry. The local Android SDK has API 37.0 and lacks the pinned 37.2 platform. Compose compilation, the DataStore test, APK assembly and a signed device upgrade still need CI or a fully provisioned Android environment.
- Live provider connections, OAuth round trips and concept fidelity on a physical phone remain unverified. The package ID and GitHub secret-based signing configuration carry forward from Phase 0.
