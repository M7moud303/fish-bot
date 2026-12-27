package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An attempt line carries what the capture was doing while it ran.
 *
 * Without it the ledger says "timeout" for a step that was never on the screen and for a step that
 * was on it while the phone fed 0.7 frames a second, and the two read the same - so a threshold gets
 * raised on a slow phone instead of a bad picture. The numbers are read per attempt, and a missing
 * number is written as "-" and read back as -1, never as a real zero.
 */
class RunLedgerFpsTest {

    private fun line(
        fps: Double = -1.0,
        capW: Int = 0,
        capH: Int = 0,
        costMs: Long = -1L
    ) = RunLedger.line(
        at = 1_700_000_000_000L,
        event = "farm",
        step = "step one",
        attempt = 2,
        match = null,
        threshold = 0.62,
        waitedMs = 1500L,
        outcome = "timeout",
        frames = 14,
        how = "picture",
        fps = fps,
        capW = capW,
        capH = capH,
        costMs = costMs
    )

    @Test
    fun theCaptureNumbersTravelWithTheAttempt() {
        val text = line(fps = 29.97, capW = 1080, capH = 2400, costMs = 41)
        assertTrue(text, text.contains("fps=30.0"))
        assertTrue(text, text.contains("screen=1080x2400"))
        assertTrue(text, text.contains("cost=41"))

        val attempt = AttemptHistory.parse(text)
        assertNotNull("the line is still an attempt this can read", attempt)
        assertEquals(30.0, attempt!!.fps, 0.001)
        assertEquals("step one", attempt.stepId)
        assertEquals(1500L, attempt.waitedMs)
        assertEquals("timeout", attempt.outcome)
    }

    @Test
    fun aNumberNobodyHadIsUnknownAndNotZero() {
        val text = line()
        assertTrue("no frame rate", text.contains("fps=-"))
        assertTrue("no frame size", text.contains("screen=-"))
        assertTrue("no cost", text.contains("cost=-"))

        val attempt = AttemptHistory.parse(text)
        assertNotNull(attempt)
        assertEquals("a missing frame rate is -1, never 0.0", -1.0, attempt!!.fps, 0.0001)
    }

    @Test
    fun aStoppedCaptureIsARealZeroAndSaysSo() {
        val text = line(fps = 0.0, capW = 1080, capH = 2400, costMs = 0L)
        assertTrue(text, text.contains("fps=0.0"))
        assertTrue("a zero cost is a number, not a blank", text.contains("cost=0"))

        val attempt = AttemptHistory.parse(text)
        assertNotNull(attempt)
        assertEquals(0.0, attempt!!.fps, 0.0001)
    }
}
