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

    @Test
    fun aMissingRunnerUpIsNotATwin() {
        assertFalse("no runner-up measured is not two of them", MatchThreshold.isTwin(0.9, -1.0))
        assertFalse("and no proof is not a twin either", MatchThreshold.isTwin(-1.0, 0.9))
    }
}
