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
 *
 * One move, one owner: [pos] is the only state, one settle may run at a time, and a settle is
 * either finished or replaced - never left standing half way, which is what a tap during a move
 * used to do.
 */
class PageDeck(activity: Activity) : FrameLayout(activity) {

    val homeSlot = FrameLayout(activity)
    /** «الأحداث»: the full log, the first page above home. */
    val eventsListSlot = FrameLayout(activity)
    /** «الأحداث والأوضاع»: the tree and what the bot reads, the second page above home. */
    val eventsSlot = FrameLayout(activity)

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

    /**
     * How far a finger must travel before this deck takes it.
     *
     * The platform's own paging slop (16dp), not the 8dp of a tap: this is the number Android uses
     * for exactly this decision, and it is overlaid per device, so reading it is also the only way
     * to be right on a phone that is not the one this was written on.
     */
    private val slop = ViewConfiguration.get(activity).scaledPagingTouchSlop
    private val minVelocity = ViewConfiguration.get(activity).scaledMinimumFlingVelocity.toFloat()
    /** The platform's ceiling on a throw, so a wild release cannot ask for a speed no finger has. */
    private val maxVelocity = ViewConfiguration.get(activity).scaledMaximumFlingVelocity.toFloat()
    private var tracking = false
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var startPos = 0f
    /** The finger the drag belongs to. A second finger landing or leaving must not move the deck. */
    private var activePointer = -1
    private var width = 1
    private var velocity: VelocityTracker? = null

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
    fun targetFor(progress: Float, vx: Float): Float = landing(progress, vx, minVelocity)

    /**
     * Puts the deck on [page] with no move: no settle is started and nothing is left travelling,
     * so no frame can carry the page away from where it was put.
     *
     * A rebuilt window uses this. A theme change recreates the activity, and the deck came back on
     * home every time, whatever page he was on.
     */
    fun restore(page: Int) {
        if (slots.isEmpty()) return
        stopSettle()
        settleTarget = null
        // A preview that was in flight belongs to the window that is gone. Left set, the next
        // close would settle from a page this deck never showed, and the next drag would preview
        // from it: both read as the deck jumping by itself.
        backPreviewing = false
        previewFrom = -1
        // setPos, not pos: apply() is what puts each page where the position says it is, and a
        // restore that only moves the number leaves the frame showing the page it came back on -
        // the same failure as leaving a settle travelling, one field further out. It also clamps,
        // so a page past the end cannot be restored, and it tells the host, which is what the
        // explicit onProgress here used to do.
        setPos(page.toFloat())
    }

    /**
     * The settle that is running, if one is.
     *
     * Two settles at once is what makes the move look broken: a second tap, or a second back, used
     * to start a second runnable that stepped the same pages from a different start point while the
     * first one was still going. The two fought, and the page jumped. Only one settle exists now.
     */
    private var settling: Runnable? = null

    /**
     * Where a settle reads its clock and asks for its next frame. Null in every build.
     *
     * The app reads [System.nanoTime] and posts on the real frame clock. It exists because the
     * move is a real-time animation: a test that idles the looper runs the whole move in one go,
     * because the frame callback re-posts the moment it returns - measured here at 646 frames
     * inside a single idle, 261ms of move finished before the test could look at it. The only way
     * to see the deck half way through a move is to own the clock and the frames.
     */
    internal var frameDriver: FrameDriver? = null

    /** The clock and the frame post a settle uses. See [frameDriver]. */
    internal interface FrameDriver {
        fun now(): Long
        fun post(next: Runnable)
    }

    private fun clock(): Long = frameDriver?.now() ?: System.nanoTime()

    private fun postFrame(next: Runnable) {
        val driver = frameDriver
        if (driver != null) driver.post(next) else postOnAnimation(next)
    }

    /** The page the running settle is travelling to, or null when the deck is standing still. */
    var settleTarget: Int? = null
        private set

