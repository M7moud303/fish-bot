# Code review

Read through the app's Kotlin sources with the shipped build in mind: does anything here leak, spin,
run off the UI thread, or keep a view alive after its page is gone. Findings are in three groups:
what is fine, what is worth a change, and what needs a decision before anyone touches it.

## Checked and fine

- No `GlobalScope` anywhere: nothing outlives its owner by accident.
- Only three raw `Thread {}` starts in the whole app (`HomeActivity` migration, two in
  `SettingsPage`), and each is a one-shot migration or a short read that reports back through
  `runOnUiThread`.
- 55 `runCatching` sites: the code fails soft everywhere it touches storage, the service and the
  platform. That matches the rule that no exception text ever reaches his screen.
- No `TODO`, `FIXME` or `XXX` left in the sources.
- Every fog capture goes through one throttled path (`MIN_GAP_MS`), so nothing draws the page small
  and blurs it on every layout change.

## Worth a change

1. **Nine view listeners are added and two are removed.** `SettingsPage` adds three
   (`addOnLayoutChangeListener`, `addOnScrollChangedListener` twice over), `HomeActivity` two,
   `EdgeToEdge` two, `CardBlur` and `PageTransition` one each. On a page that is built once per
   activity this is harmless, but `SettingsPage.start()` can run again on a rebuilt page, and each
   run adds another set. The fix is to keep the listener references and remove them in `start()`
   before adding, or to add them once behind a flag. Not changed yet: it needs a render after the
   change to prove the pin and the fog still track the scroll.
2. **`PageEnter` had no callers.** `PageMotion` is still used and tested (`PageMotionTest`), but
   `PageEnter.install` was referenced only by a comment in `NavTrace`. It was the old in-window push
   that the deck replaced. Removed on the owner's word; it stays in git history.
3. **`SettingsPage` does its storage reads on a raw thread and posts back with `runOnUiThread`.**
   Fine today, but if the page is closed while the read is in flight the post still runs against a
   detached view. A null-check on the view before the post is a two-line fix; the review did not
   make it because it needs a test that closes the page mid-read to prove it.

## Needs a decision

- The three items above are all "safe only after a render or a test proves it". None of them is a
  crash or a data loss; they are tidiness and leak-hygiene. The recommendation is to do them one at
  a time, each with its own render, rather than in one sweep.

## Standing rule: every sub-page is blur glass

His words: any sub-page background should be blurred, and the page before it is visible through it.
So this is a rule every page has to satisfy, not a one-off fix, and it is checked page by page:

1. A page that is not home or settings paints its surface with `BlurPageSurface`: a real capture of
   the page it covers, blurred with the same capture-and-blur the 303 card uses, with a light tint
   over it so text stays readable. A flat fill is a failure, and so is a tint heavy enough to hide
   the blur behind it.
2. The page it blurs is the one it came from, handed over by whoever adds the page to the deck
   (`PageDeck.pageUnder`). A page added with no source falls back to the field's colour and is a
   failure of the rule, not a valid variant.
3. The blurred surface sits under everything else on the page: content, rows, the back circle.
4. It holds during the deck move, not only at rest.

Pages checked so far: browse and gallery, both by render. Any page added later starts at "not yet
checked" until a render shows the page underneath through it.

### The numbers, fixed by the owner

These are not per-page choices any more. A new sub-page takes them from `BlurPageSurface`; it does
not pick its own.

- Tint over the blur: **45%** of the page colour (`#7314171C`).
- Blur radius: **5**, in the same capture-and-blur units the 303 card uses.

Where the dial landed, and why: the tint went 85 -> 65 -> 54 -> 45%, and the blur went 6 -> 3 -> 6
-> 5. The blur came back up because he needs the page's text behind to stay unreadable; the tint
came down because he needs the page's own shapes to read. At 45% and 5 both hold on the settings
page behind: the gold card's glow and the row blocks read, no word does.

Pages checked against it: browse and gallery, both through the one `BlurPageSurface` class, so the
numbers cannot drift between them.
