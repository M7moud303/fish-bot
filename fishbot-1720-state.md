
## 2026-12-22 22:30 — v153 tree (NOT BUILT: compile window too short on this box)

Changes in the tree since the shipped v152:
- Home: the 303 chip now wears GlassBody (`GlassView`, two layers, the state colour moved onto the
  digits via a 170ms ValueAnimator in `crossFadeBadge`); the chip clips its children and the stop
  mark has a fixed 18dp slot so nothing spills out of it.
- Home rows: `surface()` returns `Surface.row(this)` (the one bg_row drawable) and `gold()` returns
  the new `bg_row_gold` - the active event is a normal row with a gold edge and a gold label, not a
  filled gold capsule. No SoftCard shadows on rows any more, which is what drew the stray fragment.
- Home header: `head` clips children; statusSub maxLines 3, warnLine maxLines 2, both ellipsised.
- `PageTransition`: 300ms in / 260ms out (slower, so it reads on his phone).
- `requirements.md` now carries the core feature (the event list) at the top and lines 23-34.

### WHY NO APK THIS RUN
`compileDebugKotlin` needs more than 120s cold on this box (the sandbox restarts kill the Gradle and
Kotlin daemons). Four attempts at 100-120s each all died inside the compile step; nothing failed to
compile, the window just closed. NEXT RUN: build FIRST, before any edits, so a cold compile has the
whole window: `rm -rf app/build/outputs && /workspace/build.sh :app:assembleDebug --rerun-tasks`,
then zipalign + apksigner (see the recipe above), versionCode 153 / 1.7.30.

## v155 / 1.7.32 - stage 1: the events list (22:55)
- Home: the events section is an accordion. `eventsOpen` now starts true, so the list is the first
  thing on the page; one row per event; tapping a row opens its detail and closes the other
  (`openEventId`); the detail carries what the app knows (steps, taught/benched) and the three
  actions شغّل / إعادة تعليم|علّم / امسح; a "+ أضف حدث" row calls `askRowName()`.
- AppBackdrop: new `wordmark` flag (default true). Home turns it off while the events list is open,
  because an open list of rows occupies the band the 303 wordmark is drawn in and rows are read
  across it. The field, hue and splatter are untouched; the mark returns when the list folds.
- Harness: `EventsListTest` seeds two rows through `EventRows.rename` (the harness had no taught
  rows, so the list never rendered) and writes /tmp/render/v155-events.png.
- Nothing in the capture pipeline changed: the diff is HomeActivity (events list + field ref),
  AppBackdrop (wordmark flag), Surface.kt colours, the added IosFullSystemComplete.kt, and tests.
- APK: /downloads/fishbot-1.7.32-v155.apk, 1,410,961 bytes, versionCode 155, release key
  SHA-256 54:3E:DB:ED:3C:58:70:8A:35:B6:60:BF:3C:CE:CF:10:21:61:89:29:4B:26:60:E7:A5:B0:58:6B:FA:3C:2C:92

## The kit pass (22:57-23:07)
- Surface is the only place a material is made, and it now makes them from the kit:
  `Surface.row` / `control` / `gold` / `disc` / `panel` all return `com.iosfeel.SquircleDrawable`
  (continuous corner, two-tone refraction rim, fixed highlight at 0.28/0.14). bg_row is no longer
  returned by anything in the app code.
- HomeActivity: the SoftCard helpers (controlLegacy, header, ring, goldLegacy, disc) are deleted.
  control()/gold()/circle() are kit drawables now. Home has zero SoftCard.
- BubbleView: the hand-drawn body (GlassBody) is gone; the disc is `Surface.disc`, and the kit's own
  highlight follows the finger via `highlightBiasX/Y`. Only the glyph is drawn per frame.
- BubbleService panel: SoftCard -> `Surface.panel` (a squircle; the GradientDrawable version ate the
  rows in a tall panel, so the panel uses the kit squircle at curvature 2.4).
- res/drawable/bg_row_gold.xml deleted (unreferenced).
- requirements.md: the rebuild standard (every screen on the kit, breadth first) and the navigation
  rule (a gesture is never the only way to reach a page; a visible back control if the swipe is not
  reliable, and it must work with a panel open).
- Still on old code: settings (MainActivity + activity_main.xml + EventsSection.kt), gallery
  (GalleryActivity + activity_gallery.xml), browse (BrowseActivity), the 303 badge in Mark303.
- Harnesses: EventsListTest (home open + folded), BubblePanelTest, BubbleTest.
- Navigation (23:08): home has a visible "إعدادات البوت" row at the bottom (settingsRow()) and the
  settings page has a visible "رجوع" control pinned top-start in the root FrameLayout (an overlay, so
  the page's own scroll/header machinery cannot drop it). The swipe still works both ways; nothing
  depends on it now. strings: back_home; ids: backRow.

## The look pass (23:16-23:29)
- The big 303 watermark is gone from the field (AppBackdrop no longer draws a wordmark). The 303
  capsule at the top stays.
- Rows are a plain rounded rectangle now: `ui/RowDrawable.kt`, radius 14dp, gradient fill (light top,
  almost nothing at the bottom), two-tone edge drawn inside the bounds. One material for rows, chips,
  counters, actions and the panel - `Surface.row/control/gold/disc/panel`.
- Highlight/rim weakened (RIM_TOP 0x40FFFFFF) and the fill is a gradient, so cards read as deep glass
  instead of light grey. Small labels moved muted -> secondary; taught state uses emerald_light.
- The 303 control is a capsule: it widens by one live word (بيصور / بيسجل / متوقف مؤقت) with a spring
  on the width and a haptic tick, and settles back to the digits. Tap is still capture start/stop.
  `setIsland()` in HomeActivity; badgeRestWidth is reset in headerBlock because the page rebuilds.
- Behind the pages: `ui/SoftBubblesView.kt`, five radial-gradient glows, no rims, low alpha, slow
  drift, stopped when detached. It replaced the kit's FloatingWaterBubblesView, whose rims read as
  droplets through the translucent rows. Added at index 0 of the page root by AppBackdrop.install.
- Press effect + haptic wired: event rows, counters, selector rows (IosMotion.applyPressEffect).
- Settings page: every old row drawable is swapped for the one material after the page is built
  (`kitMaterials()`), so nothing on it is painted with bg_row any more. Layout is still the old XML
  column - the next job.
- Still old: settings layout, gallery, browse, the 303 capsule's own GlassView (it is the kit's
  GlassView already), EventsSection.kt.

