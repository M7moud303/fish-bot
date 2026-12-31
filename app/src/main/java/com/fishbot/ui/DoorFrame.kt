package com.fishbot.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import kotlin.math.abs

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

    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private val minFling = android.view.ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()

    private var downRawX = 0f
    private var downRawY = 0f
    private var downAt = 0L
    /** The gesture is decided once, from the dominant axis of the first movement. */
    private var decided = false
    private var dragging = false
    private var closing = false

    private companion object {
        /** How far a slow drag has to travel before it counts as closing. */
        const val CLOSE_FRACTION = 0.35f
        const val SLIDE_MS = 140L
    }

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
     * The sideways drag that closes the page.
     *
     * He asked for it back «عايز السحب شغال ف كله», and the reason it never worked is here: the page
     * holds a scroll view, and a scroll view calls requestDisallowInterceptTouchEvent the moment it
     * starts scrolling, so the door stopped being offered the move events and only ever saw the
     * press. That request is ignored until the gesture has been decided, which is what makes the
     * drag work from anywhere on the page and not only from the screen edge.
     */
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (!decided) return
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                downAt = System.currentTimeMillis()
                decided = false
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (decided) return dragging
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                if (abs(dx) < slop && abs(dy) < slop) return false
                // Decided once: the dominant axis wins, and the other one is left to the page.
                decided = true
                dragging = abs(dx) > abs(dy) * 1.2f
                return dragging
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) reset()
            }
        }
        return dragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // The page follows the finger, in the closing direction only: dragging the other way
                // would open a gap on the wrong edge.
                // Clamp the travel in the closing direction, not the raw finger delta: clamping
                // first left a left-to-right layout with a negative delta that never moved.
                translationX = (closeDirection() * (ev.rawX - downRawX)).coerceAtLeast(0f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val travel = closeDirection() * translationX
                val elapsed = (System.currentTimeMillis() - downAt).coerceAtLeast(1)
                val speed = travel / elapsed * 1000f
                // A cancelled gesture is not a completed one, which is the rule the window swipe
                // already follows (WindowSwipeBack: it closes on ACTION_UP and settles back on a
                // CANCEL). This door read the two the same, so a touch the system took away past the
                // threshold shut the page as if he had finished the swipe - and a page closing also
                // stops the teach it started, so a cancelled drag could end a teach.
                val completed = ev.actionMasked == MotionEvent.ACTION_UP
                if (completed && (travel > width * CLOSE_FRACTION || speed > minFling)) {
                    slideOut()
                } else {
                    settleBack()
                }
            }
        }
        return true
    }

    /**
     * Which way is "away": the layout's own direction, because his phone is Arabic and a hardcoded
     * sign closed the page towards the edge it came from.
     */
    private fun closeDirection(): Float =
        if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 1f else -1f

    private fun slideOut() {
        if (closing) return
        closing = true
        val target = closeDirection() * width.toFloat()
        animate().translationX(target).setDuration(SLIDE_MS).withEndAction { onClose() }.start()
        // A page that is not animating - no window, no animator, a test with a paused looper - still
        // has to close: the drag said so, and the button is not the only way out any more.
        postDelayed({ if (closing) onClose() }, SLIDE_MS + 40L)
    }

    private fun settleBack() {
        animate().translationX(0f).setDuration(SLIDE_MS).start()
        reset()
    }

    private fun reset() {
        decided = false
        dragging = false
        downRawX = 0f
        downRawY = 0f
    }

    /**
     * The gesture, as he asked for it.
     *
     * «ايوا عايز السحب شغال ف كله»: the sideways drag closes a page on every page, and it is not a
     * replacement for the button - the button and the system back are unchanged. It works from
     * anywhere on the page, decides once from the dominant axis so a vertical scroll is never
     * mistaken for it, and needs distance or speed. The direction is the layout's own, because his
     * phone is Arabic and a hardcoded sign closed the page towards the edge it came from.
     */
}
