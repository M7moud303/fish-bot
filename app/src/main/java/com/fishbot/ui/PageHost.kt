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
}
