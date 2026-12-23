package com.fishbot.ui

import android.view.View

/**
 * What the pages wear on top of their content, in one place.
 *
 * He chose the window system as the way back: the pages move like windows, and the way out of a page
 * is the window itself - the swipe and the system back. That leaves no visible back control inside
 * the system. He may flip the other way later (drop the windows, keep the button), so it is one flag
 * here and every back control reads it: nothing is welded into a page.
 */
object Chrome {

    /** False: the windows are the way back and no page shows a back control. */
    @JvmField
    var backControl: Boolean = false

    /** Applies the flag to a back control a page has just built. */
    fun back(view: View) {
        view.visibility = if (backControl) View.VISIBLE else View.GONE
    }
}
