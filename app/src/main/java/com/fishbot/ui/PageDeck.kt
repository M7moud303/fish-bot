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

    /**
     * The stack, deepest first: index 0 is home, 1 is settings, and any page added later goes on
     * top. Only the top two can be seen at once, which is all a move needs.
     */
    private val slots = ArrayList<FrameLayout>()

    /**
     * Where the deck is, in pages: 0 is home, 1 is settings, 2 is the page above settings. A whole
     * number is a page at rest; anything between is a move in progress. This is the only state the
     * move has, and it is what lets the stack grow past two pages.
     */
    var pos = 0f
        private set

    /** The page the deck is on: the whole part of [pos]. Not `top`: that is the view's own. */
    val currentPage: Int get() = kotlin.math.floor(pos + 0.0001f).toInt().coerceIn(0, slots.size - 1)

    /** How far the current move has got, 0 at the page it left and 1 at the page it is going to. */
    val progress: Float get() = (pos - currentPage).coerceIn(0f, 1f)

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
    private var startPos = 0f
    private var width = 1
    private var velocity: VelocityTracker? = null

    /** How far it must be carried before letting go completes the move. */
    private val threshold = 0.35f

    /**
     * Where a released drag lands. One threshold, used once.
     *
     * It used to be two rules that overlapped: "decided" was progress over the threshold and "back"
     * was progress under its mirror, so every drag between 28% and 72% satisfied both, "back" won,
     * and the page snapped home. Settings only opened if he carried it most of the way across, and
     * everything else sprang back. That is the navigation he kept calling broken.
     *
     * A fast flick can still decide a drag that stopped short, but only near the boundary - a throw
     * across a quarter of the screen should not undo a drag that was almost home.
     */
    fun targetFor(progress: Float, vx: Float): Float = when {
        // Positive velocity is the finger moving right, which is the way settings is pulled in.
        vx > minVelocity && progress > 0.15f -> 1f
        vx < -minVelocity && progress < 0.85f -> 0f
        progress > threshold -> 1f
        else -> 0f
    }

    /**
     * The settle that is running, if one is.
     *
     * Two settles at once is what makes the move look broken: a second tap, or a second back, used
     * to start a second runnable that stepped the same pages from a different start point while the
     * first one was still going. The two fought, and the page jumped. Only one settle exists now.
     */
    private var settling: Runnable? = null

    /** Stops the running settle where it is, leaving the page at the position it reached. */
    private fun stopSettle() {
        settling?.let {
            removeCallbacks(it)
            settlesCancelled++
        }
        settling = null
    }

    /** Counters the settle test reads: one settle may run, and every other one is dropped. */
    var settlesStarted = 0
        private set
    var settlesCancelled = 0
        private set

    /** True while a settle is running. */
    val settlingNow: Boolean get() = settling != null

    init {
        addView(homeSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(settingsSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        settingsSlot.visibility = View.INVISIBLE
        slots.add(homeSlot)
        slots.add(settingsSlot)
        clipChildren = false
    }

    /** Adds a page on top of the stack and returns its slot. Hidden until the deck travels to it. */
    fun addPage(): FrameLayout {
        val slot = FrameLayout(context)
        slot.visibility = View.INVISIBLE
        addView(slot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        slots.add(slot)
        apply()
        return slot
    }

    /** The page this one is covering: what a sub-page's surface blurs. */
    fun pageUnder(): View? {
        val i = currentPage - 1
        return if (i >= 0) slots.getOrNull(i) else null
    }

    /** True once there is a page above the current one to travel to. */
    val canGoDeeper: Boolean get() = currentPage < slots.size - 1

    /** The settings page exists now: from here the deck can be dragged. */
    fun markReady() {
        ready = true
        settingsSlot.visibility = View.VISIBLE
        apply()
    }

    /** True when the deck is on its first page and nothing is showing above it. */
    val atHome: Boolean get() = pos == 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        width = w.coerceAtLeast(1)
        apply()
    }

    /**
     * Puts every page where this progress says it is. No animation, no clock.
     *
     * The current page sits at progress * width to the right, the page it is travelling to sits a
     * full width to its left, and each page deeper again a width further left. With two pages this
     * is the same arithmetic as before: home at p*w, settings at (p-1)*w.
     */
    private fun apply() {
        val w = width.toFloat()
        slots.forEachIndexed { i, slot ->
            // Deeper pages sit to the LEFT of the page that opened them: at rest, slot i is i
            // widths to the left of the deck's position, so travelling forward pulls the next page
            // in from the left and the page you are on leaves to the right.
            slot.translationX = (pos - i) * w
            slot.visibility = if (i >= currentPage && i <= currentPage + 1) View.VISIBLE else View.INVISIBLE
        }
        onProgress?.invoke(progress)
    }

    /** The position the finger asks for, clamped to the ends of the stack. */
    private fun setPos(p: Float) {
        pos = p.coerceIn(0f, (slots.size - 1).toFloat())
        apply()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!ready) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // A finger on the page owns the move from the moment it lands.
                stopSettle()
                downX = ev.x
                downY = ev.y
                startPos = pos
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
                startPos = pos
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
                // 1:1, and with the finger: settings sits off the LEFT edge, so a rightward drag is
                // what pulls it in, and the pages travel the way the finger does. This was the
                // subtraction - a leftward drag moved everything rightward, against the finger.
                setPos(startPos + (ev.x - downX) / width.toFloat())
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
                // Decided between the page it started on and the one next to it, in the direction
                // the finger was going.
                val dir = if (pos >= startPos) 1 else -1
                val frac = kotlin.math.abs(pos - kotlin.math.floor(pos + if (dir > 0) 0.0001f else 0.9999f))
                val forward = targetFor(if (dir > 0) frac else 1f - frac, vx)
                settle(kotlin.math.floor(startPos + 0.0001f) + (if (forward == 1f) 1f else 0f))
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
        // One settle at a time: whatever was running is dropped before this one starts, and it
        // starts from where the page actually is, so a second tap continues the move instead of
        // fighting the first.
        stopSettle()
        val to = target.coerceIn(0f, (slots.size - 1).toFloat())
        val from = pos
        if (from == to) {
            if (to > 0f) onOpened?.invoke() else onClosed?.invoke()
            return
        }
        val distance = kotlin.math.abs(to - from)
        // Time is proportional to what is left, so a short flick settles quickly.
        val ms = (60 + 200 * distance).toLong()
        val start = System.nanoTime()
        val step = object : Runnable {
            override fun run() {
                if (settling !== this) return
                val t = ((System.nanoTime() - start) / 1_000_000.0 / ms).coerceIn(0.0, 1.0)
                val eased = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t)
                setPos((from + (to - from) * eased).toFloat())
                if (t < 1.0) postOnAnimation(this) else {
                    settling = null
                    setPos(to)
                    if (to > 0f) onOpened?.invoke() else onClosed?.invoke()
                    onSettled?.invoke(currentPage)
                }
            }
        }
        settling = step
        settlesStarted++
        postOnAnimation(step)
    }

    override fun onDetachedFromWindow() {
        stopSettle()
        super.onDetachedFromWindow()
    }

    /** Told which page the deck came to rest on, whatever the depth. */
    var onSettled: ((Int) -> Unit)? = null

    /** Drops every page above [index] and puts the deck back on it. */
    fun removePagesAbove(index: Int) {
        stopSettle()
        while (slots.size > index + 1) {
            val last = slots.removeAt(slots.size - 1)
            removeView(last)
        }
        setPos(index.toFloat())
    }

    /** Called when the deck comes to rest on settings, and when it comes back to home. */
    var onOpened: (() -> Unit)? = null
    var onClosed: (() -> Unit)? = null

    /** The tap on the settings row: the same travel, driven by the same code, once. */
    /** Travels one page further up the stack. */
    fun open() {
        if (!ready || !canGoDeeper) return
        settle((currentPage + 1).toFloat())
    }

    /** Travels one page back down the stack. */
    fun close() {
        if (!ready || pos <= 0f) return
        // Mid-move back means returning to the page it started from; at rest it means the one below.
        val target = if (progress > 0f) currentPage else currentPage - 1
        settle(target.coerceAtLeast(0).toFloat())
    }


    /** The render harness steps the deck to a position without a finger. */
    fun setProgressForTest(p: Float) {
        setPos(p)
    }

    /** True while the deck is showing settings or on its way there. */
    val showingSettings: Boolean get() = pos > 0f
}
