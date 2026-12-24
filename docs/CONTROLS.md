# Every control, one by one

Read from the code, not from memory: size and material come from `res/layout/activity_main.xml`,
function and destination from the handler in `SettingsPage.kt` (line numbers are the current file).
`verified` means the row has been checked against a render; blank means the code was read but no
render has been looked at yet for that control.

The switches are all `dev.glasskit.GlassSwitch`, which owns its own size (46x28dp or 62x31dp) and
refuses to be resized by a layout - one size everywhere, by construction.

## Settings page

| control | type | size | material | what it does | where it goes | verified |
| --- | --- | --- | --- | --- | --- | --- |
| `tvLargeTitle` | TextView | wrap | none (gold text) | the page title, shrinks on scroll | - | yes |
| `btnPrimary` | Button | wrap x 48dp | `Surface.control` | `performPrimaryAction()`: starts a capture | stays on the page, the note under it answers | yes |
| `tvStopFinal` | TextView | wrap x 36dp | `bg_chip` | stops the capture service | stays, shows the stopped note | yes |
| `swRecord` | GlassSwitch | 46x28dp | own glass | `toggleRecording()` | starts or stops the capture | yes |
| `rowRecord` | LinearLayout | 60dp | `bg_row` | same as the switch, plus a tick | - | yes |
| `rowGallery` | LinearLayout | 60dp | `bg_row` | `onOpenGallery` if the deck is hosting, else `GalleryActivity` | gallery page | yes |
| `rowTree` | LinearLayout | 60dp | `bg_row` | `onOpenTree` if hosted, else `BrowseActivity` with `LEVEL_TREE` | browse page | yes |
| `rowA11y` | LinearLayout | 72dp | `bg_row` | `openAccessibilitySettings()` | the system's accessibility screen | yes |
| `rowOverlay` | LinearLayout | 72dp | `bg_row` | `openOverlaySettings()` | the system's overlay permission screen | yes |
| `rowNotif` | LinearLayout | 72dp | `bg_row` | `openNotificationSettings()` | the system's notification settings | yes |
| `rowBubble` / `swBubble` | row + GlassSwitch | wrap / 62x31dp | `bg_row` | `toggleBubble(wanted)` | the floating bubble on the phone's screen | yes |
| `rowAuto` / `swAuto` | row + GlassSwitch | wrap / 62x31dp | `bg_row` | `setAuto(wanted)` | the saved auto setting | yes |
| `tvBubbleRemove` | TextView | wrap x 36dp | `bg_chip` | `removeBubbleFromScreen()` | closes the bubble | yes |
| `btnCatchMinus` / `btnCatchPlus` | TextView | 44x44dp | none (text) | `changeCatchLimit(-1/+1)` | `tvCatchLimit` | yes |
| `btnRate5s`..`btnRateHalf` | TextView | 0dp x 38dp (weighted) | chip when selected | `setSaveInterval(5000/3000/2000/1000/500)` | the capture's save rate | yes |
| `catchTableRows` | LinearLayout | match | rows built in code | one row per catch, `editCatchLimitRow` | a dialog | |
| `configRows` | LinearLayout | match | rows built in code | `editConfigSetting(entry)` | a dialog | |
| `eventsSection` | LinearLayout | match | rows built in code | the saved events list | - | |
| `previewPanel` | FrameLayout | match x 190dp | `bg_row` | the last capture's preview | - | yes |
| `tvNote` | TextView | match | none | the answer to the last action | - | yes |
| `pageHeader` | LinearLayout | match | none | holds the 303 card and its tagline | the card is hoisted out of it when pinned | yes |
| `bottomFog` | View | match x 120dp | `bg_bottom_fog` | the edge fade at the bottom | - | yes |

## Home page

No layout file: every row is built in `HomeActivity`. All of them wear `Surface.row` (the rows' own
28dp radius, one fill, one rim), the 303 card wears `GoldPlate`, and the three counters are
`Surface.kpi`.

| control | size | material | what it does | where it goes | verified |
| --- | --- | --- | --- | --- | --- |
| 303 card | 84dp floor, never a cap | `GoldPlate` | `onBadgeTap()` | opens the settings page | yes |
| settings row | wrap | `Surface.row` | `openSettings()` | settings page, same as the card and the swipe | yes |
| capture row | wrap | `Surface.row` | starts or stops a capture | stays, the state ring answers | yes |
| auto row | wrap | `Surface.row` | `setAuto` | saved, the switch answers | yes |
| monitor row | wrap | `Surface.row` | monitoring only mode | saved | yes |
| three counters | 1/3 each | `Surface.kpi` | nothing - they report | - | yes |
| events row | wrap | `Surface.row`, primary | toggles the list open | the list under it | yes |
| event row | wrap | `Surface.row` | `runRow(row)` or `teachRow(row)` | runs the recorded event | yes |
| event detail | wrap | none (inside the row) | shows the steps of that event | - | yes |

The card is the button on this page: it is the same width, the same height floor and the same
material as the rows, and nothing floats over it.

## Browse page

Built in `BrowsePage`, one render method per level, and the level decides what is on the page:
`LEVEL_TREE` (the tree), `LEVEL_ACCOUNT` (one account), `LEVEL_MODES` (the game modes for that
account), `LEVEL_MODE` (one mode), `LEVEL_ROW` (one recorded event). Every row is `Surface.row`;
chips and the add-account control are `Surface.pill`; the number tiles and the overflow control are
`Surface.disc`; the teach control is `Surface.gold`.

| control | level | material | what it does | where it goes | verified |
| --- | --- | --- | --- | --- | --- |
| add account (`+ إضافة حساب`) | tree | `Surface.pill` | adds an account | the account level for it | |
| account tile | tree | `Surface.row` | `open(LEVEL_ACCOUNT, accountId)` | that account | |
| overflow (`⋯`) | tree | `Surface.disc` | `accountMenu(accountId)` | a menu | |
| teach control | account | `Surface.gold` | `startIdentityTeach(accountId)` | the on-screen teaching flow | |
| game modes row | account | `Surface.row` | `open(LEVEL_MODES, accountId)` | the modes list | |
| node row | tree | `Surface.row` | opens the node | the row level | |
| event card | tree/account | `Surface.row` | `openRow(accountId, row.id)` | that event | |
| run inside the event | row | `Surface.row` | `runRow(rowId)` | runs it; warns if the steps were never taught | |
| mode row | modes | `Surface.row` | `openMode(accountId, mode.id)` | that mode | |
| run inside the mode | mode | `Surface.row` | runs it; warns if not taught | - | |

## Gallery page

Built in `GalleryPage`, with its own layout (`galleryRoot`) rather than the shared one.

| control | material | what it does | where it goes | verified |
| --- | --- | --- | --- | --- |
| back | layout chip | `closePage(source = TAP)` | the page under it | |
| system gallery | layout chip | `btnSystemGallery` | the phone's own gallery app | |
| clear all | layout chip | `confirmClearAll()` | a confirmation first | |
| delete selected | layout chip | `deleteSelected()` | deletes the chosen pictures | |
| cancel selection | layout chip | `leaveSelectionMode()` | back to browsing | |
| filter chip | `Surface.pill` | filters by event | - | |
| thumbnail | none - the image is the control | selects it, or opens it | the viewer | |

Nothing on either page was checked against a render for this file yet; that is the next pass.
