# Navigation: one deck, every page

## What is true today

- **Home and settings** are two views in one window (PageDeck). The move follows the finger 1:1, both
  directions, commits past 35% of the width or on a flick near the boundary, and springs back short
  of it. Both pages are built before the move starts, so nothing is created or destroyed mid-move.
- **Gallery and browse** are still separate activities with their own window transitions and their
  own swipe detectors. Their motion is not the deck's motion.
- One meaning per motion is now in place everywhere: a rightward drag goes deeper, a leftward drag
  comes back (SwipeBetween.direction, NavigationDirectionTest).

## The rule

Every page-to-page move in this app is the same deck move: two pages in one window, both fully
painted, the finger setting the position, the same threshold and the same spring back. No page keeps
its own transition.

## What that requires

1. **A page is a view, not an activity.** PageDeck holds slots; each slot holds a page. A page needs:
   `attach(host)` to build its content, `detach()` to release listeners, images and handlers, and a
   `back()` that says whether it consumed the back press.
2. **PageDeck becomes a stack.** Home is the root; settings, gallery, browse and every deeper level
   push a slot to the right of the one that opened them, and the move between any two is the same
   move. Back pops.
3. **Each activity becomes a page.** Browse (1242 lines) and gallery (371) carry their rendering code
   almost unchanged - the render functions already build views into a LinearLayout. What changes is
   the owner: a page gets a Context and a host instead of an Activity and a window, and anything that
   needs an Activity (startActivityForResult, permission prompts, the system gallery) goes through a
   small callback the host activity provides.
4. **Their own transitions and detectors go**: PageTransition for these pages, their SwipeBetween
   detectors, and their InteractiveBack.

## Order of work, each proven before the next

1. PageDeck grows a stack and a page interface; home and settings move onto it with no visual change,
   proven by the existing pin, fog and step renders.
2. Browse becomes a page. Render mid-drag between settings and browse.
3. Gallery becomes a page. Render mid-drag between browse and gallery.
4. Every sub-page's old transition, detector and back helper deleted.
5. A move render for every pair that exists, at rest and mid-drag.

## Why it is not done in one commit

Each step changes how a page that currently works is owned. A half-converted page is a page that
opens blank or keeps a dead listener, so each step is proved by a render before the next starts.
