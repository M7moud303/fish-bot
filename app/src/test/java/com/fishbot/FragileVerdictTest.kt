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

    @Test
    fun aPictureWithNoStillCellOnEitherNumberWaitsForTheConfirmedShot() {
        // Taught on a control that was moving: the wide share and the near share are both a measured zero, and
        // the recorder wrote fragile. Read as "measured" only when a share is above zero, this came back not
        // fragile and the press dropped on an element that had already slid away - the case the flag exists for.
        assertTrue(MatchThreshold.storedFragile(stable = 0f, stableNear = 0f, flagged = true))
        // And the same picture read the way the runner used to read it, for the record: the defect, not a case.
        assertFalse(MatchThreshold.fragileVerdict(share = 0f, flagged = true, measured = false))
    }

    @Test
    fun aStepWithNoAnchorStillPressesStraightAway() {
        // The anchor came back null: -1 is the writer's sentinel for that, the recorder set the flag, and there is
        // nothing measured behind it. This must not take the slow path, or a step taught without a measurement
        // waits for an agreeing look for ever.
        assertFalse(MatchThreshold.storedFragile(stable = -1f, stableNear = -1f, flagged = true))
        // The loader's default for a row taught before the near share was kept is 0.0, and it keeps its own flag.
        assertFalse(MatchThreshold.storedFragile(stable = 0f, stableNear = 0f, flagged = false))
    }

    @Test
    fun theNearShareIsTheOneTheVerdictReads() {
        // The near pair is the one the fragile rule was tuned on, and the wide number comes from an older frame.
        // A near share in the fragile band is fragile whatever the wide one says.
        assertTrue(MatchThreshold.storedFragile(stable = 0.9f, stableNear = 0.2f, flagged = false))
        // And a near share above the band is not, whatever the older wide number said.
        assertFalse(MatchThreshold.storedFragile(stable = 0.1f, stableNear = 0.9f, flagged = false))
        // No near reading at all: the wide share is what is left to judge.
        assertTrue(MatchThreshold.storedFragile(stable = 0.2f, stableNear = -1f, flagged = false))
    }
}
