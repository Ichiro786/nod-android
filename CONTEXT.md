# Nod for Android

This unofficial Kotlin and Jetpack Compose client connects to a self-hosted
[Nod](https://github.com/n8n-io/nod) server. The computer runs the agent and
must stay online. The phone streams chat replies, handles supported approvals,
manages tasks and schedules, and shows activity, memory, rules and vault status.
The [README](README.md) targets Nod **v0.10.16**. Its feature list predates
some screens: for example, Android can now rename tasks and edit schedules.

## Build, test and run

Use **JDK 17** and the checked-in Gradle wrapper. Match the [Android workflow](.github/workflows/android.yml):
install Android SDK Platform **37.2** (`platforms;android-37.2`, not 37.0),
Build Tools **36.0.0** and Platform Tools. Point `ANDROID_HOME` or `sdk.dir`
in `local.properties` at the SDK. The [app configuration](app/build.gradle.kts)
targets API 37 and supports Android 8.0 (API 26) and newer.

From the repository root:

```sh
# Run the local JVM suite and build a debug APK (README; CI runs these separately).
./gradlew testDebugUnitTest assembleDebug

# Run one test class, or check Android lint separately.
./gradlew testDebugUnitTest --tests 'io.github.ichiro786.nodandroid.ChatWireTest'
./gradlew lintDebug

# With a USB-debugging device connected and authorized:
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.github.ichiro786.nodandroid/.MainActivity
```

The JUnit 4 tests in `app/src/test/java` cover JSON contracts, chat state,
list synchronization, pairing validation and UI logic. They don't exercise a
live server or render the app. There is no `androidTest` source set. CI runs
unit tests, then builds a signed release APK and app bundle if signing secrets
are complete, or a debug APK otherwise. Local debug builds need no release key.

## Pair and check a live session

1. Run Nod in server mode with a model configured. Desktop local-only mode
   won't work. Set `NOD_PUBLIC_URL` to a phone-reachable HTTPS origin such as
   `https://nod.example.com`, enable `NOD_AUTH_TOKEN` and restart Nod.
2. On the welcome screen, choose **Connect to a Nod server** and enter the
   origin and token, or scan a private pairing QR. Use no `/api` suffix, path,
   query or fragment. The client won't follow redirects or browser login prompts.
3. Finish setup, send a message and watch for streamed text. Background the app,
   reopen it and check that history catches up. If requests work but replies
   arrive only on refresh, check that the proxy streams `/api/events` without
   buffering. See [PR notes](PR-NOTES.md) for additional manual Trust checks.

**The token and QR grant owner access.** Keep them out of logs and screenshots.
Changing the server URL sends the saved token to the new origin. Only use this
for a trusted address of the same server. Disconnect clears the local pairing;
rotate an exposed token on the server. Payments and saved sign-in approvals
stay on the computer, and the phone's vault view is read-only.

## Follow a change through the app

The only Gradle module is `:app`. Paths below start at
[`app/src/main/java/io/github/ichiro786/nodandroid/`](app/src/main/java/io/github/ichiro786/nodandroid/).

- `MainActivity.kt` gets the shared `NodRepository` from `NodApplication`
  (defined in `data/NodRepository.kt`). It reads appearance preferences from
  `data/settings/AppearanceRepository.kt` via DataStore and hosts `NodApp`.
- `ui/NodApp.kt` collects `home`, a `StateFlow<Home>`, gates pairing and setup,
  then routes to Chat, Tasks, Activity and Trust. Start in `ui/screens/` for
  individual flows, `ui/components/` for shared controls and `ui/theme/` for styling.
- `data/Protocol.kt` validates pairing details. `NodRepository.pair` checks
  `/api/session` before `PairingStore` saves the pairing encrypted with an
  Android Keystore key. `data/Connection.kt` contains both the store and
  `NodApi`, the OkHttp client that adds bearer authentication and `/api/`.
- `NodRepository.switch` cancels the old session and replaces the Work, Models,
  Library, Trust and Companion repositories. For a schedule edit, follow
  `ui/screens/ScheduleScreen.kt` → `data/WorkRepository.kt` → `NodApi`.
  Check `data/WorkProtocol.kt` and `WorkWireTest.kt` when changing the contract.

Two distinctions matter when debugging chat:

- `MainActivity.onStart` triggers a refresh and a server-sent events stream.
  `onStop` cancels the stream. Optional phone alerts use a separate periodic
  `AlertJob` in `data/PhoneAlerts.kt`. Android schedules these polls, so they
  aren't real-time push notifications.
- A **turn** is a unit of agent work. `Home` separates the current chat's
  owner-started turns from task, schedule and channel work. Background activity
  alone shouldn't lock the composer or make the chat's Stop button available.

`ChatScreen` renders a reversed list from `chatEntries`. A saved reply takes
over its stream's row key. Jump and Review use that same list, including any
notices ahead of it. `ReplyText` keeps a parsed prefix visible during streaming
and falls back to text until Markdown is ready. `NodLinkRouter.webUrl` checks
links before Android opens them. App discovery stays inside Nod.

`NodApp` uses fade-through navigation and `ChromePadding` for system bars and
the keyboard. The transcript fills the screen. Its bottom content padding
includes the measured chat controls, so the last message clears the composer
while older messages scroll behind it. The composer and navigation pill each
clip their own Haze effect. Older Android versions use tinted surfaces.

`ChatComposer` uses `BasicTextField` so the input can start at 48 dp and grow
to four visible lines before scrolling. The + button stays centered in a
48 × 48 dp slot that follows the vertical center of the bar. Below 350 dp
screen width, the send button doubles as the microphone when the draft is
blank and no file is attached. Wider screens have a separate microphone.

## Check chat on a device

1. Alternate between Chat, Settings and the other tabs, then use Back. Look
   for overlapping titles, empty bubbles or a jump to a different message.
2. Stream a long formatted reply. Scroll up before it finishes and check that
   the saved reply appears once without pulling you back to the bottom.
3. Long-press a user message and an agent reply. Check Copy, Cancel, outside
   tap and Back. Only eligible agent replies offer Reply and reactions. Check
   that opening the dialog leaves the transcript in place and links still open.
4. With the keyboard open, type one line, then four, then five. Check that
   the + has equal space above and below as the bar grows and that the fifth
   line scrolls into view. Try both **From this phone** and **From Artifacts**.
5. Open and close the keyboard with a multiline draft and an attachment. Check
   the last message, composer and navigation pill in light, dark and AMOLED
   themes, with and without system blur. Test recording and cancellation on
   both sides of the 350 dp breakpoint.
