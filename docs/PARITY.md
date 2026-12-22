# Android compatibility with Nod 0.11.2

The reference is n8n-io/nod tag nod-v0.11.2 (7b3dfd3). Checks below use source-derived fixtures. No production response captures or phone verdict are implied.

## Phase 0 · Protocol changes

Compared with nod-v0.10.16 (b90b956), direct get/post/put/patch/delete registrations under src/server grew from 171 to 180. No removals. This count excludes route objects and audit-log prefixes. The added methods are

- GET and PATCH /api/chrome-browser, POST on its connect, disconnect and stop paths and POST and DELETE on allow-host
- PUT /api/artifacts/:id and PUT /api/models/connections/:id/pricing

Both releases have phone-offer, bot deletion, browser handoff, vault and payment routes. Existing GETs alone miss the following changes.

- src/shared/contracts.ts and src/server/app.ts distinguish delegated speakers from chat ownership. The old client lost attribution, mentions, task delegation, the first-answer offer trigger and event revision. Schedule needsInstruction was already handled.
- src/server/audio-messages.ts accepts structured mentions. Plain text cannot reliably address a bot.
- src/server/thread.ts only exposes a live handoff on a waiting question with a browser and no superseding turn. Activity may trail completion. Android now filters late activity and deltas against the snapshot and retains the server's explicit handoff message and payment request IDs.
- src/server/card-interactions.ts stores option IDs, multiplicity and status. Only open choices are actionable. The client sends optionIds to select and uses questionAnswer for custom answers. Presentation data alone never authorizes an action.

## External verification

- A live GCP upgrade, re-pair and smoke test require access to the deployed instance and phone. The local tag is a read-only reference.
- Firebase registration, a sender and device binding are needed for remote alerts. JobScheduler is best effort.
- A named tunnel, Cloudflare Access compatible with native bearer requests and token rotation require deployment and owner coordination. A token grants full owner access.
- Encrypted Drive signing backup and a physical install-over test remain owner checks. Keep the existing application ID and CI signing identity.