## 23:50 — gallery + browse in the kit, icon wired, v157 (1.7.34) built
- Gallery: visible back control in the header (a gesture is no longer the only way out), every chip
  (`المعرض`, `إلغاء`, `حذف المحدد`, `مسح الكل`) is `Surface.control` with a press effect, tiles are the
  plain rounded rectangle with their picture clipped inside it, counts in tabular figures.
  Harness hook `GalleryActivity.previewFrames` so the grid can be rendered without a MediaStore.
- Browse: all `SoftCard`/`bg_chip`/`bg_primary_glass` surfaces replaced with `Surface.row/control/gold/disc`,
  a back row added at the top of every level, and a figure sweep so every number on the page is tabular.
- Launcher icon: adaptive icon wired (foreground `ic_launcher_303`, new `ic_launcher_background` vector,
  monochrome `ic_launcher_303_mono`), legacy mipmaps regenerated at all five densities plus round.
  Preview sent to him on its own before shipping; approved-or-changed is still open.
- v157 / 1.7.34 built, signed with the release key, 1.43 MB, /downloads/fishbot-157.apk.
- Not seen here: anything that needs the phone (capture, replay timing, overlay drag, real launcher grid).

## 23:53 — bubbles sized down to small orbs, and the real cause of "no bubbles" on two pages
- `SoftBubblesView`: was five blobs at 0.20-0.36 of the page width (a 300dp wash each). Now ten orbs
  at 0.085-0.14 of the width on a jittered 2x5 grid, so they are small, spread, and never merge into
  one wash. Alphas lowered with the count, drift still slow, still no rim.
- Root cause of pages with no bubbles at all: `BrowseActivity` and `HomeActivity` called
  `AppBackdrop.install()` BEFORE `setContentView()`, so the glows view was added to the content frame
  and then the page's own content went on top of it. Both now install after setContentView.
- `AppBackdrop.install()` no longer re-parents one shared glows view between windows (a view belongs
  to one window); each page gets its own, and the drift still carries over through the shared clock.
- v158 / 1.7.35 built and signed, 1.43 MB, /downloads/fishbot-158.apk.

## 00:00 — real per-card backdrop blur + the panel as glass (v159 / 1.7.36)
- `ui/GlassField.kt` (new): the field + the ten orbs are drawn once at a quarter of the screen and
  box-blurred (3 passes) into one bitmap, cached per page size per launch. Nothing is blurred per
  frame and nothing is allocated while a page scrolls.
- `RowDrawable.bindTo(view)`: every glass surface samples that blurred bitmap through a BitmapShader
  whose local matrix is set from the view's own place on the page, so a row blurs what is under it
  and clips it to its own rounded bounds. Sharp outside the card, blurred inside it.
- `Surface.bind(root)`: one walk per page binds every RowDrawable to its view. Called from home,
  settings (kitMaterials), gallery (chips + each tile at inflate) and browse (the figure sweep).
- Bubble panel: now a `FrameLayout` glass sheet - translucent `Surface.PANEL_FILL` (0x9E), the app's
  field and the soft orbs inside it, rows on translucent material, corners clipped to 16dp, and on
  API 31+ a real cross-window `FLAG_BLUR_BEHIND` so the game behind it is blurred, not just tinted.
  Scrim lightened from 0x7A to 0x40.
- Cost measured in the JVM harness (GlassCostTest, /tmp/render/blur-cost.txt): bake 55ms at
  308x668 after warm-up, reuse 0.002ms; 60 glass rows drawn 131ms in a software canvas (2.2ms/row
  in the JVM rasteriser, which is not the on-device GPU path). Real device numbers are not measured
  here and are reported as such.

## 00:06 — black band behind rows fixed (v160 / 1.7.37)
- Cause: the frosted sample offset was applied with the wrong sign and in screen units while the
  baked field is a quarter of the screen, so a row sampled past the bitmap edge and got clamped to
  the field's darkest edge - a hard black patch behind a rounded row. Now: scale 1/S then translate
  by +window position / S.
- Rows on settings that still had their own pressed-state selector were the only rows not on the row
  material and read as a darker panel; `kitMaterials` now converts clickable row backgrounds too,
  and `EventsSection.accountRow` uses `Surface.row` instead of `SoftCard`.
- Panel action rows: radius 10dp (were 16dp), so they read as small-radius rectangles, not pills.
- Panel render now uses a quiet neutral backdrop (soft wash + two faint glows) instead of a stand-in
  game with hard shapes.

## 00:16 — ROLLED BACK to the 158 state after he rejected 160 ("انت عكيت الدنيا")
- Removed `ui/GlassField.kt`; `RowDrawable` is the plain material again (no bindTo, no frosted sample);
  `Surface.bind()` gone; panel back to the flat sheet (PANEL_FILL 0xF2101319, action rows 0x14FFFFFF,
  radius 16, scrim 0x7A000000); `OverlayWindows` blur-behind gone; `MainActivity` selector conversion
  and `bindGlass` gone; `EventsSection.accountRow` back to SoftCard; gallery/browse/home bind calls gone.
- Test harnesses back to their 158 form; GlassCostTest deleted.
- Rebuilt as versionCode 161 / 1.7.38 (new code only so it installs over 160), APK size identical to
  158's: 1,427,271 bytes.
- Kept from the 158 line: small spread bubbles, install-after-setContentView fix, gallery + browse kit
  pass, back control on every page, tabular figures, new launcher icon.

## 00:25 — the reference look applied on the 161 base (v163 / 1.7.40)
- `AppBackdrop`: pure black floor plus exactly two very large soft glows - emerald #10B981 at the
  top-right, warm gold #D4AF37 at the bottom-left. The six-blob splatter and the hue ramp are gone;
  `hue` is still settable so the harnesses run, but the field is fixed by the reference.
- `AppBackdrop.install` no longer adds a glows view to pages: the glows live in the field drawable.
- `SoftBubblesView`: kept only for the floating panel, now two very faint glows in the same colours.
- `Surface`: row fill is flat (no top-to-bottom gradient = no inner sheen), rim is a hairline
  (0.8dp), active control edge is the reference gold #D4AF37.
- Browse accounts: back control is a wrap-content pill, the ⋯ menu is 30dp in its own corner with
  34dp of top padding on the column, and the add control is labelled "+ إضافة حساب".
- Panel: 160's glass sheet with its own glows, fill 0xB0 (a notch firmer than the pages).

## 00:37 — whole-app pass to the reference, and the audit (v164 / 1.7.41)
- The field (black + emerald/gold glows) and the card material are in `AppBackdrop` / `Surface`, so
  every page that installs the field gets them: home, settings, gallery, browse (all seven levels).
