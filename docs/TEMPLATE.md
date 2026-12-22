# Starting a new app from this template

The template is this project's finished look and machinery, with the game-specific parts reduced to
one profile. It lives in `template/android-app-template.zip` (the whole tree) and in this repository.

## What the template contains
- **Look**: gold-on-black glass palette, soft edge light, bottom fog, generous continuous radii,
  Arabic typography scale (title / row label / value / hint), the collapsing «303» large title.
- **Controls**: glass rows, panels, pills, chips, `GlassSwitch` (the 303 mark carved into its knob), the
  circular icon buttons, and the frosted pinned header strip.
- **Screens**: the main page, the icon-grid accounts screen, one account's events with progress, one
  event's own page (image, steps, history) — all browseable.
- **Engine**: screen capture, the floating bubble, pass-through tap recording with markers, the
  learning recorder, per-account and per-event storage, the flow engine with monitor mode, the
  fail-safe account guard and «محل نظر» state.
- **Docs**: `docs/BUILD.md` (build on a clean machine), `docs/OWNERSHIP.md` (generic vs
  app-specific), `docs/GUIDE.md` (plain Arabic guide to every button).

## How to start a new app
1. Copy the tree (or unzip `template/android-app-template.zip`) into a new folder.
2. Change the identity:
   - `app/build.gradle.kts` → `applicationId` and `versionName`.
   - `app/src/main/res/values/strings.xml` → `app_name` (launcher label) and `header_title` (the big
     page title).
   - `app/src/main/res/drawable-nodpi/ic_launcher_303.png` + the `mipmap-*` icons → your own mark,
     and `drawable/ic_launcher_background.xml` if you want a different bloom colour.
3. Change the palette in `ui-kit/src/main/res/values/colors.xml` if the gold is not your brand.
4. Replace the game profile: `app/src/main/assets/games/<id>/profile.json` (the events the app
   knows: one image per event plus a short ordered step list) and `assets/config.json` (engine
   tuning only).
5. Build with `./gradlew assembleDebug`. Nothing else needs editing: no account names, ids or
   tokens exist in the source, and the app learns everything on the phone it runs on.
