package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The day's run counts, on the seams a run actually writes.
 *
 * The one that made this necessary: 0133c73b read the pass word from TapGate.monitorOnly at the end seam,
 * and TapGate.close has already set that flag true by then - it means "the gate is shut", not "this was a
 * monitor run". So every ordinary run's end seam carried pass=monitor while its begin carried nothing, the
 * two seams of one run disagreed, and the header printed «runs begun 1 · ended 0 · unaccounted 1 · passes
 * 1» with «end markers 1 · seam ends 0» on a clean run: the alarm this block was rewritten to silence,
 * inverted, in the file he sends when something is wrong.
 *
 * These feed the seams in, so the arithmetic is checked without a phone.
 */
class LedgerRunsTest {

    private fun seam(kind: String, id: String, pass: String = "", at: Long = 1_000L) =
        RunLedger.boundaryLine(
            at = at,
            runId = id,
            kind = kind,
            event = "rowpath:e1",
            step = "s1",
            note = "خلص",
            acct = "acct-A",
            build = "1.9.20(275)",
            presses = if (kind == RunLedger.BOUNDARY_END) 12 else null,
            pass = pass
        )

    @Test
    fun oneRunWithTwoSeamsAndNoPassReadsAsOneRun() {
        val lines = listOf(
            seam(RunLedger.BOUNDARY_START, "run-1", at = 900L),
            seam(RunLedger.BOUNDARY_END, "run-1", at = 1_000L)
        )
        val out = LedgerShare.runsLines(lines, emptyList(), liveRun = false)
        assertEquals("runs begun 1 · ended 1 · cut off 0", out.first())
        assertFalse("a clean run is not unaccounted: $out", out.first().contains("unaccounted"))
        assertFalse("and it is not a dry pass: $out", out.first().contains("passes"))
        assertFalse(
            "the marker lines must not disagree with the seams: $out",
            out.any { it.startsWith("end markers") || it.startsWith("begin markers") }
        )
    }

    @Test
    fun aReviewIsCountedAsAPassAndNotAsARun() {
        // What a review's two seams look like: both carry the word, so neither is a run.
        val lines = listOf(
            seam(RunLedger.BOUNDARY_START, "run-2", pass = "monitor", at = 900L),
            seam(RunLedger.BOUNDARY_END, "run-2", pass = "monitor", at = 1_000L)
        )
        val out = LedgerShare.runsLines(lines, emptyList(), liveRun = false)
        assertEquals("runs begun 0 · ended 0 · cut off 0 · passes 1", out.first())
    }

    @Test
    fun aRunThatIsStillLiveIsNotUnaccounted() {
        val lines = listOf(seam(RunLedger.BOUNDARY_START, "run-3", at = 900L))
        val out = LedgerShare.runsLines(lines, emptyList(), liveRun = true)
        assertEquals("runs begun 1 · ended 0 · cut off 0", out.first())
        assertTrue("a run in progress is not a gap: $out", !out.first().contains("unaccounted"))
    }
}
