package com.fishbot

import com.fishbot.record.MatchThreshold
import com.fishbot.record.Seen
import com.fishbot.record.mayPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One frame is not evidence; two that agree are.
 *
 * At three to five looks a second, a coin animation crossing a button, a fish in front of it, a popup
 * fading in on the same spot or a screen still settling can each put a single frame over the line, and
 * the touch used to leave on that frame. These are the four things the rule has to get right: a clear
 * match presses at once, a marginal one waits for a look that agrees, a look that does not agree starts
 * the wait over, and the wait is bounded.
 */
class MatchThresholdAgreementTest {

    private val threshold = MatchThreshold.STEP

    private fun seen(score: Double, cx: Int = 400, cy: Int = 900, scale: Int = 3, at: Long = 1_000L) =
        Seen(score = score, centreX = cx, centreY = cy, scale = scale, atMs = at)

    @Test
    fun aClearMatchPressesAtOnce() {
        // 0.97 against 0.86: the fast path keeps today's timing, and every existing test that injects
        // a near-perfect match still taps on the first frame.
        assertTrue(mayPress(seen(0.97), null, threshold, 21, marginalLooks = 0))
        assertTrue(
            "exactly at the margin is enough",
            mayPress(seen(threshold + MatchThreshold.MARGIN), null, threshold, 21, 0)
        )
    }

    @Test
    fun aMarginalMatchWaitsForASecondLook() {
        assertFalse(
            "one frame at 0.88 is a weak sample",
            mayPress(seen(0.88), null, threshold, 21, marginalLooks = 0)
        )
    }

    @Test
    fun twoLooksThatAgreePress() {
        val first = seen(0.88, at = 1_000L)
        val second = seen(0.89, cx = 402, cy = 903, at = 1_300L)
        assertTrue(
            "300ms apart, two pixels apart, same size: the same control seen twice",
            mayPress(second, first, threshold, 21, marginalLooks = 1)
        )
    }

    @Test
    fun aLookThatDisagreesStartsTheWaitOver() {
        val first = seen(0.88, at = 1_000L)
        assertFalse(
            "a second and a half later is a different moment, not a consecutive look",
            mayPress(seen(0.88, at = 2_500L), first, threshold, 21, marginalLooks = 1)
        )
        assertFalse(
            "a centre far away is a different thing on the screen",
            mayPress(seen(0.88, cx = 460, at = 1_300L), first, threshold, 21, marginalLooks = 1)
        )
        assertFalse(
            "a different size means a different placement",
            mayPress(seen(0.88, scale = 5, at = 1_300L), first, threshold, 21, marginalLooks = 1)
        )
    }

    @Test
    fun threeMarginalLooksInARowPressAnyway() {
        // The escape hatch: a step whose true score sits in the marginal band on animating art must
        // not wait for ever. Three looks is roughly 600ms at this app's frame rate.
        // The first look has no look before it, so nothing can agree with it: this used to pass the
        // first look as the previous one, which agrees by construction (same centre, same size, 300ms
        // apart) - so the assertion failed on the agreement rule rather than testing the hold.
        assertFalse("one marginal look on its own holds", mayPress(seen(0.88, at = 1_300L), null, threshold, 21, marginalLooks = 0))
        // And the escape hatch is the only reason the third presses: the look before it is far away, so
        // it does not agree and the count alone decides.
        assertTrue(
            "the third marginal look presses, agreement or not",
            mayPress(seen(0.88, at = 1_600L), seen(0.88, cx = 460, at = 1_300L), threshold, 21, marginalLooks = 2)
        )
    }

    @Test
    fun theSettleDistanceIsTwoPerCentOfTheCapture() {
        assertEquals("1080 wide: 21 pixels", 21, MatchThreshold.settlePx(1080))
        assertEquals("540 wide: 10 pixels", 10, MatchThreshold.settlePx(540))
        assertEquals("never zero, or nothing would ever agree", 1, MatchThreshold.settlePx(10))
    }
}