- Converted in this pass: `GlassDialog` (card, buttons, menu rows, prompt field) to the reference
  material with the gold action; gallery's two delete/clear confirms moved from the platform dialog
  to `GlassDialog`; the two rows the settings page builds at runtime for متقدم (they were still
  using bg_row/bg_row_flat); `TapMarkerOverlay` from blue #8CC0FF to the app emerald #10B981.
- Still on the platform dialog (dark, because the app theme is dark, but not the reference card):
  settings value editors x2, the motion log, the row-name picker x2, the event dialogs on home and
  browse. They take custom views, so each needs a new dialog variant.
- Not styleable by the app at all: screen-capture consent, "display over other apps", accessibility
  settings, notification settings, the system gallery, the keyboard.
- There is no camera intent anywhere in the app: nothing opens the camera. What appears over the
  game while recording is the bubble, the panel and the tap marker, and all three are converted.

## 01:45 — 165 / 1.7.42: six dialogs converted, gallery header given room
- All six system dialogs now go through `GlassDialog` (the one card): settings catch-limit editor, settings
  value editor, motion log, row-name picker on home, typed-name picker on home, typed-name picker on browse,
  recorded-steps dialog on home/browse events. Nothing in the app opens a platform AlertDialog any more.
- `GlassDialog.custom(heading, message, content, positiveLabel, neutralLabel, onNeutral, onPositive: (Dialog)->Boolean)`
  is the one builder; returning false keeps the dialog open so the field's own validation still runs.
- The dialog card sits at `0xB41A1F27` instead of the page's `0xB0101319`: a dialog is over a dimmed page, not
  over the open field, and the same fill read as black-on-black there.
- The two typed-name fields set `Surface.row` as their background; they were showing the platform underline.
- The row-name picker's name rows carry `Surface.row` too - a name he can tap is a control.
- Gallery header: back moved to the top band with the gallery-folder control on the far side, title + count in
  their own band with 18/12dp of air, `مسح الكل` on the band below. `رجوع` and `مسح الكل` no longer stack
  against the title.
- Renders: `/tmp/render/v170-dialogs.png` (six cards, harness `DialogShotsTest`, card 4 driven through the real
  `askRowName` with a seeded `TreeSnapshot`), `/tmp/render/v161-gallery.png`.
- Built + signed: `/downloads/fishbot-165.apk`, versionCode 165 / 1.7.42, 1,427,271 bytes, cert
  `54:3E:DB:ED:...:2C:92`. dex differs from 164 in classes5/6 and the gallery layout - checked, not assumed.
- Not seen: how the dialogs behave on the phone (keyboard over the field, dismiss on back, the tap targets on
  the gallery header).

## 01:22 — 166 / 1.7.43: dialogs back on the page material, samples on the real field
- He looked at the 165 dialog sheet and said it did not match the new style: grey slab, no hairline, no field behind.
  Both were true of the sheet and of the card.
- `GlassDialog.card` is `Surface.panel(context)` again - the page's own 0xB0101319 translucency and the same 0.8dp
  hairline. The lifted 0xB41A1F27 fill I had used to separate the dialog from the page was the grey.
- The secondary action uses `Surface.row` (card material + hairline) instead of `Surface.control` (0x2AFFFFFF grey).
  Gold edge stays only on the primary.
- `DialogShotsTest` now renders each dialog where it appears: `AppBackdrop` at full page size, the dialog's own
  0.62 dim, the card centred, saved full-page as `dN-*-page.png` plus the cropped band. `BubblePanelTest` draws the
  panel on the app's own field instead of the synthetic game wash.
- Sent as samples (before the APK): d1-d6, s-home, s-settings, s-panel.
- Built + signed: `/downloads/fishbot-166.apk`, 166 / 1.7.43, 1,427,271 bytes, cert 54:3E:DB:ED:...:2C:92.
- Not seen: the phone (keyboard over the field, press states, tap targets).

## 01:32 — 167 / 1.7.44: real backdrop blur behind every dialog
- New `ui/DialogField.kt`: when a dialog opens, the page under it is drawn once into a bitmap at 22% size,
  blurred with three box passes (radius 12 at that size), dimmed to 0x80, and that bitmap becomes the dialog
  window's full-screen backdrop. The card sits on it centred.
- Why this path: it is the page itself, blurred, so nothing of it reads through the card, and it does not depend
  on cross-window blur support (`FLAG_BLUR_BEHIND` / `isCrossWindowBlurEnabled`), which some devices disable. It
  works from API 26 up. Cost is one draw plus three small passes per dialog opening, nothing per frame and
  nothing while capture runs.
- Fallback when the page is not laid out yet: 0xE6000000 scrim, still unreadable behind.
- `DialogShotsTest` now renders the dialog's own decor full screen (the backdrop is inside the window), over a
  populated home page, so the render shows exactly what the blur hides.
- Built + signed: `/downloads/fishbot-167.apk`, 167 / 1.7.44, 1,427,271 bytes, cert 54:3E:DB:ED:...:2C:92.
- Not verified: no device here, so the blur has not been seen running on the phone. The render is the real code.

## 01:36 — 168 / 1.7.45: one outlined icon family
- New drawables `ic_line_*` (13 of them): 24dp grid, stroke 1.6, round caps and joins, nothing filled except
  the record dot. Person, overlay/layers, a11y, gallery, bell, bubble, record, play, pause, camera, app grid,
  power, remove.
- Wired: settings rows in `activity_main.xml` (a11y, overlay, gallery, bell, bubble, record), the account row in
  `MainActivity`/`HomeActivity` (person), and every panel row in `BubbleService` (play, pause, record, camera, app,
  power, remove). The panel's per-row `setColorFilter` still colours them, so the red on إغلاق الالتقاط نهائي and
  the label colour on the rest are unchanged.
- Renders: `i-settings.png` (settings rows), `i-panel.png` (panel). Both show one stroke weight across the set.
- Not done: the floating bubble itself (its 303 mark) is unchanged.
- Built + signed: `/downloads/fishbot-168.apk`, 168 / 1.7.45, 1,440,551 bytes, cert 54:3E:DB:ED:...:2C:92.

## 01:38 — 169 / 1.7.46: windows kept, no back control, slower move
- `ui/Chrome.kt`: `Chrome.backControl = false` is the one switch. Settings' back row, browse's back row and the
  gallery's back pill all read it; flipping it to true brings every back control back with no other edit.
