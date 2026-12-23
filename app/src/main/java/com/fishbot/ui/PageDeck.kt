package com.fishbot.ui

import android.app.Activity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout

/**
 * Two pages in one window, carried by the finger.
 *
 * The move between home and settings used to be a window animation, and a window animates before
 * its page has drawn: that is the blank panel he filmed travelling over the page he had just left.
 * Here both pages are views in one window, both are built before the move starts, and nothing is
 * created or destroyed while it runs - the finger's own distance sets the position, 1:1, in both
 * directions. Nothing moves unless he moves it, and no clock is involved until he lets go.
 *
 * The pages sit side by side in a right-to-left page: settings is off the left edge at rest, home
 * fills the window. As the deck travels, home leaves to the right and settings arrives from the
 * left, both fully drawn at full brightness the whole way.
 */
class PageDeck(activity: Activity) : FrameLayout(activity) {

    val homeSlot = FrameLayout(activity)
    val settingsSlot = FrameLayout(activity)

    /** 0 is home, 1 is settings. The only state the move has. */
    var progress = 0f
        private set

    /** Told on every change, so the dots and the ticker can follow the finger. */
    var onProgress: ((Float) -> Unit)? = null

    /** True once the settings page has been built and can be dragged. */
    var ready = false
        private set

    private val slop = ViewConfiguration.get(activity).scaledTouchSlop
    private val minVelocity = ViewConfiguration.get(activity).scaledMinimumFlingVelocity.toFloat()
    private var tracking = false
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var startProgress = 0f
    private var width = 1
    private var velocity: VelocityTracker? = null

    /** How far it must be carried before letting go completes the move. */
    private val threshold = 0.28f

    init {
        addView(homeSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(settingsSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        settingsSlot.visibility = View.INVISIBLE
        clipChildren = false
    }

    /** The settings page exists now: from here the deck can be dragged. */
    fun markReady() {
        ready = true
        settingsSlot.visibility = View.VISIBLE
        apply()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        width = w.coerceAtLeast(1)
        apply()
    }

    /** Puts both pages where this progress says they are. No animation, no clock. */
    private fun apply() {
        val w = width.toFloat()
        homeSlot.translationX = progress * w
        settingsSlot.translationX = -(1f - progress) * w
        onProgress?.invoke(progress)
    }

    /** The position the finger asks for, clamped to the two ends. */
    private fun setProgress(p: Float) {
        progress = p.coerceIn(0f, 1f)
        apply()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!ready) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                startProgress = progress
                tracking = true
                dragging = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                velocity?.addMovement(ev)
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!dragging && kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                    dragging = true
                    // The drag belongs to the deck from this moment: the page underneath stops
                    // scrolling so the two can never fight over the same finger.
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!ready) return false
        velocity?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                startProgress = progress
                tracking = true
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (kotlin.math.abs(dx) <= slop || kotlin.math.abs(dx) <= kotlin.math.abs(dy)) {
                        return true
                    }
                    dragging = true
                }
                // 1:1: the page is exactly as far across as the finger has carried it.
                setProgress(startProgress - (ev.x - downX) / width.toFloat())
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) {
                    tracking = false
                    return false
                }
                val tracker = velocity
                tracker?.computeCurrentVelocity(1000)
                val vx = tracker?.xVelocity ?: 0f
                // A short, fast flick counts as a decision even if it did not travel far.
                val decided = progress > threshold || vx < -minVelocity
                val back = progress < (1f - threshold) || vx > minVelocity
                val target = if (decided && !back) 1f else 0f
                settle(target)
                tracking = false
                dragging = false
                tracker?.recycle()
                velocity = null
                return true
            }
        }
        return false
    }

    /** Lets go: the rest of the distance is finished from where the finger left it. */
    private fun settle(target: Float) {
        val from = progress
        val distance = kotlin.math.abs(target - from)
        // Time is proportional to what is left, so a short flick settles quickly.
        val ms = (60 + 200 * distance).toLong()
        animate().cancel()
        val start = System.nanoTime()
        val step = object : Runnable {
            override fun run() {
                val t = ((System.nanoTime() - start) / 1_000_000.0 / ms).coerceIn(0.0, 1.0)
                val eased = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t)
                setProgress((from + (target - from) * eased).toFloat())
                if (t < 1.0) postOnAnimation(this) else {
                    setProgress(target)
                    if (target == 1f) onOpened?.invoke() else onClosed?.invoke()
                }
            }
        }
        postOnAnimation(step)
    }

    /** Called when the deck comes to rest on settings, and when it comes back to home. */
    var onOpened: (() -> Unit)? = null
    var onClosed: (() -> Unit)? = null

    /** The tap on the settings row: the same travel, driven by the same code, once. */
    fun open() {
        if (!ready) return
        settle(1f)
    }

    fun close() {
        if (progress <= 0f) return
        settle(0f)
    }

    /** The render harness steps the deck to a position without a finger. */
    fun setProgressForTest(p: Float) {
        setProgress(p)
    }

    /** True while the deck is showing settings or on its way there. */
    val showingSettings: Boolean get() = progress > 0f
}
