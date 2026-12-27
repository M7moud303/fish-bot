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

    /** Records what one frame body cost. Called once per frame, after everything the frame needed. */
    fun noteCost(ms: Long) {
        lastCostMs = if (ms < 0L) 0L else ms
    }

    fun reset() {
        synchronized(lock) {
            processed.clear()
            callbacks.clear()
            processedRate = 0.0
            callbackRate = 0.0
        }
        lastCostMs = -1L
    }

    private fun trim(queue: ArrayDeque<Long>, now: Long) {
        while (queue.isNotEmpty() && now - queue.peekFirst() > WINDOW_MS) queue.removeFirst()
    }
}