- `PageTransition`: 420ms in / 380ms out (was 300/260), and the move now also carries alpha (0.35 -> 1) and a
  0.985 -> 1 scale, so it reads as a window settling rather than a card sliding. Easing stays cubic in/out.
- Dead-end check: every page still has the swipe (SwipeBetween is installed on home, settings, gallery and browse)
  and the system back. Home is the root. Nothing is left with no way out.
- Renders: `n-gallery.png` (no back pill), `n-settings.png` (no back row).
- Built + signed: `/downloads/fishbot-169.apk`, 169 / 1.7.46, 1,423,518 bytes.
- NEXT: the strict token reference he sent (colors, radii, spacing, type, motion) applied through `Surface`,
  `AppBackdrop` and the pages, then the floating bubble redraw.

## 01:40 — correction: the 169 settings render I sent first was stale
- The SettingsTest task was UP-TO-DATE, so the PNG was never rewritten and the copy I attached was the 168 file.
  Re-ran with `--rerun-tasks` (and after `rm -rf app/build/test-results/testDebugUnitTest`): the fresh render shows
  the settings page with no «رجوع» row - only the 303 capsule and the rows. The code was right; my evidence was not.
- Lesson: a render is only evidence when the file's mtime/hash changed after the run. Check md5 against the copy
  I already have before attaching, and use `--rerun-tasks` for harness renders.

## 01:41 — the strict token reference (his final numbers) — to apply next run
Source of truth from here. Values he locked:
- Field: #FF000000. Glow 1 emerald #1F0F3D2E, 82% of width diameter, top-right. Glow 2 gold #1A3A2C0F,
  76% of width diameter, bottom-left. (AppBackdrop currently draws 0x42_10B981 / 0x33_D4AF37 at 0.95w / 0.90w.)
- Card fill #C2181A1F (76%); secondary/KPI/island #AD1C1E24 (68%); pressed #D924272F (85%, touch only).
- Rim top #2EFFFFFF, rim bottom #0DFFFFFF, active gold rim #8CD4AF37, active side glow #1AD4AF37,
  divider #1FFFFFFF at 0.5dp inset 16dp from the right.
- Text: primary #FFFFFFFF, secondary #A6EBEBF5, hint #73EBEBF5. Accent gold #FFD4AF37, iOS blue #FF0A84FF,
  green #FF30D158, red #FFFF453A, orange #FFFF9F0A.
- Spacing: side margin 16dp, card gap 12dp, KPI gap 10dp (3 columns), card padding 16/14, row min height 56dp,
  back pill 36dp wrap_content with 14dp sides, island 36dp collapsed / 64dp expanded, status dot 8dp,
  row icon 20dp inside 34dp, chevron 16dp stroke 1.75dp.
- Radii: card 22dp, KPI 18dp, inner button 14dp, icon bg 10dp, pill 999dp. Rim stroke max 1.0dp.
- Type: Large Title 30/700/36/-0.03, Title 20/600/26/-0.02, KPI 24/700/28/-0.02 tabular,
  Headline 16/600/21/-0.01, Body 15/400/20/-0.005 tabular for numbers, Caption 12/500/16/+0.01.
- Motion: press 0.97 scale / 0.90 alpha / 90ms; release spring 230ms Overshoot(1.25); island expand 260ms
  Overshoot(1.15); sheet 300ms Overshoot(0.8); swipe-down dismiss 110dp; overscroll maxPull 140dp res 0.36.
- Haptics: press KEYBOARD_TAP, toggle CLOCK_TICK, success CONFIRM, error REJECT (API 30+).
- Specular (answered): vertical LinearGradient #14FFFFFF at the card's top edge to #00FFFFFF across the first
  35% of the card height, 8%, no gyro, no circular spot.
- Zero exceptions: two background lights only; inner sheen never above 8%; no Material ripple anywhere
  (no selectableItemBackground); 10dp minimum between elements; no full-width back button (wrap_content only).
- Blur: his 28f is a RenderEffect value; this app blurs a bitmap, so tune the bitmap radius to look like 28px.
Where it lands: Surface (fills, rims, radii, specular), AppBackdrop (the two glows), the page builders for
spacing/type/row heights, the press + island motion, then the bubble redraw.

## 01:58 — 170 / 1.7.47: his icon + the locked back standards
- Icon: `drawable-*dpi/ic_launcher_background.png` (pure black + the two ambient lights at his diameters),
  `ic_launcher_303.png` (the squircle mark at 60% of the 108dp layer, so the safe zone never crops the digits),
  `ic_launcher_303_mono.png` (white digits for themed icons). Legacy `mipmap-*/ic_launcher.png` and
  `ic_launcher_round.png` regenerated at 48/72/96/144/192. The old `ic_launcher_background.xml`,
  `ic_launcher_303.xml`, `ic_launcher_303_mono.xml` are deleted. Preview: `icon-sheet.png` (adaptive circle,
  adaptive squircle, legacy square, legacy round) built from the generated mipmap/drawable output, not the source.
- Back standards: `ui/Back.kt` registers an `OnBackInvokedCallback` on API 33+ (Predictive Back), each page keeps
  `onBackPressed` for below 33, order is: dialog/panel closes itself first, sub-screen returns home, home exits
  (with the double-press guard kept). No AndroidX: this app has no dependencies and the platform dispatcher is
  what the gesture actually routes through.
- Gesture margins: `SwipeBetween` ignores any drag that starts within 24dp of either edge.
- Timings: `PageTransition` 220ms in / 180ms back (his locked values), fade + scale kept.
- Built + signed: `/downloads/fishbot-170.apk`, 170 / 1.7.47, 1,671,032 bytes.
- STILL TO DO: edge haze (top/bottom gradient strips + inset padding + clipToPadding, gradient only), the full
  token pass, the bubble redraw.