    /** Stops the running settle where it is, leaving the page at the position it reached. */
    private fun stopSettle() {
        settling?.let {
            removeCallbacks(it)
            settlesCancelled++
        }
        settling = null
        settleTarget = null
    }

    /** Counters the settle test reads: one settle may run, and every other one is dropped. */
    var settlesStarted = 0
        private set
    var settlesCancelled = 0
        private set

    /**
     * Taps that asked for the move the deck was already making. They are dropped, not restarted:
     * restarting the same settle from the position it had reached made the page stutter and took
     * longer than the move he had already asked for.
     */
    var settlesIgnored = 0
        private set

    /** True while a settle is running. */
    val settlingNow: Boolean get() = settling != null

    /**
     * What the last finished settle took, for the trace line below.
     *
     * The four numbers beside it - frames, worst gap, restarts, the wait for the first frame - were kept
     * here as copies and read by nothing: NavTrace.deckSettled takes each of them from the settle's own
     * locals, so the fields only invited a reader to measure a value nothing kept current. Deleted rather
     * than asserted on: a test that fails on a frame count or a worst gap is flaky on the pager, and a
     * flaky test is worse than a missing one. If settle quality ever needs to be shown, it comes back as a
     * sentence on the page with a test built on a fake clock.
     */
    var lastSettleMs = 0L
        private set

