# Android 0.12.0 candidate · chat, chrome and host compatibility

Base `e9f5f52` on main. Release code 18. Package `io.github.ichiro786.nodandroid`. Target host `nod-v0.11.2` at `7b3dfd3`. Client changes only.

The [audit](AUDIT-0.12.md) records the baseline and the [device verdict](DEVICE-0.12.md) describes acceptance. The video showed the old lower controls occupying roughly a third of the viewport during work. It also showed a provider diagnostic consuming nearly half a screen. Live status now occupies the header and diagnostics use short recovery cards.

## Changes against the recording

| Video item | Implementation | Evidence still required |
| --- | --- | --- |
| 1 | Rose light, dark and OLED backdrops, tinted haze surfaces and a static palette check | Device comparison over moving content |
| 2 | Shared system and keyboard insets, measured dock, transcript fades | Portrait and landscape IME, large type and predictive Back |
| 3 | Reduced avatar gutter, lighter assistant surfaces and roomier lines | Review against the missing concept and on a tall phone |
| 4 | Styled accent excerpt with original-message jump | Complex nested spans and inaccessible originals |
| 5 | Finger-positioned menu, lifted message, grouped icon actions, swipe dismissal | Physical drag, Back and selection feel |
| 6 | Searchable categories and tones, double-tap, overlapping chips, actor sheet, pending reaction reconciliation | Live writes, rejection and agent response |
| 7 | One status and Stop, details on tap, incremental reply paragraphs and burst reveal | Delayed snapshots, handoff and stop races |
| 8 | Failure stream classification, curated details and model, settings or retry actions | Sanitized captures from failing providers |
| 9 | Grouped settings, account summary, avatar switch, server and version information | All nested settings and provider account states |
| 10 | Drawer avatar, grouped icons, counts, bot rail, pins and recent previews | Richer swipe actions and durable unread state |
| 11 | Integrated voice and send, photo capture, attachment chooser, navigation hidden for keyboard | Narrow displays, multiline changes, camera return and voice |
| 12 | Connection sheet, saved chat history, queued drafts and explicit retry | Kill and restore, stale entries and server switch |

Further changes include biometric vault metadata access, task progress, scoped logo loading, local zoom for browser requests and a full-screen image preview. The 16 presentation types remain constrained by [their pinned contracts](CARDS.md).

## Verification

Both builds used JDK 17, Android Platform 37.2 and Build Tools 36.0.0. The baseline was a clean archive of the starting commit. Sizes are local unsigned R8 outputs.

| Check | 0.11.5 (17) | 0.12.0 (18) |
| --- | ---: | ---: |
| JVM tests passing | 272 | 284 |
| Release APK bytes | 5,723,485 | 5,676,821 |
| Native library bytes in the APK | 65,680 | 20,328 |
| ABIs packaged | 4 | 1 · arm64-v8a |
| Live Markdown sampling interval, configured | 100 ms | 32 ms |
| Cached transcript rows considered per chat on cold launch | 0 | Up to 40 |
| Decoded picture cache budget per API instance | No reusable LRU | 16 MiB |
| Startup time, scroll and streaming frame percentiles, peak memory | Unmeasured | Unmeasured |

The APK shrank by 46,664 bytes (0.82%). ABI filtering accounts for most of the difference. The cache and sampling values are source settings. The available hardware cannot establish real frame timing. See the [measurement plan](DEVICE-0.12.md).

- Local unsigned APK SHA-256 is `ddf5771839713ce812e1e738ff46928386f9905054f90b2ccfe06e5476c32def`.
- The unsigned AAB is 10,718,179 bytes. Its SHA-256 is `eda672280abad04df68c5c9cdbb577f2fc36d829833778baa77bc0a8cd771106`.
- Both archives passed ZIP integrity checks. The APK passed 16 KiB page alignment. Manifest inspection confirmed the existing package ID, SDK range and incremented version. Neither file has a signing identity. These hashes apply only to this local build.
- Zod 4.6.7 accepted all 16 synthetic fixture types against the pinned schema. Real payload capture, handoff, OAuth, upgrade and device sign-off remain open.
- The local Gradle invocation with `testDebugUnitTest assembleDebugAndroidTest assembleRelease bundleRelease lintDebug` completed successfully. Debug lint went from 3 errors and 44 warnings to 0 errors and 48 warnings. The errors were a context cast and two StateFlow value reads in composition. No suppressions or baselines were added. Additional warnings cover the arm64-only release and three inline dependency declarations. Existing warnings include Firebase token refresh, collection state, resource usage and dependency updates.
- All five ConversationTest cases passed in a scratch copy using Robolectric 4.18, API 35 and native graphics. The scratch copy enabled Android resources for JVM tests and added a Robolectric runner to the same test bodies. It tested dark tonal depth, a single Stop clearing with its turn, safe recovery details, reaction selection on long press and offline loading. CI assembles the instrumentation APK. Running it on hardware is still required.
- A separate simulated layout check rendered the chat, floating controls and drawer at 411 × 914 dp, then opened a Markdown reply and checked the selected reaction. The [previews](../README.md#screenshots) use synthetic content, a fixed avatar pose and locally supplied screen state. They omit a paired model control, live streaming, system bars and an actual IME. No production session was captured.

## Release gates

The [parity register](PARITY.md) lists the remaining engineering and deployment work. This is a local PR draft. GitHub authentication prevented pushing the branch. No remote CI, merge, signed build or upgrade test has been completed.

Once repository access is restored, push `codex/nod-0.12` to `Ichiro786/nod-android` and open a PR against main. Require a green Android workflow. A debug fallback does not qualify as a release. Verify the signed APK's certificate against the installed 0.11.5 build, install in place on arm64 and collect the device verdict. The signing step writes the exact signed sizes and digests into the run summary. Never reuse the unsigned digests for delivery.
