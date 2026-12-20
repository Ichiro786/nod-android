# Nod Android

- Use the [build instructions](CONTEXT.md#build-test-and-run) and the checked-in wrapper. Run `./gradlew testDebugUnitTest lintDebug assembleDebug` for app changes. Debug builds need no signing credentials.
- Keep server contracts in `data/` and cover changes with JUnit 4 tests under `app/src/test/java`. Check the [session and chat notes](CONTEXT.md#follow-a-change-through-the-app) before changing repository state.
- Keep pairing tokens, QR codes, private messages and signing material out of logs, fixtures and screenshots. Use synthetic examples. Never send a saved token to a new server for a test.
- Keep payment verification and unsupported approvals on the computer. Check action eligibility in the repository even when Compose disables the corresponding button.
- Keep the composer’s 48 dp minimum height and four-line expansion. Center the + in its 48 × 48 dp touch target and keep it vertically centered as the draft grows.
- For Compose changes, check that the screen calls the tested helper. JVM tests alone cannot verify screen transitions, keyboard motion or backdrop blur. Report which [device checks](CONTEXT.md#check-chat-on-a-device) ran.
- Never credit y0y0 (`y0y0-cmd`) as a commit co-author. A `prepare-commit-msg` hook can add attribution automatically. Before pushing, inspect the `Co-authored-by` trailers in every outgoing commit and remove any for y0y0. Preserve other contributors’ attribution.