    init {
        addView(homeSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(eventsListSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(eventsSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        eventsSlot.visibility = View.INVISIBLE
        slots.add(homeSlot)
        slots.add(eventsListSlot)
        slots.add(eventsSlot)
        clipChildren = false
    }

    /**
     * What a page asked to be run when the deck drops it: shut its threads down, take its back
     * callback out of the dispatcher.
     *
     * A dropped page used to be only removed from the window. A gallery page kept its two loader
     * threads and its back callback for the life of the process, and he left one more of each
     * behind every time he opened the gallery and came back out of it. A fixed pool keeps its
     * threads, the threads keep the page, and the page keeps the activity it was built with - so
     * what leaked was the whole page and the window behind it, not two idle threads.
     */
    private val dropHooks = HashMap<View, () -> Unit>()

    /** Adds a page on top of the stack and returns its slot. Hidden until the deck travels to it. */
    fun addPage(onDrop: (() -> Unit)? = null): FrameLayout {
        val slot = FrameLayout(context)
        slot.visibility = View.INVISIBLE
        addView(slot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        slots.add(slot)
        if (onDrop != null) dropHooks[slot] = onDrop
        apply()
        return slot
    }

    /** The page this one is covering: what a sub-page's surface blurs. */
    /** The page in the slot the deck is showing, or null before anything is in it. */
    fun pageOnTop(): View? = slots.getOrNull(currentPage)?.getChildAt(0)

    fun pageUnder(): View? {
        val i = currentPage - 1
        return if (i >= 0) slots.getOrNull(i) else null
    }

    /** True once there is a page above the current one to travel to. */
    val canGoDeeper: Boolean get() = currentPage < slots.size - 1

    /** The settings page exists now: from here the deck can be dragged. */
    fun markReady() {
        ready = true
        eventsListSlot.visibility = View.VISIBLE
        eventsSlot.visibility = View.VISIBLE
        apply()
    }

    /**
     * «الغي اي صفحه مع الرئيسيه»: home stands alone.
     *
     * The pages that used to sit beside it are taken out of the deck entirely - not hidden, not
     * left empty - so there is no neighbour to drag into: a drag on home has nowhere to go and the
     * page stays where it is. Those pages are opened as their own windows now, from a door on home.
     */
    fun homeAlone() {
        for (slot in listOf(eventsListSlot, eventsSlot)) {
            slots.remove(slot)
            removeView(slot)
        }
        ready = true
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

    /**
     * A sideways drag has to beat the vertical one by this much before the deck takes the finger.
     * One number, the same one the swipe detector uses, so a diagonal drag is a scroll on every
     * page instead of a scroll on one and a page move on the other.
     */
    private val claimRatio = SwipeBetween.RATIO

    /** Does this movement belong to the deck rather than to the page's own scrolling? */
    private fun claimsTheFinger(dx: Float, dy: Float): Boolean =
        kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * claimRatio

    /**
     * True when the page on top keeps horizontal drags for itself.
     *
     * Asked of the page rather than guessed from the angle: only the page knows whether it has a
     * sideways scroller under the thumb. A page that is not a [DeckPage] makes no claim, so the deck
     * behaves as it always has.
     */
    private fun pageOwnsTheGesture(): Boolean =
        (pageOnTop() as? DeckPage)?.ownsHorizontalGesture() == true

    /**
     * The finger takes the move over from where the page is now.
     *
     * A settle that is running is stopped here and not on the finger landing: a tap that lands
     * during a move used to cancel it and leave the deck standing half way between two pages, with
     * nothing running to finish it. A drag is different - it continues the move 1:1 from the
     * position the page has reached, so nothing jumps when the handover happens.
     */
    private fun beginDrag(x: Float, y: Float) {
        // Only a move that was running needs the origin moved: the page has travelled since the
        // finger landed, so the drag has to continue from where the page is. With nothing running
        // the deck is still exactly where the finger landed, and the finger's whole travel counts -
        // including the slop it took to tell a drag from a tap, which is the finger's distance, not
        // the deck's. Rebasing always would throw that away, and a fast flick delivered as one big
        // move event would move the page by nothing at all.
        val wasSettling = settling != null
        stopSettle()
        if (wasSettling) {
            downX = x
            downY = y
            startPos = pos
        }
        dragging = true
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!ready) return false
        // Home on its own: nothing to drag to, so the finger is never taken from the page.
        if (slots.size <= 1) return false
        // One owner for the finger. While the platform is running its own back gesture the deck
        // does not claim anything: two systems that both believe they own the drag is how a page
        // ends up moving twice, once under the finger and once when the gesture commits.
        if (backPreviewing) {
            // A touch arriving while a preview is marked live means the platform's gesture is over:
            // it does not deliver touches to the app while it owns the finger. So something ended
            // the gesture without a commit or a cancel - a host that answered the commit with
            // something else, a dropped callback - and the flag would otherwise stay set, refusing
            // every drag from here on. The deck takes itself to the page it is nearest and carries
            // on; the page it lands on is the honest reading of where the finger left it.
            if (ev.actionMasked != MotionEvent.ACTION_DOWN) return false
            val nearest = kotlin.math.round(pos)
            backPreviewing = false
            previewFrom = -1
            settle(nearest)
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The move is not stopped here any more: it keeps running under the finger until
                // the finger actually drags (see beginDrag), so a tap during a move never leaves
                // the deck frozen between two pages.
                activePointer = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                startPos = pos
                tracking = true
                dragging = false
                velocity?.recycle()
                // The down sample goes in here: on a real page the child (the scroll view) takes
                // the DOWN, so this method never sees it, and a tracker without a down sample
                // reports no velocity - which kills every flick, because a flick is decided by
                // speed before the drag is long enough to decide it by distance.
                velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                velocity?.addMovement(ev)
                if (dragging) return true
                val x = xOf(ev)
                // A page that scrolls sideways keeps the drag; every other page gives it to the
                // deck, however far down its own list it has been scrolled.
                if (pageOwnsTheGesture()) return false
                if (claimsTheFinger(x - downX, yOf(ev) - downY)) {
                    beginDrag(x, yOf(ev))
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // A second finger is not part of this drag: the one that landed first owns it.
                return dragging
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // A tap that never became a drag still ends here: the tracker and the tracking
                // flag used to be left standing until the next finger landed.
                tracking = false
                dragging = false
                velocity?.recycle()
                velocity = null
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!ready) return false
        if (slots.size <= 1) return false
        // The DOWN is already in the tracker (see onInterceptTouchEvent); adding it twice skews
        // the speed it reports.
        if (ev.actionMasked != MotionEvent.ACTION_DOWN) velocity?.addMovement(ev)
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
                val x = xOf(ev)
                if (!dragging) {
                    if (!claimsTheFinger(x - downX, yOf(ev) - downY)) return true
                    beginDrag(x, yOf(ev))
                }
                // 1:1, and with the finger: settings sits off the LEFT edge, so a rightward drag is
                // what pulls it in, and the pages travel the way the finger does. This was the
                // subtraction - a leftward drag moved everything rightward, against the finger.
                setPos(startPos + (x - downX) / width.toFloat())
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                release()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // The finger the drag belongs to left, even though another one is still down. The
                // drag ends here with the speed of the finger that was actually moving the page;
                // following the remaining finger would jump the page to wherever it happens to be.
                if (ev.getPointerId(ev.actionIndex) == activePointer) release()
                return true
            }
        }
        return false
    }

    /** The active finger's position, whatever other fingers are on the screen. */
    private fun xOf(ev: MotionEvent): Float {
        val i = ev.findPointerIndex(activePointer)
        return if (i >= 0) ev.getX(i) else ev.x
    }

    private fun yOf(ev: MotionEvent): Float {
        val i = ev.findPointerIndex(activePointer)
        return if (i >= 0) ev.getY(i) else ev.y
    }

    /**
     * The finger let go: decide where the drag lands and finish the move there.
     *
     * One place, used by a lift and by the active finger leaving a multi-touch gesture, so the two
     * cannot decide differently.
     */
    private fun release() {
        if (!dragging) {
            tracking = false
            velocity?.recycle()
            velocity = null
            return
        }
        val tracker = velocity
        tracker?.computeCurrentVelocity(1000)
        // A throw faster than the platform's ceiling is not a throw, it is a misread.
        val vx = (tracker?.xVelocity ?: 0f).coerceIn(-maxVelocity, maxVelocity)
        // One decision, in one function, so it can be tested without a gesture: see releaseTarget.
        val target = releaseTarget(startPos, pos, vx, slots.size - 1, minVelocity)
        tracking = false
        dragging = false
        tracker?.recycle()
        velocity = null
        if (kotlin.math.abs(target - pos) > 0.0001f) {
            settle(target, NavTrace.Source.SWIPE, releaseVelocity = vx)
        }
    }

    /**
     * Lets go: the rest of the distance is finished from where the finger left it.
     *
     * [releaseVelocity] is the finger's own speed at the moment it lifted, in pixels per second.
     * The curve starts with that speed and ends at rest, so a careful release does not kick away
     * from under the thumb: the old curve started at a fixed three times the average speed whatever
     * the hand had done, which is a kick on a slow release and a brake on a fast flick.
     */
    private fun settle(
        target: Float,
        source: NavTrace.Source = NavTrace.Source.TAP,
        releaseVelocity: Float = 0f
    ) {
        val to = target.coerceIn(0f, (slots.size - 1).toFloat())
        val toPage = to.toInt()
        // The move that is already running to this page is this move. A second tap does not
        // restart it: it used to drop the running step and start again from wherever the page had
        // got to, which made the move stutter and last longer than the one tap asked for.
        if (settling != null && settleTarget == toPage) {
            settlesIgnored++
            return
        }
        // Whatever was running to somewhere else is dropped before this one starts, and this one
        // starts from where the page actually is, so a reversal continues instead of fighting.
        val restarts = if (settling != null) 1 else 0
        stopSettle()
        val from = pos
        if (from == to) {
            // Already where the move asked for: the deck does not move, so any trace step opened
            // for this move ends here instead of waiting out the hard limit.
            NavTrace.deckRested()
            if (to > 0f) onOpened?.invoke() else onClosed?.invoke()
            onSettled?.invoke(currentPage)
            return
        }
        val distance = kotlin.math.abs(to - from)
        // Time is the distance, less whatever the hand was already doing when it let go.
        val ms = settleMs(distance, releaseVelocity, width.toFloat())
        // Pages per millisecond, capped where the curve would otherwise reach the page it is going
        // to before the clock does and then hold it there waiting - the stop-then-wait he feels.
        val cap: Double = maxSlope(distance, ms)
        val slope: Double = if (width > 0) {
            (releaseVelocity / 1000.0 / width.toDouble()).coerceIn(-cap, cap)
        } else 0.0
        // The call, and then the move's own zero: the first frame it actually ran on. Taking the
        // zero here instead meant a first frame that arrived 100ms late started the page a third of
        // the way across, so a slow build did not delay the move - it deleted the beginning of it,
        // and actualMs still reported the planned time so the record could not say so.
        val calledAt = clock()
        var begin = -1L
        var firstFrameMs = 0L
        var frames = 0
        var lastFrame = 0L
        var worstGap = 0L
        val gaps = ArrayList<NavTrace.Gap>(5)
        // Every gap of the move, newest last, eight at most. The five above are the longest, for
        // the report; this is the shape of the move, and the middle of it is the rate it ran at.
        val recentGaps = ArrayList<Long>(8)
        val step = object : Runnable {
            override fun run() {
                if (settling !== this) return
                val now = clock()
                if (lastFrame != 0L) {
                    val gap = (now - lastFrame) / 1_000_000L
                    if (gap > worstGap) worstGap = gap
                    if (gap > 0L) {
                        if (recentGaps.size == 8) recentGaps.removeAt(0)
                        recentGaps.add(gap)
                    }
                    // The worst frames of the move, with the frame they landed on and where the
                    // page was: "a 40ms frame" says nothing about what he saw.
                    if (gap > 0L) {
                        val at = NavTrace.Gap(frames, gap, pos)
                        if (gaps.size < 5) {
                            gaps.add(at)
                        } else {
                            val smallest = gaps.minByOrNull { it.ms }
                            if (smallest != null && gap > smallest.ms) {
                                gaps.remove(smallest)
                                gaps.add(at)
                            }
                        }
                    }
                }
                lastFrame = now
                frames++
                if (begin < 0L) {
                    begin = now
                    firstFrameMs = ((begin - calledAt) / 1_000_000L).coerceAtLeast(0L)
                }
                val t = progressAt(now, begin, ms)
                // Cubic from the release speed to rest. With no release speed it opens at zero and
                // closes at zero - no kick either end.
                val curved = curveAt(from, to, slope, ms, t)
                // The curve cannot leave the two pages it is travelling between, whatever the hand
                // was doing when it let go.
                val lo = kotlin.math.min(from, to).toDouble()
                val hi = kotlin.math.max(from, to).toDouble()
                setPos(curved.coerceIn(lo, hi).toFloat())
                if (t < 1.0) {
                    postFrame(this)
                } else {
                    settling = null
                    settleTarget = null
                    setPos(to)
                    // The move's own time, from its first frame: the wait for that frame is its own
                    // number, recorded beside it, because it names the page build and not the move.
                    lastSettleMs = (clock() - begin) / 1_000_000L
                    // Every deck move is recorded, on the device, with what it cost: the window
                    // trace only ever saw moves that started an activity, and every move that
                    // happens inside this window - the whole navigation now - was invisible in it.
                    NavTrace.deckSettled(
                        fromPage = from.toInt(),
                        toPage = toPage,
                        source = source,
                        plannedMs = ms,
                        actualMs = lastSettleMs,
                        frames = frames,
                        worstGapMs = worstGap,
                        restarts = restarts,
                        releaseVelocity = releaseVelocity,
                        gaps = gaps,
                        recentGaps = recentGaps,
                        firstFrameMs = firstFrameMs
                    )
                    // What the landing costs, measured around the host's own work: a clean settle
                    // followed by a 25ms rebuild is a stutter he feels on a move the record would
                    // otherwise call perfect.
                    val landingAt = System.nanoTime()
                    if (to > 0f) onOpened?.invoke() else onClosed?.invoke()
                    onSettled?.invoke(currentPage)
                    val landingMs = (System.nanoTime() - landingAt) / 1_000_000L
                    // And the frame after it, which is what he actually sees: the landing's work
                    // plus anything it queued, drawn as one long frame.
                    postOnAnimation(object : Runnable {
                        override fun run() {
                            NavTrace.deckLanded(toPage, landingMs, (System.nanoTime() - landingAt) / 1_000_000L)
                        }
                    })
                }
            }
        }
        settling = step
        settleTarget = toPage
        settlesStarted++
        postFrame(step)
    }

    override fun onDetachedFromWindow() {
        stopSettle()
        super.onDetachedFromWindow()
    }

    /** Told which page the deck came to rest on, whatever the depth. */
    var onSettled: ((Int) -> Unit)? = null

    /** True while the platform's own back gesture has the finger and this deck is following it. */
    private var backPreviewing = false

    /** The page the back gesture began on, or -1 when no gesture is running. */
    private var previewFrom = -1

    /**
     * The back gesture's position, before the finger commits.
     *
     * The platform reports a predictive back as a progress from 0 to 1 and never says where the
     * finger is in pixels, so this is the same number the platform is drawing its own preview with.
     * The deck shows the page travelling that far and no clock runs: the finger is the clock. A
     * commit then finishes from the page the gesture began on and a cancel puts it back there.
     */
    fun previewBack(progress: Float) {
        if (!ready) return
        if (!backPreviewing) {
            stopSettle()
            backPreviewing = true
            previewFrom = currentPage
            // The gesture gets its own line in the trace: opened with the finger, closed when the
            // deck comes to rest, whether the platform commits or cancels. Its budget is the deck's
            // own back move. From home there is no move to make, so nothing is opened.
            if (previewFrom > 0) {
                NavTrace.begin("رجوع", NavTrace.Source.BACK_GESTURE, backMs(), "preview back")
            }
        }
        // From home there is no page to travel to: the platform's back there is the exit, not a move.
        if (previewFrom <= 0) return
        // A preview never lands exactly on a page boundary, and this is why. At progress 1 the deck
        // would sit at pos 0 - home - and the host's own question "is the deck off home"
        // (currentPage > 0 || progress > 0f) would answer no, so the commit would go to pressBack()
        // instead of close(): the deck would be left where the finger let go, backPreviewing would
        // stay true so every drag after it would be refused, and the host would never be told the
        // move had arrived. A thousandth of a page keeps that question true for the whole gesture
        // and is under a pixel on any screen.
        setPos(previewPos(previewFrom, progress).coerceAtLeast(PREVIEW_FLOOR))
    }

    /** The gesture went back without committing: the page returns to where the finger found it. */
    fun previewCancel() {
        if (!backPreviewing) return
        val from = previewFrom
        backPreviewing = false
        previewFrom = -1
        if (from >= 0) settle(from.toFloat())
    }

    /**
     * Drops every page above [index] and puts the deck back on it.
     *
     * A page a running move is travelling to is not one of them: tearing it out from under the
     * settle pulled the page the deck was heading for out of the window and snapped the deck back
     * to where the move started, in the middle of the move.
     */
    fun removePagesAbove(index: Int) {
        val heading = settleTarget
        if (settling != null && heading != null && heading > index) {
            settlesIgnored++
            return
        }
        stopSettle()
        while (slots.size > index + 1) {
            val last = slots.removeAt(slots.size - 1)
            removeView(last)
            drop(last)
        }
        // The deck does not move. It is standing on the page he is looking at, and the pages that
        // were above it are the ones that go. Snapping to [index] used to move it: trimming the
        // levels above home set the position to 1, so coming back to home landed on settings.
        val top = (slots.size - 1).toFloat()
        if (pos > top) setPos(top) else apply()
    }

    /**
     * Takes a dropped page out of the window and lets it shut itself down, once.
     *
     * The hook is taken out of the map before it runs, so a slot that is dropped twice is detached
     * once: a page can be trimmed while it is also being closed, and the two paths must not both
     * shut the same loader down.
     */
    private fun drop(slot: View) {
        dropHooks.remove(slot)?.invoke()
    }

    /**
     * Drops every page above the settings slot, whatever a running move was doing.
     *
     * removePagesAbove refuses while a move is heading above the trim point, which is right under a
     * finger and wrong here: this runs when the window goes away, where nothing will finish the
     * move and the page it was heading for would be left attached to nothing.
     */
    fun releasePages() {
        stopSettle()
        while (slots.size > 2) {
            val last = slots.removeAt(slots.size - 1)
            removeView(last)
            drop(last)
        }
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
        if (!ready) return
        // A committed back gesture starts from the page it began on, not from where the finger left
        // the page: at half way through a preview currentPage reads as the page underneath, and
        // settling from there would land on the wrong one - or, at a full preview, not settle at all
        // and leave the deck sitting on home with the host never told it arrived.
        if (backPreviewing) {
            val from = previewFrom
            backPreviewing = false
            previewFrom = -1
            settle((from - 1).coerceAtLeast(0).toFloat())
            return
        }
        if (pos <= 0f) return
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

    companion object {

        /**
         * Where in a move a frame lands, with the move's first frame as its zero.
         *
         * Pure, so the one thing that went wrong here can be tested without a deck: a move whose
         * first frame arrives 100ms late is at the start of its curve, not a third of the way along.
         */
        fun progressAt(nowNs: Long, firstFrameNs: Long, ms: Long): Double {
            if (ms <= 0L || firstFrameNs < 0L) return 0.0
            return ((nowNs - firstFrameNs) / 1_000_000.0 / ms).coerceIn(0.0, 1.0)
        }

        /** How far a drag must be carried before letting go completes the move. */
        const val THRESHOLD = 0.35f

        /** How far a flick must have carried the page before its speed is allowed to decide. */
        private const val FLICK_MIN_PROGRESS = 0.15f

        /**
         * The nearest a back preview may come to a page boundary: a thousandth of a page.
         *
         * See previewBack. A preview that lands exactly on a boundary reads to its host as a deck
         * that never moved, and the commit then takes the wrong branch.
         */
        private const val PREVIEW_FLOOR = 0.001f

        /**
         * The fastest the release curve may start, in multiples of the move's own average speed.
         *
         * Three is where the cubic reaches the page it is going to at the same moment the clock
         * does: at 3.0 the last frame and the landing are the same instant, and the curve never
         * passes the page. Past three it arrives early and has to be held there, which is a visible
         * stop before the landing. It used to be 2.2 - a third below the boundary - so a hard flick
         * was braked at the start for nothing.
         */
        private const val MAX_SLOPE = 3.0

        /** How much of a settle's time a flick at full speed is allowed to take away. */
        private const val FLICK_TIME_CUT = 0.45

        /** The hand speed a flick is measured against: twelve pages a second. */
        private const val FLICK_REF_PAGES = 12.0

        /** The shortest settle, so even a violent flick is a move rather than a jump. */
        private const val MIN_SETTLE_MS = 60.0

        /**
         * How long a settle takes: the distance sets it, the hand takes some of it away.
         *
         * It used to be distance alone - 60ms plus 200ms a page, so 260ms for a full page however
         * hard he threw it, with the release speed changing only the shape of the curve inside that
         * fixed window. A flick and a careful drag took the same time, which is the half of "the
         * deck does not take my flick" that a curve alone cannot fix.
         */
        /**
         * What a back move is planned to take: one page, at rest, through the settle the deck uses.
         *
         * Every close in the deck is measured against this rather than against a number chosen for
         * a drop animation that no longer runs inside the deck. It is the same function the move
         * itself times, so the trace cannot call a deck move slow because it was planned at 200ms.
         */
        fun backMs(): Long = settleMs(1f, 0f, 0f)

        fun settleMs(distance: Float, releaseVelocity: Float, width: Float): Long {
            val base = 60.0 + 200.0 * distance
            if (width <= 0f) return base.toLong()
            val pagesPerSecond = kotlin.math.abs(releaseVelocity) / width.toDouble()
            val cut = (pagesPerSecond / FLICK_REF_PAGES).coerceIn(0.0, 1.0) * FLICK_TIME_CUT
            return (base * (1.0 - cut)).toLong().coerceAtLeast(MIN_SETTLE_MS.toLong())
        }

        /**
         * The fastest the curve may start for a move of [distance] over [ms], in pages per
         * millisecond: the overshoot boundary, expressed in the units the curve is drawn in.
         */
        fun maxSlope(distance: Float, ms: Long): Double =
            if (ms > 0) MAX_SLOPE * distance.toDouble() / ms.toDouble() else 0.0

        /**
         * The release curve: where the page is [u] of the way through a move of [ms], from [from]
         * to [to], leaving at [slope] pages per millisecond.
         *
         * A cubic Hermite, so the start has the hand's speed and the end has none. Pulled out as a
         * function so the cap above can be tested for what it claims - that the curve stops at the
         * page instead of passing it - rather than only asserted in a comment.
         */
        /**
         * Where a back gesture's [progress] puts the deck, from the page it began on [from].
         *
         * A gesture is a page's worth of travel at most: at 1 the page it began on has left and the
         * one below is in its place, and nothing past 1 moves it further.
         */
        fun previewPos(from: Int, progress: Float): Float =
            (from - progress.coerceIn(0f, 1f)).coerceAtLeast(0f)

        fun curveAt(from: Float, to: Float, slope: Double, ms: Long, u: Double): Double {
            val h00 = 2.0 * u * u * u - 3.0 * u * u + 1.0
            val h10 = u * u * u - 2.0 * u * u + u
            val h01 = -2.0 * u * u * u + 3.0 * u * u
            return from * h00 + slope * ms * h10 + to * h01
        }

        /**
         * Where a released drag lands, as a function of the drag and nothing else.
         *
         * [progress] is how far the drag has got towards the next page (0 at the page it started
         * on, 1 at the one it is heading for) and [vx] is the finger's speed at the moment it
         * lifted, positive being the way deeper. Returns 1 to complete the move and 0 to go back.
         */
        fun landing(progress: Float, vx: Float, minVelocity: Float): Float = when {
            // Positive velocity is the finger moving right, which is the way deeper.
            vx > minVelocity && progress > FLICK_MIN_PROGRESS -> 1f
            vx < -minVelocity && progress < 1f - FLICK_MIN_PROGRESS -> 0f
            progress > THRESHOLD -> 1f
            else -> 0f
        }

        /**
         * The page a released drag lands on: the one it began on, or the one next to it in the
         * direction the finger went.
         *
         * Each direction is decided in its own frame, and that is the whole point of this being a
         * function. A back drag used to be measured with the forward frame's velocity rule, whose
         * "the hand is pulling back" branch means "do not commit" - so a leftward flick, the one
         * gesture that asks to go back, cancelled itself and the page sprang forward again. A back
         * swipe only worked if the finger dragged slowly and stopped dead before lifting.
         */
        fun releaseTarget(
            startPos: Float,
            pos: Float,
            vx: Float,
            lastPage: Int,
            minVelocity: Float
        ): Float {
            val travelled = pos - startPos
            val target = when {
                travelled > 0f -> {
                    // Deeper: from the page the drag began on towards the one above it. The throw
                    // only counts the way the finger is already going.
                    val from = kotlin.math.floor(startPos + 0.0001f)
                    val commit = landing(pos - from, vx.coerceAtLeast(0f), minVelocity) == 1f
                    if (commit) from + 1f else from
                }
                travelled < 0f -> {
                    // Back: from the page the drag began on towards the one below it, with the
                    // velocity turned into the back drag's own frame, where leftward is a commit.
                    val from = kotlin.math.ceil(startPos - 0.0001f)
                    val commit = landing(from - pos, -vx, minVelocity) == 1f
                    if (commit) from - 1f else from
                }
                else -> startPos
            }
            return target.coerceIn(0f, lastPage.coerceAtLeast(0).toFloat())
        }
    }
}
