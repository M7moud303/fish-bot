# BOT_303 (fish-bot) — what he asked for

**This file is the single source of truth for status.** README describes the product and points
here; the design spec describes the look and is subordinate to this file where the two disagree
about what is built. A line marked DONE is in the code and has a test or a render behind it.

**Remaining structural work, written down so the manifest is not mistaken for the plan:** the app
still registers four activities (`HomeActivity`, `MainActivity`, `GalleryActivity`, `BrowseActivity`).
The target is one activity hosting all four pages; until that move happens the manifest is a snapshot,
not the design.



## THE SINGLE DEPENDENCY (his words: all new work builds on this only)
0. `app/src/main/java/com/iosfeel/IosFullSystemComplete.kt` is the base for material, colour, motion,
   gestures and the glass. No other kit, no second copy of the material, palette, motion or gestures.
   Anything in the tree that duplicates it is to be retired as the app moves onto it. Two bugs in the
   file are already fixed in our copy: IosBottomSheetDialog's root is FrameLayout.LayoutParams (it
   crashed on first layout as MarginLayoutParams), and IosMotion.applyPressEffect observes only and
   returns false, so it no longer eats the gesture and the long-press menu fires. - DONE (file is in
   the tree and compiles; the three control-builder objects that needed drawables this app does not
   have were cut: IosWaterBlurControls, IosLiquidControls, LiquidGlassControls)

## THE CORE FEATURE (top priority, above every styling line below)
0a. A real event list, not one hardcoded entry. He adds an event by name; each event is a row he can
    teach, edit and run. - PARTIAL (events are stored one per file and shown one row each, and a row
    can be taught, edited and run; the list is not yet read from the game screen)
0b. Teaching an event produces its flow: he plays it once, the app records the steps, and the row
    then shows the step count and can be run. - DONE for one event at a time (steps are recorded from
    real play and the row runs them)
0c. The app helps him fill the list: if the game shows its events on screen, read them and offer the
    names, so he picks and teaches rather than typing. Recognition from what is on screen, never a
    list we invented. - NOT STARTED
0d. Running any event from its own row, by the same record-and-replay model, for every event - not
    the spear-fishing one. - DONE for taught events (each taught row carries its own run)
0e. One row per event; running is what you do from that row. No separate shortcut row duplicating the
    list. - DONE on home (the teach row is the last row of the events list)

Every instruction he has given, one line each, with its state. Read this at the start of every run.
Update the state, never delete a line. If a line is ambiguous, ask once through main instead of
guessing - a repeat costs him trust.

State: DONE / IN PROGRESS / NOT STARTED / BLOCKED

## Interface
1. 1.7.20 is the interface he chose and everything is built on that tree. No frosted edge band, no
   black-everything pass, no glass 303 chip, no error log - unless he asks for them. - DONE (tree is
   the 1.7.20 line; nothing from the later passes has been reintroduced)
