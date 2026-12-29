# Watching and controlling a page

The phone recordings put work behind the avatar. [OpenAI Operator](https://openai.com/index/introducing-operator/) separates observation from user takeover for sensitive input. [Manus Cloud Browser](https://manus.im/docs/features/cloud-browser) describes an isolated browser and human intervention. The design decision here is to keep the current controller visible in words, not infer permission from a screenshot or a chat message. No third-party assets are used.

In 0.15.0, `AgentSheet` shows host summaries and samples `browser/screen` only with Browser selected and the lifecycle started. The normal interval is one second, four seconds on an empty/unavailable page. Earlier pictures are labelled. Private pages have no image. **Ask for the page** sends a message, not an input command. Only an active host handoff unlocks **Take control**. The secure viewer uses the existing stream, frame acknowledgements, input and done routes. Stop ends work, it is not pause. A title or site is not an authenticated full URL. No synthetic cursor.

## Proposed extension only, not sent by Android

The following fixture adds fields inside the existing envelope. Current clients must still require the waiting turn and matching message. Require origin and revision preconditions on every input, redact typed content and URL query strings, and report normalized cursor coordinates only for visible frames. Add `POST /api/browser/control` with `{turnId, expectedRevision, action: pause|resume}` and a fresh owner decision for sensitive submissions.

### Sample JSON fixture (`GET /api/browser`)

```json
{"currentBrowser": {
  "status": "running",
  "browserId": "br_01J9Z",
  "revision": 42,
  "control": "nod",
  "turnId": "00000000-0000-4000-8000-000000000088",
  "taskId": "00000000-0000-4000-8000-000000000012",
  "title": "Checkout – Example",
  "origin": "https://example.com",
  "privacy": "visible",
  "handoffMessageId": null,
  "takeoverRequest": { "state": "none" },
  "recentActions": [
    { "id": "act_9", "kind": "navigate", "label": "Opened cart", "origin": "https://example.com", "at": "2026-12-29T22:50:00Z" }
  ]
}}
```

### Proposed minimal host contract

- **`GET /api/browser`**: Adds explicit `turnId`/`taskId` ownership, `revision`, `control` (`idle | nod | offered | owner`), `origin` only (no path/query secrets), `privacy` (`visible | private`), `takeoverRequest`, and redacted `recentActions`.
- **`GET /api/browser/screen`**: Returns frame + `live` flag, or `privacy: "private"` with no pixels for vault, payment, or credential screens.
- **`POST /api/browser/takeover-request`**:
  - Body: `{ "requestId": "uuid", "browserId": "br_01J9Z", "expectedRevision": 42, "turnId": "00000000-0000-4000-8000-000000000088" }`
  - Idempotent on `requestId`. Returns `202` (`pending`), `200` (`offered` with `handoffMessageId`), `409` (`stale`/`denied`), or `423` (`private`).
- **Safety rules**: Host pauses agent input before transitioning `nod → offered`, enforces single-writer `expectedRevision`, requires `handoffMessageId` for interactive control, and blocks frames/takeover on payment or secret pages.
