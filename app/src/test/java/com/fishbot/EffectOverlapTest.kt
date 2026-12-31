package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import com.fishbot.record.StepEffect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two numbers on the effect line that used to say the opposite of the truth.
 *
 * `waited=0` was written where no window ever opened, which reads as a measured zero wait; -1 is the honest value and
 * the line prints `-`, the way it already prints `-` for an unmeasured delta.
 *
 * And `why=ended` was written from the door that is not the run ending - a second press landing before the first one's
 * window closed - so a fast row produced the one word that is not a capture fault, and the report sent him after a
 * stopping bug that is not there.
 */
class EffectOverlapTest {

    private fun line(why: String, waited: Long = 500L) = RunLedger.effectLine(
        at = 1L, event = "rowpath:e1", step = "s1",
        effect = StepEffect.NONE_WORD, delta = -1.0, waited = waited, why = why
    )

    @Test
    fun noWindowOpenedPrintsNoWait() {
        val written = line("overlapped", waited = -1L)
        assertTrue("the line does not say the wait was not measured: $written", written.contains("waited=-"))
        assertFalse("and it does not print a measured zero: $written", written.contains("waited=0"))
        // A real wait still prints as a number.
        assertTrue(line("moved", waited = 400L).contains("waited=400"))
    }

    @Test
    fun anOverlappedPressIsCountedUnderItsOwnWord() {
        val counted = LedgerShare.effectHealth(listOf(line("overlapped"), line("overlapped"), line("ended")))
        assertTrue("the overlapped presses are not counted: $counted", counted.contains("· overlapped 2"))
        assertTrue("the ended press is not counted: $counted", counted.contains("· ended 1"))
    }

    @Test
    fun aDayWithNoOverlapSaysNothingAboutIt() {
        val counted = LedgerShare.effectHealth(listOf(line("ended")))
        assertFalse("a word he does not have that day is printed anyway: $counted", counted.contains("overlapped"))
    }
}
