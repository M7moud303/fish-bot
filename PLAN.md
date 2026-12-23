# Rebuild plan - BOT_303 on IosFullSystemComplete.kt

He decided: rebuild the app from scratch on `IosFullSystemComplete.kt` as the single base, with the
app's own code only for its screens and its bot logic. This is the plan, in stages that can each be
installed over the last.

Ground rules (from main):
- The app he has now keeps working until the new one does at least what it does. No APK until then.
- Same applicationId `com.fishbot`, same release key, versionCode always higher: an upgrade, never a
  reinstall, so his accounts, events and taught flow survive.
- `requirements.md` is the spec. The 1.7.x tree is the reference for BEHAVIOUR only (how capture
  starts, how the accessibility service is declared and configured, how accounts and taught flows are
  stored) - not for styling.
- No gyro, no accelerometer listener. Highlight at rest (0.28, 0.14), moves only under the finger.

## Stage 0 - the base (done, in v154)
`app/src/main/java/com/iosfeel/IosFullSystemComplete.kt` is in the tree and compiles. Two bugs fixed
in our copy: `IosBottomSheetDialog`'s root uses FrameLayout.LayoutParams, and `IosMotion.applyPressEffect`
observes only (returns false) so it cannot eat a gesture or the long-press menu. The three
control-builder objects that need drawables this app does not have were cut. `ui/Surface.kt` now
reads its state colours from `IosColors`. Gyro class present, never instantiated.

## Stage 1 - shell and the event list (first shippable stage)
- One activity, pages as views in a stack, pages slide horizontally (entry from the left, exit to the
  right), backdrop static. No activity transition exists, so no OEM can substitute one.
- The splatter field and the bright gold 303 mark from the kit's colours.
- The 303 chip as the capture control, on the kit's glass.
- The event list: one squircle row per event, accordion detail (name, taught?, step count, last run,
  actions: run / teach / edit / delete), add by name.
- Ships only when it still starts and stops capture exactly as now.
Estimated: 2-3 runs.

## Stage 2 - capture and teach
- CaptureService, FishAccessibilityService and BubbleService carried over behaviour-for-behaviour,
  on the new shell.
- Teaching an event records with `GestureRecorderView` (the kit's recorder: tap, double tap, long
  press, swipe, drag path) and stores it per event and per account.
- The bubble and its panel on the kit's glass, in its own window, state from `Surface`.
Estimated: 3-4 runs.

## Stage 3 - replay and recognition
- `GestureEngine` dispatching through the accessibility service with the safety gate in front of every
  gesture, waits respected between steps.
- Recognise the event from what is on screen, not fixed coordinates; recover when the screen is not
  what the recording expects; never tap into the wrong place.
- All events, not one: an event he teaches appears in the same list and runs from its own row.
Estimated: 3-5 runs, and this stage cannot be proven without his phone.

## Stage 4 - finish
- The panel, settings, gallery and browse on the one material; palette sweep; motion and haptics;
  retire the old code paths and the duplicated material classes (GlassBody/Surface fold into the kit).

## What needs his phone to prove
The capture consent flow, enabling the accessibility service, what the game's screens actually show
(recognition), replay timing against the real game, and the feel of the slide and the press effects.
Nothing in stages 1-3 can be called done from a render alone.

## Where the kit pass stands (23:10)
Done: Surface makes every material from the kit (SquircleDrawable: continuous corner, two-tone rim,
fixed highlight). Home rows/counters/pills/discs, the bubble, the bubble panel.
Done: navigation by button (home -> إعدادات البوت row; settings -> رجوع overlay control), swipe kept.
Left, in this order:
1. Settings: new `SettingsActivity` on the kit (header + three rows: خدمة Accessibility, الظهور فوق
   التطبيقات, الحساب; متقدم as a kit section). Handlers to copy from MainActivity: 1156-1300
   (overlay request, accessibility intent, isAccessibilityEnabled), account row 975-1026. Switch
   `HomeActivity.openSettings()` to it only after it renders, then delete MainActivity + activity_main.xml.
2. Gallery: GalleryActivity + activity_gallery.xml -> kit grid (rows of kit cells, same data).
3. Browse: BrowseActivity -> kit list; it is the last SoftCard user.
4. Mark303 badge -> kit squircle badge (the last old view on home).
Then: render every screen, one file each, and send the set with the APK.

## 23:50 — remaining screens closed
Gallery and browse are in the kit: one material, back control on the page, tabular figures.
The screen pass across the app is now complete (home, settings, capsule, bubble, panel, gallery, browse).
Open: his word on the launcher icon, and the on-phone checks (capture, replay, overlay drag).
