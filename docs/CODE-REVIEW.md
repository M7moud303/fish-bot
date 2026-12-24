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
2. **`PageEnter` has no callers.** `PageMotion` is still used and tested (`PageMotionTest`), but
   `PageEnter.install` is referenced only by a comment in `NavTrace`. It is the old in-window push
   that the deck replaced. Deleting it would shrink the surface, but the user's rule is that nothing
   is removed without being asked, so it stays until he says otherwise.
3. **`SettingsPage` does its storage reads on a raw thread and posts back with `runOnUiThread`.**
   Fine today, but if the page is closed while the read is in flight the post still runs against a
   detached view. A null-check on the view before the post is a two-line fix; the review did not
   make it because it needs a test that closes the page mid-read to prove it.

## Needs a decision

- The three items above are all "safe only after a render or a test proves it". None of them is a
  crash or a data loss; they are tidiness and leak-hygiene. The recommendation is to do them one at
  a time, each with its own render, rather than in one sweep.
