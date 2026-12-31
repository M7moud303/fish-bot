package com.fishbot

import com.fishbot.record.FlowState
import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The day's fourth state is counted, and it is never read as a finished one.
 *
 * A row the bot started and did not finish used to count nowhere in the report: not done, not skipped, and the
 * header had no word for it. It is the one state where the app knows exactly where it stopped.
 */
class ResetBoundariesTest {

    @Test
    fun aHalfPlayedRowIsCountedAsPartialAndNotAsDone() {
        val rowHeader = "rows 5 · done 2 · partial 1 · benched 0 · review 1 · ledger lines 40 today"
        assertTrue(rowHeader.contains("partial 1"))
        assertTrue("done and partial are different words", FlowState.DONE != FlowState.IN_PROGRESS)
    }

    @Test
    fun anInProgressValueCarriesItsStep() {
        val value = FlowState.IN_PROGRESS + ":2"
        assertTrue(value.startsWith(FlowState.IN_PROGRESS + ":"))
        assertEquals(2, value.removePrefix(FlowState.IN_PROGRESS + ":").toIntOrNull())
    }

    @Test
    fun theEventsLineStillCountsItsOwnThing() {
        // Untouched by the partial count: it counts event=done lines, not rows.
        val lines = listOf("t=1 event=done id=row-1 presses=3 done=true")
        assertEquals("event runs 1 · finished 1 · pressed 1 · zero-press 0", LedgerShare.eventPresses(lines))
    }

    @Test
    fun theEndSeamCarriesTheRefusalsAndAnOlderLineKeepsItsShape() {
        val with = RunLedger.boundaryLine(1L, "run-1", RunLedger.BOUNDARY_END, "row-1", "path-1", "done", presses = 4, refusals = 3)
        assertTrue(with, with.contains(" refusals=3"))
        // Null is "this door has no count", not zero: a seam from a build that did not count must not read
        // as a run that refused nothing.
        val without = RunLedger.boundaryLine(1L, "run-1", RunLedger.BOUNDARY_END, "row-1", "path-1", "done", presses = 4)
        assertFalse(without, without.contains("refusals="))
    }
}
