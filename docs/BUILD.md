# Building BOT_303

Everything needed is in this repository. Nothing depends on the machine it was developed on.

## What you need
- JDK 17 (`java -version` must say 17)
- Android SDK with platform 34 and build-tools 34.0.0
- Android Studio (easiest) or the command line

## Build from the command line
1. Set the SDK location, either in `local.properties`:
   ```
   sdk.dir=/path/to/Android/Sdk
   ```
   or in the environment: `export ANDROID_HOME=/path/to/Android/Sdk`
2. Build:
   ```
   ./gradlew assembleDebug        # debug APK
   ./gradlew assembleRelease      # release APK
   ```
3. The APK lands in `app/build/outputs/apk/debug/app-debug.apk` (or `release/`).

The Gradle wrapper is committed (`gradlew`, `gradle/wrapper/`), so no Gradle install is needed.

## Signing
`app/build.gradle.kts` signs every build with the keystore committed in this repo
(`keystore.jks`, password in the same file). Android refuses an update whose certificate
differs from the installed app, so keep this key with the project. To ship under your own
key, replace `keystore.jks` and the three `storePassword` / `keyAlias` / `keyPassword`
values in `app/build.gradle.kts`, and change `applicationId` to your own package name.

## Modules
- `app` — the application: capture, bubble, page, recorder, flow engine.
- `ui-kit` — the glass design system (`dev.glasskit`): palette, drawables, styles, `GlassSwitch`.
- `template/android-app-template.zip` — the same project zipped, as a starting point for a new app.
- `docs/GUIDE.md` — what every button does, in plain Arabic.

## Tests
`./gradlew :app:testDebugUnitTest` runs the unit tests.
