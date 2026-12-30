package com.fishbot.capture

/**
 * What a frame cost, and how many frames the app is really processing.
 *
 * Two numbers were measuring something other than what they claimed. `cost=` was taken around the bitmap copy
 * only - the frame decode and one sample - while the search that dominates a frame ran outside it, so the status
 * read «وقت المعالجة: 8 ms» on a phone processing one frame every 300. And `fps=` counted the mirror's own
 * ImageReader callbacks, which arrive at the display's rate whether or not anything is processed, so the report
 * said thirty to sixty frames a second for a bot running at three. A diagnostic that says a weak phone is fine
 * is worse than no diagnostic.
 *
 * A pure counter object so both can be tested without a service, an ImageReader or a frame: the window and the
 * cost are arithmetic on timestamps the caller already has.
 */
/**
 * Whether the app is behind, from the frame costs themselves.
 *
 * Behind is not one expensive frame: it is a run of them. The rule asks whether most of the window cost
 * more than the app's own budget allows, and refuses to answer on fewer than three samples - a single
 * frame is not a measurement of a phone. Pure, so the arithmetic can be run without a device.
 */
internal fun behindOnCost(
    costs: List<Long>,
    askedFps: Double,
    ratio: Double = 1.5,
    /**
     * What a save costs, added to every sample before the comparison - and zero for a window whose frames
     * saved their own picture.
     *
     * The window a phone is judged on while it is behind holds frames that wrote nothing, because being
     * behind is what stopped the write: their cost is the frame work alone, and comparing it with the
     * budget that a saved frame has to fit answers a question nobody asked. On a phone whose encode is
     * the difference, that reading is always clear, so the save path opened again, the next saved frame
     * went back over the line, and the page blinked «وقفت حفظ الصور» every five seconds for as long as
     * the phone stayed slow. Adding the last measured save back to the samples asks the real question:
     * would a frame that saved fit now. Zero while saving is on, where the samples already carry it.
     */
    addPerFrame: Long = 0L
): Boolean {
    if (askedFps <= 0.0) return false
    val usable = costs.filter { it > 0L }
    if (usable.size < 3) return false
    val budgetMs = 1000.0 / askedFps
    return usable.count { it + addPerFrame > budgetMs * ratio } > usable.size / 2
}

object FrameMeter {

    /** One second of history, which is what a rate means. */
    private const val WINDOW_MS = 1000L

    private val lock = Any()
    private val processed = ArrayDeque<Long>()
    private val callbacks = ArrayDeque<Long>()

    /** Frames that reached the runner, per second: the rate the app can actually work at. */
    @Volatile
    var processedRate: Double = 0.0
        private set

    /** ImageReader callbacks per second: the mirror is alive, which is a different fact. */
    @Volatile
    var callbackRate: Double = 0.0
        private set

    /** How long the last whole frame body took, or -1 before the first one finishes. */
    @Volatile
    var lastCostMs: Long = -1L
        private set

    fun noteProcessed(now: Long) {
        synchronized(lock) {
            processed.addLast(now)
            trim(processed, now)
            processedRate = processed.size.toDouble()
        }
    }

    fun noteCallback(now: Long) {
        synchronized(lock) {
            callbacks.addLast(now)
            trim(callbacks, now)
            callbackRate = callbacks.size.toDouble()
        }
    }

    fun processedRate(now: Long): Double = synchronized(lock) {
        trim(processed, now)
        processedRate = processed.size.toDouble()
        processedRate
    }

    fun callbackRate(now: Long): Double = synchronized(lock) {
        trim(callbacks, now)
        callbackRate = callbacks.size.toDouble()
        callbackRate
    }

    /** How many frame costs the behind check reads: about one check's worth at five frames a second. */
    private const val COST_SAMPLES = 10

    private val costs = ArrayDeque<Long>()

    /** Records what one frame body cost. Called once per frame, after everything the frame needed. */
    fun noteCost(ms: Long) {
        val one = if (ms < 0L) 0L else ms
        lastCostMs = one
        synchronized(costs) {
            costs.addLast(one)
            while (costs.size > COST_SAMPLES) costs.removeFirst()
        }
    }

    /**
     * The last few frame costs, oldest first.
     *
     * The behind check read [lastCostMs] once every five seconds, so one expensive frame - a save, a
     * decode, a collection - read as a phone that could not keep up, and the same phone read fine on the
     * next frame. A window is what that check is about.
     */
    fun recentCosts(): List<Long> = synchronized(costs) { costs.toList() }

    fun reset() {
        synchronized(lock) {
            processed.clear()
            callbacks.clear()
            processedRate = 0.0
            callbackRate = 0.0
        }
        lastCostMs = -1L
        synchronized(costs) { costs.clear() }
    }

    private fun trim(queue: ArrayDeque<Long>, now: Long) {
        while (queue.isNotEmpty() && now - queue.first() > WINDOW_MS) queue.removeFirst()
    }
}
