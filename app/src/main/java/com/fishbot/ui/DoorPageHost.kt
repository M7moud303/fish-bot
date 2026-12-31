package com.fishbot.ui

import android.app.Activity
import android.content.Intent

/**
 * A page standing on the door over home, told it is in a window.
 *
 * A page is written against [PageHost] because inside the deck it is a view with no window of its own.
 * On the door it is the same view: it still needs the activity, still needs to ask the system for a
 * result, and still needs one way to leave - but leaving is the door's, not a window's `finish()`.
 *
 * This exists so a page can be hosted on the door without a second copy of its own closing rule, and so
 * the page itself does not have to know which of the two it is standing on.
 */
class DoorPageHost(
    private val home: HomeActivity,
    private val tag: String
) : PageHost {

    override val activity: Activity get() = home

    /** Nothing moves when a page over home goes: the view is taken out and home is already there. */
    override val closesWindow: Boolean get() = false

    override fun startForResult(intent: Intent, requestCode: Int) {
        home.startActivityForResult(intent, requestCode)
    }

    /** The page goes back the way the events list and the gallery go: the door closes. */
    override fun closePage() {
        home.closePageOverHome(tag)
    }

    override fun startAllowed(): Boolean = home.startAllowed()
}
