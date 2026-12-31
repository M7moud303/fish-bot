package com.fishbot

import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line that says a teach happened, and the two numbers that settle a raised bar.
 *
 * His file could show a bar rising to 0.90 and a step missing afterwards and could not say a re-teach happened
 * between them, so the question could only be answered by a coincidence. `from` and `threshold` on one line answer it:
 * equal means the carry kept the raise, different means the bar went back to the number he taught.
 */
class TeachLineTest {

    private fun line(threshold: Double = 0.9, from: Double = 0.9, kept: Boolean = true) = RunLedger.teachLine(
        at = 1000L, event = "rowpath:e1", acct = "a1", step = "path-0",
        threshold = threshold, controlKept = kept, from = from
    )

    @Test
    fun theLineCarriesEveryFieldTheQueryNeeds() {
        val written = line()
        assertTrue("not marked as a teach: $written", written.contains("teach=1"))
        assertTrue("no event: $written", written.contains("event=rowpath:e1"))
        assertTrue("no account: $written", written.contains("acct=a1"))
        assertTrue("no step: $written", written.contains("step=path-0"))
        assertTrue("no bar written: $written", written.contains("threshold=0.900"))
        assertTrue("no bar before: $written", written.contains("from=0.900"))
        assertTrue("no control answer: $written", written.contains("control=kept"))
    }

    @Test
    fun aBarThatWentBackIsReadableFromTheTwoNumbers() {
        // Same control, carry kept: the raise survived the re-teach.
        val kept = line(threshold = 0.9, from = 0.9, kept = true)
        assertTrue(kept.contains("threshold=0.900") && kept.contains("from=0.900"))
        // New picture: the bar is the taught number again, and the two differ.
        val reset = line(threshold = 0.8, from = 0.9, kept = false)
        assertTrue(reset.contains("threshold=0.800") && reset.contains("from=0.900"))
        assertTrue(reset.contains("control=new"))
    }

    @Test
    fun aStepWithNoBarBeforeSaysDashNotZero() {
        val written = line(threshold = 0.8, from = -1.0, kept = false)
        assertTrue("an unmeasured bar reads as a number: $written", written.contains("from=-"))
        assertFalse("an unmeasured bar reads as a measured zero: $written", written.contains("from=0"))
    }

    @Test
    fun onlyATeachThatMovedTheBarIsWritten() {
        // A re-teach that came back at the number the step had says nothing the query can use, and twenty of them
        // pushed the run's own lines out of a file with a front trim.
        assertFalse(RunLedger.barMoved(from = 0.9, threshold = 0.9))
        assertTrue(RunLedger.barMoved(from = 0.9, threshold = 0.8))
        assertTrue(RunLedger.barMoved(from = 0.8, threshold = 0.9))
        // A step that had no bar before is new, not raised.
        assertFalse(RunLedger.barMoved(from = -1.0, threshold = 0.8))
    }

    @Test
    fun aValueWithASeparatorInItCannotSplitTheLine() {
        val written = RunLedger.teachLine(
            at = 1L, event = "rowpath:e1", acct = "a=1", step = "path-0",
            threshold = 0.8, controlKept = false, from = -1.0
        )
        assertEquals("the field count changed: $written", 8, written.trim().split(' ').size)
    }
}
