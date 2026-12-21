# What is in this project, and what belongs to it

## Generic (reusable in any app built from the template)
- `ui-kit/` — the whole visual system: gold-on-black glass palette, row/panel/pill/chip drawables, edge light, styles, `GlassSwitch`, the bottom fog.
- Screen capture pipeline (`CaptureService`) with reused bitmap, off-thread preview decode, bounded work and a full teardown on stop.
- The floating bubble (`BubbleService`), its permissions gate and its lifecycle (stops with the app, with the toggle, and with capture).
- Touch pass-through recording (`FishAccessibilityService` motion events + `TapMarkerOverlay`), so the app observes taps without ever taking one.
- Learning (`EventRecorder`), storage (`AccountStore`, `EventStore`), the flow engine (`FlowRunner`, `TemplateMatcher`) and the fail-safe account guard (`AccountIdentity`).
- The page, the events list, the recorder review and the plain-language guide.

## App-specific (a new app changes these, nothing else)
- `app/src/main/assets/games/<id>/profile.json` — the events the app knows: one entry image and a short ordered list of steps each.
- `app/src/main/assets/config.json` — engine tuning only (tap duration, swipe duration, match threshold); no event values are typed by hand.
- The name, the launcher icon and the package name (`applicationId` in `app/build.gradle.kts`).

## Data the app creates on the phone (never in the repo)
- `files/accounts/<account>/events/<event>.json` — one file per event: steps, images, state, score, anchors.
- `files/accounts/<account>/images/` — the small crops of the controls it learned.
- `files/accounts/<account>/identity.png` — the crop that identifies that account on screen.
- Daily progress, in shared preferences per account.

## Nothing personal is baked in
No account names, ids, tokens, server addresses or machine paths are hardcoded anywhere in the
source. The app learns what it needs on the phone it runs on, and the repository builds on a clean
machine with only JDK 17 and the Android SDK.