## 02:14 — 173 / 1.7.50: panel defect, icon fixes, back motion proven frame by frame
- PANEL (his screenshot: full-height empty glass column): `expandPanel` measured the panel with
  `AT_MOST screenH`, and the panel's background view is MATCH_PARENT, so it filled the screen and the rows sat at
  the top. Now measured with `UNSPECIFIED` height -> the window is the rows it shows. It also grows out of the bubble
  now (scale 0.86 -> 1, alpha 0 -> 1, 220ms, pivot on the bubble's side) instead of appearing beside it.
  Geometry read back from the service: `panel=636x1136 at (369,718) bubble=168x168 at (1023,1202) screen=1233x2673`.
  استئناف greyed out is deliberate: `applyState()` disables it unless capture is running AND paused.
- ICON: adaptive foreground at 46% of the 108dp layer so the squircle's corners clear a circular mask with margin;
  legacy square and round are the mark alone on transparent (no black box). Sheet re-rendered from the mipmaps.
- BACK MOTION: the real bug was `begin = System.nanoTime()` compared against the Choreographer's frameTimeNanos -
  two bases, so elapsed could jump and the page landed at its end position. `begin` is now the first frame's own
  timestamp. OUT 320ms / IN 300ms, alpha 1 -> 0, scale 1 -> 0.96. Proven with `BackFramesTest`, which photographs
  one frame per real frame of the move: the page visibly slides right and fades.
- Settings page leaves as a whole page now (`android.R.id.content`), not only its list.
- Manifest: `android:enableOnBackInvokedCallback="true"`.
- Built + signed: `/downloads/fishbot-173.apk`, 173 / 1.7.50, 1,630,072 bytes.
- STILL TO DO: edge haze, full token pass, bubble redraw.

## 02:40 — 174 / 1.7.51: the master spec pass, and the repo pushed

His master spec (`/downloads/Ios 303 Master Spec-e85364d3.md`) is now the single authority, and the
app has been walked against it section by section.

- §2 colours: one source, `Surface` + `ui-kit/colors.xml`. Done earlier in this pass.
- §3 sizes: KPI cards 10dp apart (`HomeActivity.weight()` is 5dp a side), card padding and screen
  margins 16dp, 12dp between cards, 0.5dp divider with a 16dp inset.
- §4 corners: `RowDrawable` cuts a real superellipse at curvature 4.6f, sampled 14 segments a
  corner, rebuilt only when bounds or radius change. Discs stay discs. Rim 1.0dp, specular 8% to 0
  over the top 35%. No RenderEffect blur: it would run on the same GPU as capture.
- §5 type: `IosTypography` is the six spec styles (30/700/36, 20/600/26, 24/700/28 tnum, 16/600/21,
  15/400/20, 12/500/16) with the spec tracking and line heights. 88 code sites, 39 layout sizes and
  the four `Glass.*` styles route through it; no screen sets a size by hand.
- §6 motion: press 0.97/0.90 over 90ms, return 230ms at Overshoot(1.25); haptics wired on the
  settings page - tick on rows that flip something, confirm/reject on the safety check.
- §7 haze: home, settings, gallery grid and browse all wear it now.
- §8 back: platform `OnBackInvokedDispatcher`, sheet then subscreen then exit, 24dp side zones,
  220ms in / 180ms out timed from the first frame.
- §9 icon: unchanged, his own 303.
- Settings: status muted when off with red only for a fault, the 303 mark gold like home, and the
  empty preview collapsed from a 190dp block to a 56dp placeholder row.

Built + signed: `/downloads/fishbot-174.apk`, 174 / 1.7.51, 1,634,168 bytes.

Repo: the tree had no git history at all. Initialised on `main`, committed on top of the remote's
`c456b53`, and pushed as `b8ee03c5af36df616cf3690d1764430ff562b3e2`. The first push was refused
because the token had no `workflow` scope and the tree's `.github/workflows/build.yml` differed from
the repo's; the repo's copy was restored into the commit (local edits kept at
`/workspace/fishbot-local-build-workflow.yml`) and the push then went through. Never force.

STILL TO DO: bubble redraw; press feel, tap targets and the panel checked on his phone (no device
here); the capsule word question is still open with him.

## 12:29 — 175 / 1.7.52: the hero card is a card

He circled the 303 hero on home and asked "شايف دا؟". It was not a card: it was two `GlassView`
layers (the bubble's 5-layer glass, with its own body tint and a radial light bloom) plus a state
cross-fade through them. That is the grey plate with the smudge in his screenshot.

Now `badge.background = Surface.card(this)`, the same call as every other card. Sampled in the
render (1233x2673): hero body #121317 at left, centre and right; KPI cards #121317; row card
#121418; specular #212226 at the top edge falling to #121317 by 35% of the height. The digits are
#D4AF37 at 24sp bold. The glass layers, their fields and `crossFadeBadge` are deleted.

State colour no longer lives on the card or the digits - the dot and the island word carry it.
`Mark303.badge(glass = true)` is now dead code (nothing calls it). The bubble over the game still
uses `Surface.disc` + `SquircleDrawable`; left alone on purpose, reported to him.

Built + signed: `/downloads/fishbot-175.apk`, 175 / 1.7.52, 1,634,168 bytes.
Pushed: `518c5bbcb6e58136c847ed8b6a5b2d10954ee15b` on main.

## 12:37 — 176 / 1.7.53: Style 1 everywhere, Style 2 saved

He named the two looks and chose Style 1 for the whole app.

**Style 1** (default, `Chrome.Style.STYLE_1`) - his own definition: "نفس تصميم مستطيل ٣٠٣ بالألوان
بالنعومة بالاستدارة هيتطبق على جميع التطبيق". The 303 card's smoked body tint, one soft light from
the upper left, the aqua-to-gold refraction ring on the inside edge, a 1dp rim, the superellipse
corner. The hero keeps its stacked `GlassView` layers and its state cross-fade.
**Style 2** (`Chrome.Style.STYLE_2`) - the flat single-material card of build 175 ("بس احفظ النسخه دي
لانها حلوه بردو"): one dark fill, one vertical specular over the top third. Saved as a whole design,
not only an apk: the constant, the `glass = false` branch in `RowDrawable`, and
`/downloads/fishbot-175.apk` (175 / 1.7.52).

How Style 1 is built: `RowDrawable` paints body tint, radial light at 0.28w/0.14h (never mirrored for
RTL), refraction and rim on the one superellipse path, so every `Surface.card / row / kpi / control /
panel` call inherits it. Light strength follows height - 0.87 of the hero's on a 56dp row, damped to
0.62 above 96dp so a tall card does not go white.

Sampled in the renders: hero #3C3C3C (byte-identical to the 174 render at six points), KPI #505050,
home row #1F1F1F, settings rows #2C2C2C / #303030 / #393939 / #272727, gallery chip #3A3A3A, browse
card #4C4C4C, field #000000.

The settings page had two materials fighting because the drawable swap compared constant states and
missed some rows; every block there is now the one card, chosen by shape and size.

Built + signed: `/downloads/fishbot-176.apk`, 176 / 1.7.53, 1,638,264 bytes.

## 12:41 — 177 / 1.7.54: the light scaled to the card

176 was rejected: the light's radius was tied to the card's longest side, so a small card sat almost
entirely inside the highlight and read as a grey slab. The rule now:

- radius = half the card's **shorter** side, so the light dies by about 45% of it.
- centre = `min(0.28w, 0.55h)` across and `0.22h` down, so the peak sits in the top-left corner of a
  wide row instead of floating in the middle of it.
- intensity = `86 x (64dp / height)`, clamped 0.45 to 1: a 56dp row gets the hero's strength, a tall
  card gets less, so its average never climbs.

Discs and dividers are exempt from the glass: a dot, an icon holder or a "..." chip keeps its own
fill and the spec's hairline rim (#2EFFFFFF / #0DFFFFFF at 1dp), never the card's bright edge.

Sampled, all inside the band he set (#101111 body, peak #45 to #60 at the corner):
home hero #454545 / #3C3C3C / #2B2B2B (unchanged from 174), home KPI #3B3B3B / #272727 / #171717,
home row #131313, settings five cards #2D2D2D / #141414 / #181818 / #171717 / #181818, gallery chip
#272727, browse card #353535 / #292929 / #151515, field #000000.

Built + signed: `/downloads/fishbot-177.apk`, 177 / 1.7.54, 1,638,264 bytes.

## 12:57 — 178 / 1.7.55: his own card recipe, literally

His critique, verbatim, supersedes every radial experiment: every card, row and inner button takes
the 303's squircle, its `#C2181A1F` body, its 1dp rim (`#2EFFFFFF` top to `#0DFFFFFF` bottom, no
extra brightness at the sides) and one **full-width vertical** gradient from `#1AFFFFFF` at the top
edge to `#00FFFFFF` by 35% of the height. No `RadialGradient` anywhere, including the play button and
the gold row. The 303 stays a touch brighter than the rest - it keeps its own jewel light - and the
two ambient background lights stay.

Found while doing it: `Surface.row` returned a `StateListDrawable`, which swallowed the gradient - rows
had the rim but a flat body. Row, card and control are single drawables now; the press is answered by
the spring.

Measured on the home render (luminance): KPI top edge 63 then 41/40/39/37/36/35/34/33/31, and 41 at
x = 80/200/360/520/640 on the same row; wide row 46 then 43/41/40/38/37/36/34, body 20 from 35% down;
303 hero 95/86/60/43 - brightest on the page. Settings row 42/37/27/19, browse card 40/38/31/19.

Built + signed: `/downloads/fishbot-178.apk`, 178 / 1.7.55, 1,638,264 bytes.

## 13:09 — the top-light comparison, and the naming settled

He settled the naming: there are two systems, no third. **Style 1** is the iOS glass system, the one
the 303 card matches. **Style 2** is the flat card he asked to keep. `Chrome.style` is back to those
two values; the Style 3 name is gone.

The open question is narrower than the last few passes: our wide cards read flat next to the 303. The
badge's top edge sits at luminance 95 against a body of 19 (5:1); the wide cards at 41 against 20
(2:1). Three home renders were produced with one variable - the top-light alpha - everything else
identical:

| render | alpha | top edge | 22% down | body |
|---|---|---|---|---|
| /downloads/spec-10.png | #1AFFFFFF | 41 | 23 | 19 |
| /downloads/spec-18.png | #2EFFFFFF | 59 | 26 | 19 |
| /downloads/spec-26.png | #42FFFFFF | 77 | 30 | 19 |

The tree ships 10% (`Surface.SPECULAR = 0x1AFFFFFF`) until he picks. Matching the badge exactly would
need about 32% (#52FFFFFF); that one has not been rendered.

`Surface.applyTo(context, root)` now walks a screen and gives every legacy drawable the spec surface
(bg_row / bg_panel / bg_card / bg_glass_card → card, bg_chip / bg_badge / pills → inner button), so no
page is half converted. Wired into home, settings, gallery and browse.

## 13:39 — 180 / 1.7.57: the corner bug, the corner light, taller cards

His two corrections, and the corner bug was real.

- **The radius was not being drawn.** `RowDrawable` sampled a superellipse at curvature 4.6f, which
  pulls into the straight edge almost at once: 18dp drew as roughly 6dp. It is a plain circular arc
  now, so the drawn span equals the written radius.
- **Radii** raised to hit his 0.25-of-height proportion: 24dp rows and KPI tiles, 26dp cards, 16dp
  inner buttons, 12dp icon backgrounds.
- **The light is no longer full width.** A soft elliptical wash anchored at the top-left corner: 40%
  of the width across, 35% of the height down, no visible edge. Across a wide row: rim 70, then 39,
  34, 27, body 20 from x=300 of 728; down the left edge 64, 34, 22, body.
- **Cards are taller**: rows and KPI tiles 64dp (were 56dp) on home and settings; 12dp gap and 16dp
  margins unchanged.

Measured corner ratios (span / height, the way he measures): badge 0.241, KPI 0.213, wide row 0.177.

Built + signed: `/downloads/fishbot-180.apk`, 180 / 1.7.57, 1,638,264 bytes.

## 13:46 — 181 / 1.7.58: the whole app on the home look

Home is his approved reference; everything else matches it in this build.

- Rows and KPI tiles 72dp (were 64); gap 12dp and margins 16dp unchanged.
- Radii 28dp rows/KPI, 30dp cards, 20dp buttons, 14dp icon backgrounds - circular arcs.
- Sheen #2EFFFFFF (18%), an elliptical wash anchored at the top-left corner, 40% of the width and 35%
  of the height, dying before the middle.
- Gallery tiles take the same 28dp corner (were 14dp).

Measured corner span / height: badge 0.241, KPI 0.233, wide row 0.177. Sheen across a wide row: rim
70, then 55, 45, 32, body 20 from x=300 of 728.

Still not converted: the floating bubble (Surface.disc ring + the kit's SquircleDrawable body). It is
the overlay control he approved; converting it touches the drag and stop paths, so it waits for his
word.

Built + signed: `/downloads/fishbot-181.apk`, 181 / 1.7.58, 1,638,264 bytes.

## 13:47 — 182 / 1.7.59: the gallery tiles' corner, and why the bubble stays

The tiles were clipping with `clipToOutline` while their picture drew straight over the frame, so the
corner existed on the outline and nowhere on the pixels. `ui/RoundedFrame.kt` now clips its own canvas
to a 28dp rounded path before drawing, and `item_frame.xml` uses it as the tile root. Real in any
renderer, and visible in the render.

The floating bubble is not converted on purpose: it is a circular control that paints its own body,
gloss, ring, glyph and dot every frame with its own paints, and its hit area is that circle. Swapping
in `Surface` would leave those painting over a new body, and changing them touches the drag and stop
paths. It needs its own change with its own verification.

Built + signed: `/downloads/fishbot-182.apk`, 182 / 1.7.59, 1,638,264 bytes.

## 14:13 — 183 / 1.7.60: sheen, grain, float, one rounding, shared badge, spec motion

- Sheen #42FFFFFF (26%), anchored at the top-left corner, reaching 46% of the width and 42% of the
  height so it dies just before the middle. Measured across a wide row: rim 71, 59, 43, 28, body 20.
- Grain: a static 64px noise tile at alpha 10, tiled and clipped inside each shape, built once.
- Floating: a 3dp halo just outside every surface. Not a black drop shadow - black on a #000000
  field is invisible, so the halo is what reads as depth.
- One rounding proportion from one place: 0.24 of the shorter side, capped at 34dp; circles stay
  circles.
- The badge is one shared component (`Mark303.badge`): same stacked glass, same 24sp bold gold digits
  on home and settings, radius 22dp (~0.34 of its 64dp height).
- Motion from the spec's section 6 literally: press 0.97/0.90 90ms, release 230ms Overshoot(1.25);
  island 260ms Overshoot(1.15) (was 1.25); overscroll pull 140dp at 0.36 (was 160); haptics
  KEYBOARD_TAP / CLOCK_TICK / CONFIRM / REJECT. Edge haze is section 7.
- Taste: settings stat numbers 20sp medium (were 24 bold), gallery tiles carry the card rim over the
  picture, dialog and panel buttons use the rounded material instead of pills.

Not shipped, on purpose: real blur (RenderEffect 28f) because it shares the GPU with capture; the
entry stagger, accordion height animation and dialog scale-in because an animation cannot be verified
in a still render and I will not ship what the render cannot show. The bubble still paints its own
body and ring.

Built + signed: `/downloads/fishbot-183.apk`, 183 / 1.7.60, 1,642,360 bytes.

## 14:16 — 184 / 1.7.61: chips are pills, motion in, frames as proof

- Chips and short controls are pills again (spec section 4, 999dp on the short side): `Surface.pill`
  is the one place, and the shared conversion pass sends every legacy chip to it. The gallery header
  chip and "مسح الكل" were boxy after the 0.24 proportion; they are pills again.
- Motion: cards settle in staggered (200ms each, 24ms step) from `Motion.settleIn`, called from the
  same pass as the material; dialogs scale and fade from 0.96 over 200ms. Press 0.97/0.90 90ms and
  release 230ms Overshoot(1.25) unchanged; island corrected to 260ms Overshoot(1.15); overscroll
  corrected to 140dp at 0.36; haptics per spec.
- Proof: `MotionTest` captures frames with the clock advanced between draws - `/tmp/render/motion-0..4.png`.
  Frame 0 differs from frame 2, frame 2 equals frame 4, so it moves and settles. Still renders are
  unaffected (home render byte-identical to before).
- Open: the accordion rows still change height instantly; the chevron already rotates. Animating that
  height touches the taught-row path, so it needs its own frame harness first.

Built + signed: `/downloads/fishbot-184.apk`, 184 / 1.7.61, 1,642,360 bytes.

## 14:18 — 185 / 1.7.62: the pill fix that mattered

`Surface.material` built its drawable with `radiusFraction = ROUNDING_FRACTION` (the 0.24 constant)
instead of the parameter it was handed, so `Surface.pill()` was silently drawing the card radius. That
is why three builds produced byte-identical gallery renders: the code really was drawing the same
pixels, and the render was right.

Fixed: the parameter is honoured, 0.24 is only the default. Gallery chips now call `Surface.pill` and
measure 0.29 of their height instead of 0.10 - semicircular ends, confirmed in the render.

Built + signed: `/downloads/fishbot-185.apk`, 185 / 1.7.62, 1,642,360 bytes. Capture and attach
hashes printed and equal (`21418e4f...`).

Open: the accordion height animation. The home page rebuilds itself on toggle (`build()`), so animating
the opened section needs a post-build hook rather than a simple visibility animation - it touches the
taught-row path, so it gets its own harness and its own build.

## 14:22 — 186 / 1.7.63: the icon on the app's own material, and the navigation beat

- Icon: same 303 and gold, new material - black field with the two ambient lights, the card at
  #C2181A1F, the top-left sheen at #42FFFFFF dying before the middle, the 1dp rim #2EFFFFFF to
  #0DFFFFFF. Adaptive background + foreground + monochrome at 432px and legacy square/round at five
  densities; the card sits at 62% of the canvas, inside the safe zone. Previews in /downloads as
  `icon-186-full.png`, `icon-186-masked.png`, `icon-186-sizes.png`.
- Navigation: page move 240ms in and out (was 220/180), ease-out, no overshoot; the content fades up
  40ms behind the page so the two do not land together. One direction language: back is the same move
  reversed, and system back, the in-app back and the bubble all go through `PageTransition`.
- Open: the accordion height animation. The home page rebuilds itself on toggle (`build()`), so the
  section is constructed at full height and there is no view to grow. `Motion.expandHeight` and
  `Motion.turnChevron` are written and waiting; wiring them means hooking the rebuilt section after
  layout, which is the taught-row path, so it gets its own run and its own frames.

Built + signed: `/downloads/fishbot-186.apk`, 186 / 1.7.63, 1,523,670 bytes.

## 14:24 — 187 / 1.7.64: water glass, not near-black

On his screen #C2181A1F read as a black page with faint shapes. The fill is a translucent white
scrim now: cards and rows **#1AFFFFFF** (10%), KPI tiles **#14FFFFFF**, pressed **#2AFFFFFF**, the
overlay panel **#24FFFFFF**. The rim, the sheen, the grain and the gold are unchanged; the grain is a
light noise tile, so it lifts rather than eats the surface.

Measured on the home render: card centre 25 (was 19), card top-left under the sheen 78, row centre 24,
field 0.

The accordion height animation is wired on the open path (`Motion.expandHeight`, 230ms, ease-out, 30ms
stagger, content fading in) and compiles, but it has no frames yet.

Built + signed: `/downloads/fishbot-187.apk`, 187 / 1.7.64, 1,523,670 bytes.

## 14:25 — 188 / 1.7.65: the 16% notch, with a comparison to choose from

- Cards and rows #29FFFFFF (16%), KPI tiles #24FFFFFF (14%), pressed #3DFFFFFF, overlay panel
  #38FFFFFF. Rim, sheen, grain and gold unchanged; still translucent, never opaque grey.
- `Surface.ROW_FILL` and `SECONDARY_FILL` are swappable fields, so a notch is one constant and a
  rebuild. The three-notch comparison is `/downloads/fill-compare.png` (10 / 16 / 22 side by side).
- Measured card-centre luminance: 25 at 10%, 40 at 16%, 54 at 22%; top-left under the sheen 78 / 89 /
  100; the field stays 0.

Built + signed: `/downloads/fishbot-188.apk`, 188 / 1.7.65, 1,523,670 bytes.

Still open: the accordion frames.

## 14:29 — 189 / 1.7.66: black surfaces, the blur eased, sheen down

He corrected the last two instructions: "انا بقول هنا علي الضبابيه" - he meant the blur, not the fill.

- Fill back to black glass: #C2181A1F on a #000000 field, KPI tiles #AD1C1E24, panel #C2181A1F. Measured
  on the home render: field 0, card centre 19, rim at the top edge 78.
- The dialog backdrop blur eased: three box passes at radius 6 (was 12) in the 22%-scale bitmap, dim
  0x66 (was 0x80) - shapes you can see but not read. It runs once when the dialog opens, not per frame.
- Sheen one notch down: #24FFFFFF; measured at the card's top-left 50 (was 56, then 78).
- Limit, reported to him: the floating bubble sits over another app's window, so Android gives it no
  pixels to blur; that panel stays a dark fill.

Built + signed: `/downloads/fishbot-189.apk`, 189 / 1.7.66, 1,523,670 bytes.

Still open: the accordion frames.

## 14:30 — 190 / 1.7.67: the accordion animation is NOT shipped, and why

The accordion harness ran five frames with the clock advanced between them and all five were
byte-identical: `Motion.expandHeight` does not move the row in the renderer. Either the post-layout
hook never runs before the frames, or the ValueAnimator is not ticking in that mode. Either way there
is no proof that the animation works, so the wiring was removed rather than shipped: 190 behaves
exactly like 189 with the instant accordion.

`Motion.expandHeight` and `Motion.turnChevron` stay in the kit, unused, for the next attempt.

Built + signed: `/downloads/fishbot-190.apk`, 190 / 1.7.67, 1,523,670 bytes.

## 14:31 — interface closed, recording engine scoped

Interface is closed at 190 / 1.7.67 (he has 189/190; the accordion motion is shelved, not shipped
broken). New target, his words: "انسي انه يعمل حدث واحد انا عايزه يعمل كل الأحداث" - a taught routine
per event, and a recogniser that picks the right one.

Read `capture/TreeSnapshot.kt` before committing to an approach. What it carries today, per labelled
node: `text` (text + contentDescription), `bounds`, `clickable`, `kind` (className, last segment), plus
`packageName`, `takenAt`, `visited`, `clickableCount`. Bounded at 400 nodes / depth 30.

Missing for recognition: `viewIdResourceName`, hierarchy (parent/depth/order), state flags (selected,
checked, enabled), and any screen-level fingerprint.

Cheapest signals, in order: (1) a fingerprint of the sorted labelled texts plus node resource ids, if
the game hands text to Android at all; (2) if the tree is empty because the game draws into one
surface, a coarse hash of a fixed region - the event title band - from the frames the app already
captures, which is what `ScreenDiff` is for. Which world his game is in is a device question: one
tree-page screenshot on the event screen and one on the account screen settles it.

## 14:58 — bubble behaviour, speed, transitions, icon (build 196 / 1.7.73)

**Bubble.** git diff 175..HEAD shows the whole capture package byte-identical, so no line in the
bubble changed. The shared thing it does use — `Surface.panel()` for the panel's background — was
taken over by the glass pass: `Surface.material()` returns `GlassCardDrawable(...)` for every
plain-rim surface. Fixed with `Surface.overlayPanel()`, which always returns the 175 flat material.
Hide/show restored per his final word: a11y window-state change -> `ForegroundApp` -> bubble
visibility; ours = GONE (panel collapses), anything else = VISIBLE; screen-on re-reads it; a11y off
means it never hides. `BubbleBehaviourTest` (4 tests) covers drag / tap / hold / hide-show.

**Speed.** Card material baked once into a shared per-size bitmap: home 31.07 -> 20.13 ms/frame,
settings 26.56 -> 20.02 (software raster, 1233x2673, comparable not device GPU). `UiFrames` now
reports p50/p95/worst on the tree page, from the phone.

**Transitions.** Window-level 340 open / 280 back. The real cause of "no animation": the platform
decelerate curve spends 0.85 of its travel in the first 85ms. Replaced with pathInterpolator
(0.25, 0.10, 0.25, 1.0) — eased 0.00/0.41/0.80/0.96/1.00 at 0/85/170/255/340ms, 14% travel.

**Icon.** The green cast was the `<monochrome>` layer: a themed-icon launcher tints the whole icon
from it. Removed from both adaptive XMLs. Rebuilt to spec 9 (black field, emerald #0F3D3E upper
right, gold #3A2C0F lower left, 80% card, 1px rim, sheen, "303" #D4AF37 sampled 212,175,55).

**Open:** page-background blur (dialog only, radius 6->10); the text recogniser; spec 10 line 4
(the flat path still uses a radial corner light — flagged, not hidden). Push pending: commit
f0fb5fa is local, the box has no credentials.

## 16:25 — 203 / 1.7.80 (home order, accounts removal step 1)

- Home order: start button at the top, then `temporaryRunBlock()` (autopilot + a run button per
  taught event), then teach, then KPIs, accounts card, events card, status. **End state he stated:
  once training is done the start button and the bot-run button become ONE primary action** - so
  the temporary block must never be treated as two permanent buttons.
- Accounts removal step 1 done: taught rows live in `filesDir/window`, migrated from every
  `accounts/<id>/window` by copy + read-back verify, originals left in place, marker idempotent.
  `EventRows` reads shared first, then the account folder, deduped by name.
- Game package is learned, never hardcoded; system surfaces (systemui, sidegesturepad, smart
  capture, launchers) are refused so an overlay cannot be stored as the game.
- Travel is now full width (nav_enter 100%p, nav_exit -30%p, pop mirrored, 340/280ms).
- Card fills lowered to #9E181A1F / #7A1C1E24 for translucency; NO blur behind them yet.
- BLOCKER: the screenshot test runs past 115s in this box and is killed before it draws, so no
  render has been produced since 14:06. Next run: build a render-only harness first.
