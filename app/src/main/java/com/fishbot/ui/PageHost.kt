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
     * True when this host is the deck: the page travels inside the window instead of a window
     * starting or finishing. The move is the deck's, so nothing here may add a window animation.
     */
    val inDeck: Boolean get() = false

    /**
     * Opens one level of the tree - a mode list, a row's events, an event - from the page showing
     * it.
     *
     * This used to be a startActivity written into the browse page itself, which meant that inside
     * the deck every level below the tree opened a second window over the deck: the swipe and the
     * deck's back were then unreachable, and the app was running two navigations at once. A host
     * that is a window keeps exactly that behaviour; a host that is the deck pushes a page, and the
     * deck's back walks out of it level by level.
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
        activity.startActivity(intent)
    }
}
