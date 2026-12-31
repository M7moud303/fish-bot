package com.fishbot

import android.graphics.Rect
import com.fishbot.capture.bubbleNudge
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A move that ends on the press is not a move.
 *
 * The tap path reads a move as "the way is clear now": it drops the overlay refusal and sends the press.
 * The bubble is then free to land where the safe area puts it, and the safe area's top band is nearer
 * than the press is for a press in the bubble's lower half near the top of the screen - so the move
 * upward that cleared the press is raised straight back onto it. Answered as a move, the press goes into
 * the bubble, the bubble opens its panel, and the dim behind the panel eats the rest of the run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubbleNudgeTest {

    private val screenW = 1080
    private val screenH = 2400

    // What clamp() enforces at this screen size with a 100px bubble: 12% of the height at the top, and
    // the navigation bar's clearance at the bottom.
    private val topLimit = 288
    private val bottomLimit = screenH - 100 - 56

    private fun bubble(x: Int, y: Int, size: Int = 100) = Rect(x, y, x + size, y + size)
    private fun tap(x: Int, y: Int) = Rect(x, y, x, y)

    @Test
    fun aMoveTheTopBandRaisesBackOntoThePressIsNoMove() {
        // The nearest way out is upward, to 281, which clears the press at 385. The band is 288, so the
        // window is put back at 288 - and its box, 288..388, is sitting on the press again.
        val answered = bubbleNudge(
            bubble(500, 290), tap(550, 385), screenW, screenH,
            margin = 4, topLimit = topLimit, bottomLimit = bottomLimit
        )
        assertNull("a move that ends on the press is not a move", answered)
    }

    @Test
    fun aMoveThatReallyClearsThePressIsStillAMove() {
        val answered = bubbleNudge(
            bubble(900, 2000), tap(950, 2050), screenW, screenH,
            margin = 4, topLimit = topLimit, bottomLimit = bottomLimit
        )
        assertNotNull(answered)
        val landed = Rect(answered!!.x, answered.y, answered.x + 100, answered.y + 100)
        assertFalse("the press is outside the bubble after the move", landed.contains(950, 2050))
        assertTrue("and the bubble stayed on the screen", answered.x in 0..(screenW - 100))
        assertTrue(answered.y in topLimit..bottomLimit)
    }

    @Test
    fun aPressClearOfTheBubbleIsNotMovedAtAll() {
        assertNull(
            bubbleNudge(
                bubble(900, 2000), tap(300, 900), screenW, screenH,
                margin = 4, topLimit = topLimit, bottomLimit = bottomLimit
            )
        )
    }

    @Test
    fun aTargetAsBigAsTheScreenCannotBeClearedAndSaysSo() {
        // There is nowhere on the screen that clears it, so the answer is that there is no move - and the
        // press is refused instead of being sent at a point the bubble is sitting on.
        assertNull(
            bubbleNudge(
                bubble(500, 1200), Rect(0, 0, screenW, screenH), screenW, screenH,
                margin = 4, topLimit = topLimit, bottomLimit = bottomLimit
            )
        )
    }
}
