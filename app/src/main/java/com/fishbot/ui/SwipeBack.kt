package com.fishbot.ui

import kotlin.math.abs

/**
 * Back, dragged by the finger from anywhere on the page.
 *
 * The page follows the finger: its travel is the drag distance, one to one, so the whole screen
 * moves while he moves and not after he lifts. Releasing past a threshold finishes the travel from
 * wherever the finger left it; releasing short of it puts the page back. Dragging the other way
 * before releasing reverses it, because the translation is recomputed from the finger every move
 * rather than played as an animation.
 *
 * Two rules keep it from fighting the page:
 *  - the direction is decided once, on the first few pixels, and locked for that gesture, so a
 *    vertical scroll on a list is never stolen by a horizontal drag;
 *  - nothing is consumed until the lock says horizontal, so a tap, a long press and a scroll all
 *    reach the view underneath exactly as they did.
 */
class SwipeBack(
    private val widthPx: () -> Float,
    private val slopPx: Float,
    private val completeAt: Float = 0.35f,
    private val flickDpPerSecond: Float = 900f,
    private val density: Float
) {

    enum class Lock { NONE, HORIZONTAL, VERTICAL }

    var lock: Lock = Lock.NONE
        private set

    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastTime = 0L
    private var velocityX = 0f

    /** 0 at rest, 1 when the page has travelled its full width. */
    val progress: Float
        get() {
            val w = widthPx()
            if (w <= 0f) return 0f
            return (lastX - startX).coerceAtLeast(0f).coerceAtMost(w) / w
        }

    /** How far the page should be translated right now. Always 0 unless the gesture is horizontal. */
    val translation: Float
        get() = if (lock == Lock.HORIZONTAL) (lastX - startX).coerceAtLeast(0f).coerceAtMost(widthPx()) else 0f

    fun onDown(x: Float, y: Float, eventTime: Long) {
        lock = Lock.NONE
        startX = x
        startY = y
        lastX = x
        lastY = y
        lastTime = eventTime
        velocityX = 0f
    }

    /** True when this move belongs to the back gesture and the page should follow it. */
    fun onMove(x: Float, y: Float, eventTime: Long): Boolean {
        if (eventTime > lastTime) {
            velocityX = (x - lastX) / ((eventTime - lastTime) / 1000f)
        }
        lastX = x
        lastY = y
        lastTime = eventTime
        val dx = x - startX
        val dy = y - startY
        if (lock == Lock.NONE) {
            if (abs(dx) < slopPx && abs(dy) < slopPx) return false
            // Horizontal only when it is clearly sideways and heading back: rightwards.
            lock = if (dx > 0f && abs(dx) > abs(dy) * 1.2f) Lock.HORIZONTAL else Lock.VERTICAL
        }
        return lock == Lock.HORIZONTAL
    }

    /** What to do when the finger lifts: finish the travel, put it back, or nothing at all. */
    fun onUp(eventTime: Long): Decision {
        if (lock != Lock.HORIZONTAL) {
            // A fast flick with almost no drag is still a back, if it is fast enough.
            if (abs(lastX - startX) < slopPx && velocityX >= flickDpPerSecond * density) {
                return Decision.COMPLETE
            }
            return Decision.NONE
        }
        val fast = velocityX >= flickDpPerSecond * density
        return if (progress >= completeAt || fast) Decision.COMPLETE else Decision.SETTLE
    }

    /** Dragging past the full width cannot go further, and releasing there always completes. */
    fun draggedPastFullWidth(): Boolean = progress >= 1f

    enum class Decision { NONE, COMPLETE, SETTLE }
}
