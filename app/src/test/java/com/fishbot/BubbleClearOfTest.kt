package com.fishbot

import android.graphics.Point
import android.graphics.Rect
import com.fishbot.capture.bubbleClearOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A press the bubble would swallow moves the bubble, not the press.
 *
 * The bubble is touchable on purpose - it is his stop button - so a tap that lands on it never reaches
 * the game, and the dead-tap watchdog reads that lost press as a run that has stopped working. These
 * are the four things that rule has to get right: leave a clear press alone, take the smallest move,
 * respect the margin, and still answer when the target is as big as the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubbleClearOfTest {

    private val screenW = 1080
    private val screenH = 2400
    private fun bubble(x: Int, y: Int, size: Int = 100) = Rect(x, y, x + size, y + size)
    private fun tap(x: Int, y: Int) = Rect(x, y, x, y)

    @Test
    fun aPressClearOfTheBubbleChangesNothing() {
        assertNull(bubbleClearOf(bubble(900, 2000), tap(300, 900), screenW, screenH))
    }

    @Test
    fun aPlainTapOnTheBubbleMovesIt() {
        // A tap is a zero-width box, which Rect.intersects calls "no overlap" for any rect at all.
        // That is exactly the press this exists for, so it is asserted as its own case.
        val moved = bubbleClearOf(bubble(900, 2000), tap(950, 2050), screenW, screenH)
        assertNotNull("a tap inside the bubble is a press the bubble would swallow", moved)
        val landed = Rect(moved!!.x, moved.y, moved.x + 100, moved.y + 100)
        assertFalse("and the tap is outside the bubble after the move", landed.contains(950, 2050))
    }

    @Test
    fun theSmallestMoveWins() {
        // Room on the left and above, both 50; the right and below are far. Either of the two nearest
        // answers is the right one, and both must clear the press.
        val moved = bubbleClearOf(bubble(100, 100), Rect(150, 150, 250, 250), screenW, screenH)
        assertNotNull(moved)
        val landed = Rect(moved!!.x, moved.y, moved.x + 100, moved.y + 100)
        assertFalse("the press is clear after the move", Rect.intersects(landed, Rect(150, 150, 250, 250)))
        assertTrue("and it moved 50, not 150", moved.x == 50 || moved.y == 50)
    }

    @Test
    fun theMarginIsKept() {
        val target = Rect(400, 1000, 500, 1100)
        val moved = bubbleClearOf(bubble(420, 1020), target, screenW, screenH, margin = 4)
        assertNotNull(moved)
        val landed = Rect(moved!!.x, moved.y, moved.x + 100, moved.y + 100)
        assertFalse(Rect.intersects(landed, target))
        assertTrue(
            "a margin means the bubble is not merely touching the target",
            moved.x + 100 <= target.left - 4 || moved.x >= target.right + 4 ||
                moved.y + 100 <= target.top - 4 || moved.y >= target.bottom + 4
        )
    }

    @Test
    fun aTargetAsBigAsTheScreenStillGetsAnAnswer() {
        val everywhere = Rect(0, 0, screenW, screenH)
        val moved = bubbleClearOf(bubble(500, 1200), everywhere, screenW, screenH, margin = 4)
        assertNotNull("there is nowhere to go, and it still answers instead of crashing", moved)
        assertTrue(moved is Point)
        assertTrue("and the answer is on the screen", moved!!.x in 0..(screenW - 100))
        assertTrue(moved.y in 0..(screenH - 100))
    }
}
