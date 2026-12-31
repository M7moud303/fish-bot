package com.fishbot.ui

import android.app.Activity
import android.content.Intent

/**
 * What a page needs from the window it lives in.
 *
 * A page inside the deck is a view: it has no window and no `startActivityForResult` of its own.
 * Anything that genuinely needs an Activity - a permission prompt, the screen capture consent, the
 * system gallery - goes through this, so a page keeps every behaviour it had while being a page
 * instead of an Activity.
 */
interface PageHost {

    /** The activity the deck is drawn in. */
    val activity: Activity

    /** Asks the system for a result the way `startActivityForResult` would. */
    fun startForResult(intent: Intent, requestCode: Int)

    /** Leaves this page: the deck slides back, an activity finishes. */
    fun closePage()

    /**
     * The gates every start has to pass, whichever control asked for it.
     *
     * The answers and the screens that fix them live in [startGates], and every host answers with
     * it. It is on the host rather than in the page because a page cannot open a system screen and
     * must not keep a second copy of the rule: the events page used to start a run without asking,
     * and with accessibility off that run had no hands.
     */
    fun startAllowed(): Boolean

    /**
     * True when this host is the deck: the page travels inside the window instead of a window
     * starting or finishing. The move is the deck's, so nothing here may add a window animation.
     *
     * The deck is home and settings only. Every other page is a window of its own.
     */
    val inDeck: Boolean get() = false

    /**
     * True when closing this page closes a window: the window finishes and the page under it
     * resumes, which is the moment the move is measured to.
     *
     * False on the deck, where the deck's own settle ends the move, and false on the door, where
     * the page is a view taken out of the window and home never stops being the page on screen.
     * The two are not interchangeable: a step opened for a close that nothing will ever land sits
     * live until the hard limit, and the log he exports writes the exit down as a page that did
     * not appear - the one thing that certainly did not happen.
     */
    val closesWindow: Boolean

    /**
     * Opens one level of the tree - a mode list, a row's events, an event - from the page showing
     * it.
     *
     * One way to open a level, in one place: the level is a window over home, with no animation of
     * its own (Theme.FishBot.Pushed), and its back is its own page's. The deck used to push a page
     * for it instead, which made a level a second kind of page and cost the level pages, the trim
     * that went with them and a preview path of their own.
     *
     * [id] is the row id, the mode id or the event id, whichever the level is addressed by.
     */
    fun openLevel(level: String, accountId: String?, id: String?) {
        val intent = Intent(activity, BrowseActivity::class.java)
            .putExtra(BrowseActivity.EXTRA_LEVEL, level)
        if (accountId != null) intent.putExtra(BrowseActivity.EXTRA_ACCOUNT, accountId)
        if (id != null) {
            // A row and a mode are read from EXTRA_MODE, an event from EXTRA_EVENT: the page reads
            // them from different places, so the choice is made here, once.
            if (level == BrowsePage.LEVEL_EVENT) intent.putExtra(BrowseActivity.EXTRA_EVENT, id)
            else intent.putExtra(BrowseActivity.EXTRA_MODE, id)
        }
        // The window is its own Activity, so it has nothing behind it to photograph. This is the one
        // place all three callers pass through, and the door's own photograph of home is what lets the
        // page stand on the screen he left instead of on a flat field. It is CardBlur's quarter-scale
        // blurred view capture, not the media-projection frame - a frosted background, never anything
        // sharper, so it cannot pick up the half-width capture's scale.
        PageHandoff.capture(activity)
        activity.startActivity(intent)
    }
}
