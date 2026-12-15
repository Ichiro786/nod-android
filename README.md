# Nod for Android

Nod is a native Android client for [Nod](https://github.com/n8n-io/nod), an
open-source personal AI agent that runs on a server. This app is a pure client
in development and requires no changes to the upstream Nod project.

Step 1 includes the app shell, placeholder tabs, theme, and saved appearance
settings. The app has no networking yet.

Geist (Vercel) and Roboto Flex (Google) are bundled under the SIL Open Font License 1.1. See [licenses/](licenses/).

## Build

Use JDK 17 and install Android SDK Platform 37.2 and Build Tools 36.0.0.
Set `ANDROID_HOME` or configure the SDK path in `local.properties`.

```sh
./gradlew assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.
