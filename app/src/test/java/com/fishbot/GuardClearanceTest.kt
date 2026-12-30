package com.fishbot

import com.fishbot.safety.TapGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The tap chokepoint refuses a press the gold guard did not clear.
 *
 * The guard itself sits in front of the two callers that tap, which is safe today and silent
 * tomorrow: a third caller would simply not be guarded. These tests are about the part that makes
 * that impossible - the tap asks for a clearance, and a clearance is one press, at one place, for a
 * few seconds.
 */
class GuardClearanceTest {

    @Before
    fun clear() = TapGate.clearGuardForTest()

    @Test
    fun aPressWithNoClearanceDoesNotLeave() {
        assertFalse(TapGate.guardCovers(100f, 200f, now = 1000L))
    }

    @Test
    fun thePressTheGuardClearedLeaves() {
        TapGate.guardCleared(100f, 200f, now = 1000L)
        assertTrue(TapGate.guardCovers(100f, 200f, now = 1100L))
    }

    @Test
    fun aPressSomewhereElseDoesNotRideOnThatClearance() {
        TapGate.guardCleared(100f, 200f, now = 1000L)
        assertFalse(TapGate.guardCovers(600f, 200f, now = 1100L))
    }

    @Test
    fun aPressBesideTheClearedOneDoesNotRideOnItEither() {
        // 140px made the clearance a circle 280px across, so a call site pressing beside a cleared press
        // passed without ever asking the guard - the exact thing the clearance exists to stop. The two
        // real callers pass the same coordinates to the check and to the tap, so the honest radius is
        // the float round-trip one.
        TapGate.guardCleared(100f, 200f, now = 1000L)
        assertFalse("a press 140px away rode on the clearance", TapGate.guardCovers(240f, 200f, now = 1100L))
        assertFalse("a press 3px away rode on the clearance", TapGate.guardCovers(103f, 200f, now = 1100L))
        assertTrue("the press it cleared still leaves", TapGate.guardCovers(100f, 200f, now = 1100L))
    }

    @Test
    fun anOldClearanceIsNotAClearance() {
        TapGate.guardCleared(100f, 200f, now = 1000L)
        assertFalse(TapGate.guardCovers(100f, 200f, now = 1000L + 10_000L))
    }
}
