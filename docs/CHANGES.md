# What changed after 232

Written for the person using the app, not for the build. Every line is something that was done, and
the last section is what was not.

## Fixed

- **The fog under the card can be seen at all now.** It was a dark wash over a near-black page, so
  the blur was invisible however good the blur was. The band is lifted instead: a faint light that is
  strongest at the card's bottom edge and gone at the far end, and its mask starts and ends at zero,
  so it never draws a straight line across the page.
- **The band under the card peaked at the wrong end.** It was strongest at its far edge, 96dp below
  the card, and transparent at the card itself. It is strongest at the card now, which is what
  "the fog hugs it" means.
- **Home is on the same background as every other page.** Home painted its own opaque grey-blue
  gradient over the app's field, so it was the one screen whose background differed from settings,
  browse and gallery. That gradient is gone and the shared field shows through.

- **The move between home and settings follows the finger.** It was subtracting the finger's travel,
  so a leftward drag carried both pages rightward - the content moved against the hand. Settings now
  comes in from the left exactly as far as the finger pulls it, and goes back the same way.
- **Settings opens at a third of the way across instead of nearly the whole screen.** The release
  rule was two overlapping tests, so every drag between 28% and 72% snapped back home.
- **A second tap no longer starts a second move.** Each tap used to start its own animation from its
  own starting point, and the two fought over the same pages.
- **The 303 card's top rim is no longer cut by the status bar.** It sat at a flat 14dp from the
  window edge; it now sits at the page's own content top, which includes the status bar.
- **The fog's edge fades instead of stopping at a line.** The band's mask had two stops and the band
  was 56dp; it has four stops now and 76dp, so the blur reaches nothing before the band ends.
- **A new blur capture dissolves over the old one** instead of replacing it in one frame, so the
  band no longer pops when the page stops moving.
- **The gallery page opens.** It looked up its own root before setting its content, so opening it
  threw an exception every time.
- **The live dot no longer stacks animations.** Its guard checked a field that is always empty for
  the animation it used, so every refresh started another endless breath on top of the last.
- **Rebuilding the card cannot leave a copy behind**, and the scroll listener that watched the card
  is set once per page instead of once per card.
- **The settings page has the same top fog as every other page.**
- **One meaning for one motion everywhere:** a rightward drag goes deeper, a leftward drag comes
  back.

## Changed

- The page that opens from a tap on settings is now built inside the same window as home, so the
  move is two live pages instead of a window animation.
- The deck holds a stack of pages rather than two fixed slots. With two pages nothing looks
  different; it is the step that lets the rest of the pages move the same way.

## Not done yet

- **Browse and gallery still open as their own windows, with their own transitions.** Making them
  move like home and settings means turning each into a page inside the deck - one page per step,
  each proved by a render before the next.
- **The bare-icon pass** (background circles, haloes, rings) is not started.
- **One constant tint for the blur** across every page is not done; the fade is.
- **Rotation, restoring after the app is closed, and stopping the service with nothing left
  running** are only answerable on the phone and have not been checked.
