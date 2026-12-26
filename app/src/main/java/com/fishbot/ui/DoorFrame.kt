package com.fishbot.ui

import android.content.Context
import android.view.View
import android.widget.FrameLayout

/**
 * A page that stands over home, and the swipe that takes it away.
 *
 * A door is opened from home and closed by dragging it aside: the same gesture family as opening
 * it, so he does not have to find a button to get out of a page he just opened. The drag follows
 * the finger, and it lands one of two ways - past half the width, or a flick - otherwise the page
 * goes back where it was.
 *
 * Vertical drags are never touched: a page's list scrolls, and a page that stole every diagonal
 * drag would feel stuck.
 */
class DoorFrame(context: Context, private val onClose: () -> Unit) : FrameLayout(context) {

    // The raw pair: a MotionEvent's x/y are in the view's own coordinates, and this view is moving
    // under the finger, so ev.x shrinks by exactly the distance already travelled and the page
    // advanced at half the finger's speed. SheetDrag and BubbleService track rawX for this reason.

    /**
     * Seats the shell's back button inside the page's window, when the page has one.
     *
     * The page may build its window after this door adds the button - the gallery builds one when it
     * attaches - so the door cannot do this once, when the button is added. It does it on layout
     * instead, where every child exists, and only when the position is actually wrong.
     */
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val back = findViewWithTag<View>(FloatingBack.TAG) ?: return
        if (findWindow(this) == null) return
        val d = resources.displayMetrics.density
        // A translation, not layout params: the params are read at the start of a layout pass, so
        // setting them here moved the button a frame late - and on a page that is drawn once, never.
        // A translation is applied when the frame is drawn, which is this frame.
        back.translationX = -(WindowFrame.Metrics.INSET_START * d)
        back.translationY = (WindowFrame.Metrics.INSET_TOP * d)
    }

    private fun findWindow(v: View): WindowFrame? = when (v) {
        is WindowFrame -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findWindow(v.getChildAt(it)) }
        else -> null
    }

    /**
     * No swipe. A page is closed by its button and by nothing else.
     *
     * The sideways drag was a second way out that he never asked for, and the rule he set for the
     * app is that the controls he can see are the ones that run it: a page that can be dismissed by
     * a gesture has an exit with no control behind it. The door still holds the page, the glass and
     * the button; it just no longer listens for a finger.
     */
}
