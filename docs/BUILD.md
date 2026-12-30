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
   ./gradlew assembleFast         # the APK to hand over: small, R8 on, not debuggable
   ./gradlew assembleRelease      # release APK
   ```
3. The APK lands in `app/build/outputs/apk/fast/app-fast.apk` (or `release/`).

   Two types, two jobs: `fast` is the one to hand over — R8 on, resources shrunk, not
   debuggable — and `debug` is for development, with R8 off and the debugger attached.
   Both sign with the key the project ships (`debug.keystore`, via `fixedDebug`) unless
   a machine key is given, so an APK of either type installs over the last one. A `fast`
   type signed with a runner's own `~/.android/debug.keystore` would cost an uninstall
   and every event taught with the previous install.

The Gradle wrapper is committed (`gradlew`, `gradle/wrapper/`), so no Gradle install is needed.

## Signing a build you will install

The signing key is **not** in this repository and never will be again. It lives in a private repository
of its own, `M7moud303/fish-bot-keys`, which holds `fishbot-release.jks` and a `keystore.properties`
beside it.

Why: the key was committed here on 28 December 2026 and this repository was public for part of that
afternoon, so it was readable by anyone. It was removed from the tree and replaced the same day. A key
that has been read is not a key.

To build with it:

```
tools/fetch-key.sh                                # clones the key to ~/.fishbot-keys and prints the exports
eval "$(tools/fetch-key.sh)" && ./gradlew assembleFast
```

or, in one step:

```
tools/fetch-key.sh -- ./gradlew assembleFast
```

The script needs a token that can read that private repository: `FISHBOT_KEYS_TOKEN`, or the token file
this machine already keeps under `~/.vault/github-token-fish-bot-push-*/password`. It clones to
`~/.fishbot-keys`, outside this tree, and exports `FISHBOT_KEYSTORE`, `FISHBOT_STORE_PASSWORD`,
`FISHBOT_KEY_ALIAS` and `FISHBOT_KEY_PASSWORD`.

What a builder must have before a signed build will succeed: a token for the key repository, and nothing
else. Without the four variables a build still runs, but it is signed with the debug key - which installs
only over a debug-signed app, and needs an uninstall to replace a real one. A release build with no key
fails outright rather than falling back: `assembleRelease` with no `FISHBOT_*` stops with a message
saying so.

CI has no key, so its APK is debug-signed. Anything handed to the phone is signed on a machine that has
fetched the key.

## Modules
- `app` — the application: capture, bubble, page, recorder, flow engine.
- `ui-kit` — the glass design system (`dev.glasskit`): palette, drawables, styles, `GlassSwitch`.
- `template/android-app-template.zip` — the same project zipped, as a starting point for a new app.
- `docs/GUIDE.md` — what every button does, in plain Arabic.

## Tests
`./gradlew :app:testDebugUnitTest` runs the unit tests.