2. 303 is the small rounded rectangle, and it is the capture control: gold at rest, green running,
   red on failure. - DONE (Mark303 + the badge's state ring)
3. One material for the whole app: the iOS 5-layer glass, transparent, with the specular highlight
   that follows the finger and returns to rest on release. Every control, every page, the overlay
   bubble and its panel. - IN PROGRESS (ui/GlassBody.kt is what GlassCard, GlassView, PageHeader and
   the bubble draw through; SoftCard is gone - deleted in 544dcd6d - so no page is left on it)
4. Smoky feathered edges on icon holders - no hairline ring. - DONE (ui/SmokeDisc.kt + the two halo
   drawables)
5. The field: calm colours like splatter - irregular blobs, uneven sizes and places, randomised per
   launch - on every page, with the bright gold 303 in the middle behind the content. - DONE
   (AppBackdrop: six blobs per launch, bright gold mark low on the page)
6. Pages slide horizontally and nothing else: entry from the left, exit to the right, backdrop
   still, visibly animated, never a flip or a rotation. - IN PROGRESS (PageTransition + the theme's
   window animation killed; a flip was still reported on v149 and needs the device record to confirm
   the theme fix worked)
7. Left-to-right swipe goes back one step, and it works with a panel or a button open. - DONE
   (SwipeBetween distance-based; Home closes the open panel first)
8. Every page uses the same row system and the same 303 mark; no page invents its own header. -
   IN PROGRESS (home and settings done; gallery and browse still carry their own headers)
9. Nothing black or pre-material left anywhere. - IN PROGRESS (settings top block fixed by using the
   one row drawable; preview card, bottom bar, speed chips and switch knobs still open)
10. The bubble sits where he puts it, lower by default, draggable, position remembered, snapped to
    the nearest edge and kept inside the safe area. - DONE (default 0.45h, top-band healing, clamp,
    snap, saved across launches and accounts)
11. The bubble's state must always match the 303 rectangle's: rest, running, paused, failure. - DONE
    (ui/Surface.kt state vocabulary; the bubble's glyph was hardcoded amber before)

## Behaviour
12. Everything automatic: no manual set-up before the bot works. Only the unavoidable one-time
    consents (accessibility service, media projection, the capture notification) are left, asked for
    at the moment they are needed, in one step. - NOT STARTED
13. The bot records how he plays an event and replays it in all events: recognise the event from what
    is on screen (not fixed coordinates), recover when the screen is not what the recording expects,
    never tap into the wrong place. - NOT STARTED
14. The app stays light on the phone: no per-frame allocation, no blur competing with capture. - IN
    PROGRESS: the frame work is done (the pulse leak is gone, screenshots are bounded, the listener is
    one, the work is off the frame callback), GlassBody's shaders are built once per size and light
    position, and the field is one Drawable built once per surface size. What is missing is the
    measurement on his phone, not more code.

## Also asked for and not yet done
15. Gallery and browse onto the row system with the 303 mark. - NOT STARTED
16. The single-activity page container, so a page can live under a translucent one and no OEM
    transition can exist at all. - NOT STARTED
17. Card fills opaque enough to hold text over the gold mark (the preview card shows it through). -
    NOT STARTED
18. Selected states that read: the speed chip's selected state, and the switches must lose the "303"
    knob. - NOT STARTED
19. One kind of value shown one way ("0" and "-" are currently two treatments). - NOT STARTED
20. The overlay panel on the same field and material as everything else. - NOT STARTED
21. The gesture record ("سجل الحركة" under متقدم) as evidence for the flip report. - DONE
22. The gesture kit (gesture-system-303) - PARKED by main: in-app navigation only, not game
    automation. The back gesture is implemented natively. - BLOCKED (deliberately)

## How to work
- Build with `--rerun-tasks`; the file watcher misses edits on this box and a stale build looks like
  "the fix did nothing". `rm -rf app/build/outputs` if a versionCode change seems ignored.
- Sign every build with the release key and bump versionCode, or it cannot install over his app.
- Look at a render before calling anything done, and say in the report which lines moved.

## Added 2026-12-22 22:19 (from his screenshots and reports)
23. The 303 chip wears the 5-layer glass too - the most visible control in the app. - IN PROGRESS
24. No stray fragments: nothing may draw outside its own row (shadows included). - DONE for the home
    page (rows now use the one drawable, no shadow layer)
25. Rows never overlap and never clip their text: an event row is an ordinary row in the stack, same
    glass, same height rules, label on one line, fully below the row above it. - DONE for the gold
    row (now a gold accent on a normal row) and the row heights
26. The active event is marked with a gold accent (edge + label), never a gold block that covers its
    neighbour. - DONE
27. One row per event, and running an event is what you do from that row - no separate shortcut row
    duplicating the events list. - NOT STARTED
28. The events list carries every event the game offers, not a hardcoded pair, and an event he names
    or teaches appears in it as a normal entry. - NOT STARTED
29. The page move must be a real, visible, clean horizontal slide: enters from the left, exits to the
    right, backdrop still, long enough to be seen, nothing rotating/flipping/scaling. Never removed
    to dodge the OEM flip - the motion is fixed, not deleted. - IN PROGRESS (300ms in / 260ms out;
    the single-activity container is the real fix)
30. The app must not stutter: cache the splatter field into a bitmap per size, cache GlassBody's
    static layers, never invalidate the page on touch move, never rebuild the blur per frame. - IN
    PROGRESS: GlassBody's shaders are built once per size and light position (the static-layer half),
    and the field is already one Drawable built once per surface size, so a bitmap of it would be a
    second copy of something that costs two draws. What is missing is the measurement on his phone.
31. A layout check in the render harness: every row's height contains its text and no two rows
    intersect, so this class of fault cannot ship again. - NOT STARTED

## Added 2026-12-22 22:29
32. Event rows: one rounded row per event in the same material as the good rows, tapping expands that
    event's detail (name, taught?, step count, last run and how it went, actions: run / teach /
    edit / delete - only what the app actually knows), accordion: opening one closes the other, the
    open row reads as open (chevron flips, row grows, nothing else changes). - NOT STARTED
33. The iOS colour set is the app's colour system, in one place (IosColors.kt + colors.xml +
    values-night), no hardcoded colours anywhere. Accents: blue #0A84FF, green #30D158, red #FF453A,
    yellow #FFD60A, orange #FF9F0A, teal #64D2FF, accent gold #D4AF37 (the MARK stays the bright gold
    he approved). Dark: #000000 / #1C1C1E / #2C2C2E / separator #3DFFFFFF. Light: #F2F2F7 / #FFFFFF /
    #E5E5EA. Text: #FFFFFF / #99EBEBF5 / #4DEBEBF5. Glass tints: thin #1F1C202A, regular #781C202A,
    thick #B81C202A, edge #8FFFFFFF. Surface.kt reads the palette; glass thickness becomes
    thin/regular/thick. - NOT STARTED
34. The ios-feel kit as the app's feel layer: SquircleDrawable corners everywhere the row material is
    used; press effect + haptics on every tappable control (no ripples); overscroll bounce on
    scrollables; tabular numerals on counters and rates; gyro specular wired to the glass, started in
    onResume and stopped in onPause (never in the background); edge-to-edge after setContentView.
    Must not fight the swipe or the accordion, and must not make the stutter worse. - NOT STARTED

## Added 2026-12-22 22:50
35. No gyro/tilt specular and no accelerometer listener anywhere: he objects on battery and
    distraction grounds. The highlight sits at a fixed spot (0.28, 0.14, upper left) and moves only
    while his finger is on the control, returning there on release. - DONE (nothing wired; the kit's
    GyroSpecularController class exists in the file but is never instantiated)

## The rebuild standard (from him, 22:57-23:04)
- «تطبيق جديد كليا كل شبر فيه» - every screen is drawn by the kit: home and the event list, settings,
  the gallery, the browse page, the bubble and its panel. No bg_row, no SoftCard, no old typography,
  no old palette, no old spacing. The old tree is the behaviour reference for capture, accounts,
  storage and the accessibility service, and nothing else.
- A row, chip, counter, header or panel built from an old drawable with a new icon in it is not done.
- Breadth first: every screen visibly on the kit beats one screen being perfect.
- Navigation (from him, 23:04): every page reachable, every page with a clear way back, working the
  first time, including while a panel or a button is open. If the swipe cannot be made reliable, put
  a visible back control on every page and keep the swipe as a bonus. A gesture is never the only way
  to reach a page.
