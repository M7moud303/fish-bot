package com.fishbot

import com.fishbot.record.RunLedger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two floors a press line carries, and the fact that they are different numbers.
 *
 * `floor=` is a count of the control's own cells - 1 on a one-cell box, 2 on anything bigger - and it was read as if
 * it were the screen's noise threshold. The number that decides whether a cell changed at all is `noise=`, and until
 * it existed no line carried it at all: the decision was made from it at four call sites and written nowhere.
 */
class PressFloorLineTest {

    private fun line(floor: Int, noise: Int) = RunLedger.pressElsewhereLine(
        at = 1_000L,
        event = "e1",
        step = "s1",
        box = "10,10,40x40",
        share = 0.02f,
        popup = "no",
        gone = 0,
        changed = 1,
        cells = 1,
        floor = floor,
        noise = noise
    )

    @Test
    fun aMeasuredFloorIsWrittenBesideTheCellFloor() {
        val l = line(floor = 1, noise = 60)
        assertTrue("the cell floor", l.contains("floor=1"))
        assertTrue("and the screen's own", l.contains("noise=60"))
    }

    @Test
    fun aPressThatChangedNothingIsWrittenToo() {
        // The press the floor exists to judge wrote no line at all: the nothing branch counted dead taps and aborted.
        val l = RunLedger.pressNothingLine(
            at = 2_000L, event = "e1", step = "s1", box = "10,10,40x40",
            share = 0.001f, dead = 3, changed = 0, cells = 2, floor = 2, noise = 60
        )
        assertTrue("the press is named", l.contains("press=nothing"))
        assertTrue("with how many in a row", l.contains("dead=3"))
        assertTrue("and the floor it was judged by", l.contains("noise=60"))
        val unmeasured = RunLedger.pressNothingLine(
            at = 3_000L, event = "e1", step = "s1", box = "10,10,40x40",
            share = 0.001f, dead = 4, changed = 0, cells = 2, floor = 2, noise = -1
        )
        assertFalse("no invented measurement", unmeasured.contains("noise="))
    }

    @Test
    fun anUnmeasuredFloorSaysNothingRatherThanZero() {
        // Below eight samples the answer is the fixed 26 by construction, so a line saying 26 could not be told from a
        // quiet screen that measured it. The field is absent instead.
        val l = line(floor = 2, noise = -1)
        assertTrue(l.contains("floor=2"))
        assertFalse("no invented measurement", l.contains("noise="))
    }
}
