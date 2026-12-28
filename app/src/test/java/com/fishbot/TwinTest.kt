package com.fishbot

import com.fishbot.record.MatchThreshold
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page and the run answer "is this a twin" with the same number.
 *
 * The four gaps are the ones the calibration paragraph in MatchThreshold already records: the measured
 * duplicate pair at two capture widths, the literal the cards used to test, and a gap that is clearly
 * not a twin.
 */
class TwinTest {

    @Test
    fun theFourCalibratedGaps() {
        assertTrue("the measured duplicate pair, gap -0.118", MatchThreshold.isTwin(0.9640, 0.9640 + 0.118))
        assertTrue("the literal the cards used to test", MatchThreshold.isTwin(0.9000, 0.8500))
        assertTrue("the measured pair at 640, gap 0.121", MatchThreshold.isTwin(0.9640, 0.8428))
        assertFalse("clearly not a twin", MatchThreshold.isTwin(0.9640, 0.9640 - 0.378))
    }

    /**
     * The sentence is about a twin only when the picture itself matched.
     *
     * A winner under STEP with a runner-up close to it is a picture that did not match - the third case
     * the recognition track measured (winner 0.8073, runner-up 0.6612) is exactly that shape - and
     * telling him «فيه زرار تاني شبهها» about it sends him to re-teach from the same control.
     */
    @Test
    fun aWeakWinnerIsNotSaidToBeATwin() {
        assertFalse("a winner under STEP is a miss, not a twin", MatchThreshold.saysTwin(0.8073, 0.6612))
        assertFalse("nor is a winner just under it", MatchThreshold.saysTwin(0.8599, 0.8595))
        assertTrue("a winner over STEP with a close runner-up is", MatchThreshold.saysTwin(0.9640, 0.8528))
    }

    @Test
    fun aMissingRunnerUpIsNotATwin() {
        assertFalse("no runner-up measured is not two of them", MatchThreshold.isTwin(0.9, -1.0))
        assertFalse("and no proof is not a twin either", MatchThreshold.isTwin(-1.0, 0.9))
    }
}
