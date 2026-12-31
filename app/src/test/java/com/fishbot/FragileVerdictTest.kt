package com.fishbot

import com.fishbot.record.MatchThreshold
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one state where the number and the recorder disagree, and the one where honouring the recorder alone would be
 * wrong.
 *
 * A measured zero is fragile - a crop that genuinely moved answers 0 on purpose - and `taughtFragile` reads zero as
 * "not measured", because a step written before stability was kept carries the same zero. The recorder's flag says
 * which of the two it wrote; a flag with no measurement behind it says nothing, and honouring that would send every
 * step taught without a measurement down the agreeing-look path for ever.
 */
class FragileVerdictTest {

    @Test
    fun aMeasuredZeroTakesTheAgreeingLook() {
        // stable 0 with the flag set: the recorder measured it and called it fragile.
        assertTrue(MatchThreshold.fragileVerdict(share = 0f, flagged = true, measured = true))
    }

    @Test
    fun aFlagWithNoMeasurementBehindItDoesNot() {
        // The recorder stores the flag when the anchor came back null. No measurement, no slow path.
        assertFalse(MatchThreshold.fragileVerdict(share = 0f, flagged = true, measured = false))
        assertFalse(MatchThreshold.fragileVerdict(share = 0f, flagged = false, measured = false))
    }

    @Test
    fun anOrdinaryShareIsJudgedByItself() {
        assertFalse(MatchThreshold.fragileVerdict(share = 0.6f, flagged = false, measured = true))
        assertTrue(MatchThreshold.fragileVerdict(share = 0.3f, flagged = false, measured = true))
    }
}
