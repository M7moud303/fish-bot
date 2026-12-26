package com.fishbot.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()
    private var downX = 0f
    private var downY = 0f
    // The raw pair: a MotionEvent's x/y are in the view's own coordinates, and this view is moving
    // under the finger, so ev.x shrinks by exactly the distance already travelled and the page
    // advanced at half the finger's speed. SheetDrag and BubbleService track rawX for this reason.
    private var downRawX = 0f
    private var downRawY = 0f
    private var downAt = 0L
    private var claiming = false
    private var dragging = false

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
        val window = findWindow(this) ?: return
        val d = resources.displayMetrics.density
        val lp = back.layoutParams as? FrameLayout.LayoutParams ?: return
        val wantEnd = ((FloatingBack.MARGIN_START_DP + WindowFrame.Metrics.INSET_START) * d).toInt()
        val wantTop = ((FloatingBack.MARGIN_TOP_DP + WindowFrame.Metrics.INSET_TOP) * d).toInt() +
            FloatingBack.statusBarInset(context)
        if (lp.marginEnd == wantEnd && lp.topMargin == wantTop) return
        lp.marginEnd = wantEnd
        lp.topMargin = wantTop
        back.layoutParams = lp
    }

    private fun findWindow(v: View): WindowFrame? = when (v) {
        is WindowFrame -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findWindow(v.getChildAt(it)) }
        else -> null
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                downRawX = ev.rawX
                downRawY = ev.rawY
                downAt = System.currentTimeMillis()
                claiming = true
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> if (claiming && !dragging) {
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                // The deck's own rule: sideways has to beat the slop and beat the vertical travel,
                // or the list under the finger keeps the drag.
                if (abs(dx) > slop * 2 && abs(dx) > abs(dy) * 1.5f) {
                    dragging = true
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                claiming = false
                dragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                translationX = ev.rawX - downRawX
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                val travel = ev.rawX - downRawX
                val elapsed = (System.currentTimeMillis() - downAt).coerceAtLeast(1)
                val speed = abs(travel) / elapsed * 1000f
                if (abs(travel) > width * 0.5f || speed > minFling) {
                    animate().translationX(if (travel > 0) width.toFloat() else -width.toFloat())
                        .setDuration(160L)
                        .withEndAction { onClose() }
                        .start()
                } else {
                    animate().translationX(0f).setDuration(160L).start()
                }
                dragging = false
                claiming = false
                return true
            }
        }
        return dragging
    }
}
