# Nod 0.11.4 API register

Source: `n8n-io/nod@06ac45b1`, `src/server`, excluding tests. The inventory counts direct get/post/put/patch/delete registrations with a literal `/api/` path, not helper objects, computed paths, web callbacks outside `/api`, or tool-only actions. One method per row. Host line numbers refer to that tag. Client names are Kotlin basenames or representative suites for the family, not a claim that each endpoint has an independent integration test.

127 Done, 29 Shallow, 24 Missing. Done means the principal operation has a client path. Shallow means a subset of fields, modes or UI. Missing means no direct client call, including redirects handled by the host, optional diagnostics and intentionally computer-only actions. Features requiring a new route cannot appear in this denominator. See [the feature matrix](PARITY.md) for those gaps.

| Method and path | Status | Host | Client evidence |
|---|---|---|---|
| `POST /api/access` | Missing | `access.ts:186` | No direct Android call |
| `PATCH /api/account` | Shallow | `account.ts:266` | CompanionRepository / CompanionWireTest |
| `POST /api/account/model-setup` | Done | `account.ts:242` | CompanionRepository / CompanionWireTest |
| `POST /api/account/survey-seen` | Missing | `account.ts:359` | No direct Android call |
| `POST /api/account/welcome` | Missing | `account.ts:369` | No direct Android call |
| `GET /api/apps` | Done | `integrations.ts:2715` | LibraryRepository / LibraryWireTest |
| `GET /api/apps/:id/icon` | Shallow | `integrations.ts:2832` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/:slug/accounts/:connectionId/disconnect` | Done | `integrations.ts:3066` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/:slug/connect` | Done | `integrations.ts:2868` | LibraryRepository / LibraryWireTest |
| `GET /api/apps/callback` | Missing | `integrations.ts:3065` | No direct Android call |
| `GET /api/apps/catalog` | Done | `integrations.ts:2720` | LibraryRepository / LibraryWireTest |
| `GET /api/apps/catalog/:slug/icon` | Shallow | `integrations.ts:2818` | LibraryRepository / LibraryWireTest |
| `GET /api/apps/discovery/:id` | Done | `discovered-connections.ts:1913` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/discovery/:id/authorize` | Done | `discovered-connections.ts:2005` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/discovery/:id/complete` | Done | `discovered-connections.ts:2012` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/discovery/:id/instance` | Done | `discovered-connections.ts:1998` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/mcp` | Done | `discovered-connections.ts:1846` | LibraryRepository / LibraryWireTest |
| `PATCH /api/apps/mcp/:service` | Done | `discovered-connections.ts:1827` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/setup-cancel` | Done | `integrations.ts:2860` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/setup-return` | Done | `integrations.ts:2845` | LibraryRepository / LibraryWireTest |
| `POST /api/apps/setup-status` | Done | `integrations.ts:2721` | LibraryRepository / LibraryWireTest |
| `GET /api/artifacts` | Done | `app.ts:1322` | LibraryRepository / LibraryWireTest |
| `DELETE /api/artifacts/:id` | Done | `app.ts:1359` | LibraryRepository / LibraryWireTest |
| `GET /api/artifacts/:id` | Done | `app.ts:1373` | LibraryRepository / LibraryWireTest |
| `PUT /api/artifacts/:id` | Done | `app.ts:1352` | LibraryRepository / LibraryWireTest |
| `GET /api/artifacts/:id/metadata` | Done | `app.ts:1365` | LibraryRepository / LibraryWireTest |
| `GET /api/artifacts/:id/versions` | Done | `app.ts:1347` | LibraryRepository / LibraryWireTest |
| `POST /api/bots` | Done | `bots.ts:385` | NodRepository / TeamTest |
| `DELETE /api/bots/:id` | Done | `bots.ts:414` | NodRepository / TeamTest |
| `PATCH /api/bots/:id` | Done | `bots.ts:404` | NodRepository / TeamTest |
| `GET /api/bots/:id/messages` | Done | `app.ts:747` | NodRepository / TeamTest |
| `GET /api/browser` | Shallow | `app.ts:1438` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `POST /api/browser-handoff` | Shallow | `app.ts:1636` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `POST /api/browser-handoff/done` | Done | `app.ts:1667` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `POST /api/browser-handoff/frame-ack` | Done | `app.ts:1623` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `POST /api/browser-handoff/navigate` | Done | `app.ts:1710` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `POST /api/browser-handoff/save-login` | Done | `app.ts:1685` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `GET /api/browser-handoff/stream` | Done | `app.ts:1496` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `GET /api/browser/screen` | Done | `app.ts:1495` | AgentSheet / Handoff / BrowserAgentTest / HandoffTest |
| `GET /api/channel-settings` | Done | `channel-settings.ts:705` | LibraryRepository / LibraryWireTest |
| `DELETE /api/channel-settings/:provider` | Done | `channel-settings.ts:750` | LibraryRepository / LibraryWireTest |
| `PUT /api/channel-settings/:provider` | Done | `channel-settings.ts:739` | LibraryRepository / LibraryWireTest |
| `POST /api/channel-settings/:provider/reconnect` | Done | `channel-settings.ts:706` | LibraryRepository / LibraryWireTest |
| `POST /api/channel-settings/telegram/pairing` | Done | `channel-settings.ts:744` | LibraryRepository / LibraryWireTest |
| `DELETE /api/channel-settings/whatsapp/pairing` | Done | `channel-settings.ts:734` | LibraryRepository / LibraryWireTest |
| `GET /api/channel-settings/whatsapp/pairing` | Done | `channel-settings.ts:711` | LibraryRepository / LibraryWireTest |
| `POST /api/channel-settings/whatsapp/pairing` | Done | `channel-settings.ts:719` | LibraryRepository / LibraryWireTest |
| `POST /api/channel-settings/whatsapp/phone` | Done | `channel-settings.ts:747` | LibraryRepository / LibraryWireTest |
| `GET /api/channels` | Missing | `channels.ts:2324` | No direct Android call |
| `GET /api/chrome-browser` | Done | `chrome-browser.ts:651` | ComputerSheet / ComputerAccessTest |
| `PATCH /api/chrome-browser` | Done | `chrome-browser.ts:653` | ComputerSheet / ComputerAccessTest |
| `DELETE /api/chrome-browser/allow-host` | Done | `chrome-browser.ts:768` | ComputerSheet / ComputerAccessTest |
| `POST /api/chrome-browser/allow-host` | Done | `chrome-browser.ts:728` | ComputerSheet / ComputerAccessTest |
| `POST /api/chrome-browser/connect` | Done | `chrome-browser.ts:692` | ComputerSheet / ComputerAccessTest |
| `POST /api/chrome-browser/disconnect` | Done | `chrome-browser.ts:711` | ComputerSheet / ComputerAccessTest |
| `POST /api/chrome-browser/stop` | Done | `chrome-browser.ts:720` | ComputerSheet / ComputerAccessTest |
| `GET /api/computer-use` | Done | `computer-use.ts:1043` | ComputerSheet / ComputerAccessTest |
| `PATCH /api/computer-use` | Done | `computer-use.ts:1044` | ComputerSheet / ComputerAccessTest |
| `DELETE /api/computer-use/keep-out` | Done | `computer-use.ts:1079` | ComputerSheet / ComputerAccessTest |
| `POST /api/computer-use/permission` | Done | `computer-use.ts:1063` | ComputerSheet / ComputerAccessTest |
| `GET /api/configuration` | Missing | `app.ts:540` | No direct Android call |
| `POST /api/conversation/reset` | Missing | `app.ts:797` | No direct Android call |
| `POST /api/conversation/restart-context` | Missing | `app.ts:1110` | No direct Android call |
| `GET /api/desktop/status` | Missing | `app.ts:494` | No direct Android call |
| `GET /api/events` | Shallow | `app.ts:1273` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/feedback` | Done | `feedback.ts:384` | CompanionRepository / CompanionWireTest |
| `GET /api/feedback/:id` | Done | `feedback.ts:413` | CompanionRepository / CompanionWireTest |
| `POST /api/feedback/:id/retry` | Missing | `feedback.ts:441` | No direct Android call |
| `GET /api/feedback/context` | Done | `feedback.ts:150` | CompanionRepository / CompanionWireTest |
| `GET /api/feedback/drafts/:id` | Missing | `feedback.ts:392` | No direct Android call |
| `POST /api/feedback/drafts/:id/send` | Missing | `feedback.ts:404` | No direct Android call |
| `POST /api/feedback/report` | Done | `feedback.ts:158` | CompanionRepository / CompanionWireTest |
| `GET /api/health` | Missing | `app.ts:489` | No direct Android call |
| `POST /api/interactions/:id/dismiss` | Done | `app.ts:1060` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/interactions/:id/select` | Shallow | `app.ts:815` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/link-preview/opened` | Missing | `link-previews.ts:6` | No direct Android call |
| `DELETE /api/local-files/keep-out` | Done | `local-files.ts:862` | LocalFiles / LocalFilesTest |
| `GET /api/local-files/keep-out` | Done | `local-files.ts:858` | LocalFiles / LocalFilesTest |
| `GET /api/memory` | Done | `personal.ts:425` | TrustRepository / TrustWireTest |
| `PATCH /api/memory` | Done | `personal.ts:435` | TrustRepository / TrustWireTest |
| `POST /api/memory/added-skills` | Done | `personal.ts:493` | TrustRepository / TrustWireTest |
| `DELETE /api/memory/added-skills/:name` | Done | `personal.ts:497` | TrustRepository / TrustWireTest |
| `POST /api/memory/added-skills/:name/confirm` | Done | `personal.ts:494` | TrustRepository / TrustWireTest |
| `GET /api/memory/added-skills/local` | Done | `personal.ts:488` | TrustRepository / TrustWireTest |
| `POST /api/memory/added-skills/preview` | Done | `personal.ts:483` | TrustRepository / TrustWireTest |
| `POST /api/memory/archive/forget` | Done | `personal.ts:456` | TrustRepository / TrustWireTest |
| `POST /api/memory/archive/restore` | Done | `personal.ts:453` | TrustRepository / TrustWireTest |
| `GET /api/memory/export` | Done | `personal.ts:426` | TrustRepository / TrustWireTest |
| `POST /api/memory/import` | Done | `personal.ts:437` | TrustRepository / TrustWireTest |
| `POST /api/memory/notes` | Done | `personal.ts:436` | TrustRepository / TrustWireTest |
| `DELETE /api/memory/notes/:area/:slug` | Done | `personal.ts:447` | TrustRepository / TrustWireTest |
| `PATCH /api/memory/notes/:area/:slug` | Done | `personal.ts:444` | TrustRepository / TrustWireTest |
| `POST /api/memory/notes/:area/:slug/archive` | Done | `personal.ts:450` | TrustRepository / TrustWireTest |
| `POST /api/memory/skill-archive/forget` | Done | `personal.ts:503` | TrustRepository / TrustWireTest |
| `POST /api/memory/skill-archive/restore` | Done | `personal.ts:500` | TrustRepository / TrustWireTest |
| `POST /api/memory/skills` | Done | `personal.ts:482` | TrustRepository / TrustWireTest |
| `DELETE /api/memory/skills/:name` | Done | `personal.ts:509` | TrustRepository / TrustWireTest |
| `PATCH /api/memory/skills/:name` | Done | `personal.ts:506` | TrustRepository / TrustWireTest |
| `GET /api/memory/skills/:name/history` | Done | `personal.ts:460` | TrustRepository / TrustWireTest |
| `POST /api/memory/skills/:name/restore` | Done | `personal.ts:475` | TrustRepository / TrustWireTest |
| `GET /api/messages` | Shallow | `app.ts:718` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/messages` | Shallow | `app.ts:1117` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/messages/:id/dismiss` | Done | `app.ts:899` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/messages/:id/pass` | Done | `app.ts:943` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/messages/:id/reaction` | Done | `app.ts:781` | NodRepository / ChatLifecycleTest / HostContractTest |
| `GET /api/messages/around/:id` | Done | `app.ts:688` | NodRepository / ChatLifecycleTest / HostContractTest |
| `POST /api/messages/audio` | Shallow | `audio-messages.ts:89` | NodRepository / ChatLifecycleTest / HostContractTest |
| `GET /api/messages/search` | Done | `app.ts:645` | NodRepository / ChatLifecycleTest / HostContractTest |
| `GET /api/models` | Done | `models.ts:2072` | ModelsRepository / ModelsTest |
| `GET /api/models/azure` | Done | `models.ts:2078` | ModelsRepository / ModelsTest |
| `PUT /api/models/backups` | Done | `models.ts:2100` | ModelsRepository / ModelsTest |
| `DELETE /api/models/connections/:id` | Done | `models.ts:2113` | ModelsRepository / ModelsTest |
| `PUT /api/models/connections/:id/pricing` | Done | `models.ts:2120` | ModelsRepository / ModelsTest |
| `POST /api/models/connections/:id/refresh` | Done | `models.ts:2128` | ModelsRepository / ModelsTest |
| `POST /api/models/endpoints` | Done | `models.ts:2084` | ModelsRepository / ModelsTest |
| `POST /api/models/keys` | Done | `models.ts:2073` | ModelsRepository / ModelsTest |
| `POST /api/models/oauth` | Shallow | `models.ts:2135` | ModelsRepository / ModelsTest |
| `DELETE /api/models/oauth/:attempt` | Done | `models.ts:2157` | ModelsRepository / ModelsTest |
| `GET /api/models/oauth/callback` | Missing | `models.ts:2178` | No direct Android call |
| `POST /api/models/oauth/complete` | Done | `models.ts:2170` | ModelsRepository / ModelsTest |
| `GET /api/models/oauth/status/:attempt` | Done | `models.ts:2145` | ModelsRepository / ModelsTest |
| `PUT /api/models/routes` | Done | `models.ts:2105` | ModelsRepository / ModelsTest |
| `PUT /api/models/selection` | Done | `models.ts:2096` | ModelsRepository / ModelsTest |
| `POST /api/onboarding/profile` | Missing | `onboarding-profile.ts:156` | No direct Android call |
| `POST /api/onboarding/suggestions` | Missing | `onboarding-suggestions.ts:1292` | No direct Android call |
| `POST /api/onboarding/updates-email` | Missing | `onboarding-profile.ts:182` | No direct Android call |
| `GET /api/payment-requests/:id` | Done | `payments.ts:451` | VaultActions / VaultWriteTest |
| `POST /api/payment-requests/:id` | Missing | `payments.ts:466` | No direct Android call |
| `GET /api/payment-requests/:id/status` | Done | `payments.ts:418` | VaultActions / VaultWriteTest |
| `POST /api/phone-offer` | Done | `phone-offer.ts:189` | NodRepository / TeamTest |
| `GET /api/preferences` | Shallow | `triage.ts:82` | CompanionRepository / CompanionWireTest |
| `PATCH /api/preferences` | Shallow | `triage.ts:83` | CompanionRepository / CompanionWireTest |
| `GET /api/prepared/:id` | Shallow | `proactivity.ts:367` | CompanionRepository / CompanionWireTest |
| `GET /api/privacy` | Done | `privacy.ts:29` | CompanionRepository / CompanionWireTest |
| `GET /api/schedule-runs` | Shallow | `schedules.ts:1842` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/schedules` | Shallow | `schedules.ts:1793` | WorkRepository / WorkWireTest / WorkTest |
| `POST /api/schedules` | Shallow | `schedules.ts:1821` | WorkRepository / WorkWireTest / WorkTest |
| `DELETE /api/schedules/:id` | Shallow | `schedules.ts:1839` | WorkRepository / WorkWireTest / WorkTest |
| `PATCH /api/schedules/:id` | Shallow | `schedules.ts:1826` | WorkRepository / WorkWireTest / WorkTest |
| `PUT /api/schedules/:id/model` | Done | `schedules.ts:1832` | WorkRepository / WorkWireTest / WorkTest |
| `POST /api/schedules/:id/preview` | Done | `schedules.ts:1801` | WorkRepository / WorkWireTest / WorkTest |
| `POST /api/schedules/:id/run` | Done | `schedules.ts:1794` | WorkRepository / WorkWireTest / WorkTest |
| `POST /api/schedules/:id/runs/:turnId/stop` | Done | `schedules.ts:1797` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/schedules/ideas` | Done | `schedule-ideas.ts:157` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/session` | Done | `account.ts:214` | CompanionRepository / CompanionWireTest |
| `POST /api/sleep-notice` | Missing | `sleep-notice.ts:29` | No direct Android call |
| `GET /api/speech` | Shallow | `speech-settings.ts:69` | CompanionRepository / CompanionWireTest |
| `POST /api/speech/prepare` | Missing | `speech-settings.ts:76` | No direct Android call |
| `POST /api/speech/preview` | Shallow | `speech-settings.ts:104` | CompanionRepository / CompanionWireTest |
| `POST /api/speech/voices/refresh` | Done | `speech-settings.ts:70` | CompanionRepository / CompanionWireTest |
| `GET /api/state` | Shallow | `app.ts:643` | NodRepository / ChatLifecycleTest / HostContractTest |
| `GET /api/tasks` | Done | `tasks.ts:1252` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/tasks/:id` | Shallow | `tasks.ts:1276` | WorkRepository / WorkWireTest / WorkTest |
| `PATCH /api/tasks/:id` | Shallow | `tasks.ts:1253` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/tasks/:id/commands` | Shallow | `tasks.ts:1318` | WorkRepository / WorkWireTest / WorkTest |
| `PUT /api/tasks/:id/model` | Done | `tasks.ts:1267` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/tasks/:id/schedule-draft` | Done | `tasks.ts:1346` | WorkRepository / WorkWireTest / WorkTest |
| `POST /api/tasks/:id/stop` | Done | `tasks.ts:1335` | WorkRepository / WorkWireTest / WorkTest |
| `POST /api/thread/stop` | Shallow | `app.ts:1213` | NodRepository / ChatLifecycleTest / HostContractTest |
| `GET /api/traces` | Missing | `turn-traces.ts:53` | No direct Android call |
| `GET /api/trust` | Done | `ledger.ts:1384` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/trust/commands/:id` | Done | `ledger.ts:1412` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/trust/entries` | Shallow | `ledger.ts:1385` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/trust/entries/:id/steps` | Done | `ledger.ts:1400` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/trust/export` | Shallow | `activity-log.ts:288` | WorkRepository / WorkWireTest / WorkTest |
| `PUT /api/trust/limit` | Done | `ledger.ts:1422` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/turns/:id/trace` | Missing | `turn-traces.ts:54` | No direct Android call |
| `POST /api/uploads` | Done | `app.ts:1310` | Connection / UploadTrayTest |
| `POST /api/uploads/renew` | Done | `app.ts:1315` | Connection / UploadTrayTest |
| `GET /api/usage/work` | Done | `ledger.ts:1423` | WorkRepository / WorkWireTest / WorkTest |
| `GET /api/vault` | Done | `vault.ts:1135` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `POST /api/vault` | Done | `vault.ts:1139` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `DELETE /api/vault/:id` | Done | `vault.ts:1232` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `PATCH /api/vault/:id` | Done | `vault.ts:1147` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `POST /api/vault/:id/card-number` | Done | `vault.ts:1199` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `POST /api/vault/:id/details` | Done | `vault.ts:1159` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `GET /api/vault/:id/icon` | Missing | `vault.ts:1215` | No direct Android call |
| `POST /api/vault/:id/password` | Done | `vault.ts:1183` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `GET /api/vault/activity` | Shallow | `vault-access.ts:345` | TrustRepository / VaultCardsTest / VaultWriteTest |
| `POST /api/vault/import` | Done | `vault.ts:1136` | TrustRepository / VaultCardsTest / VaultWriteTest |
