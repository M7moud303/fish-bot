package com.fishbot

import com.fishbot.record.EffectWatch
import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import com.fishbot.record.StepEffect
import com.fishbot.store.EventRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The presses the app measured and found nothing.
 *
 * A press that changes nothing writes `press=nothing` and no `effect=` line, so the day report - which counts
 * `event=done` presses, the seams and the effect lines - said nothing about it. The run he is chasing, a floor raised
 * by a bad sample with every press reading as nothing, read in the file as a timing accident: `unchecked N` with
 * `ended` under it, which means "we did not measure this press", when the app did measure it and that measurement is
 * what stopped the run.
 */
class DeadTapsTest {

    private fun nothing(at: Long, noise: Int = 900, event: String = "rowpath:e1") = RunLedger.pressNothingLine(
        at = at, event = event, step = "s1", box = "10,10,100x100", share = 0.0f, dead = 1,
        changed = 0, cells = 40, floor = 2, acct = "a", noise = noise
    )

    private fun effect(at: Long, event: String = "rowpath:e1") = RunLedger.effectLine(
        at = at, event = event, step = "s1",
        effect = StepEffect.NONE_WORD, delta = -1.0, waited = -1L, why = "ended"
    )

    @Test
    fun twoDeadPressesAreCountedWithTheirBar() {
        val counted = LedgerShare.deadTaps(listOf(nothing(1L), nothing(2L)))
        assertTrue("the dead presses are not counted: $counted", counted.contains("dead-taps 2 of"))
        assertTrue("the bar they were judged at is not named: $counted", counted.contains("noise 900"))
    }

    @Test
    fun anUnmeasuredBarSaysFixNotANumber() {
        val counted = LedgerShare.deadTaps(listOf(nothing(1L, noise = -1), nothing(2L, noise = -1)))
        assertTrue("an unmeasured floor is printed as a number: $counted", counted.contains("noise fix"))
    }

    @Test
    fun aDayWithNoDeadPressSaysNothing() {
        assertEquals("a day with no dead press prints a line anyway", "", LedgerShare.deadTaps(listOf(effect(1L))))
    }

    @Test
    fun deadPressesAloneAreStillCounted() {
        // The run he is sending: the presses changed nothing and the run aborted, so no effect line was written.
        // The count must not depend on a population that is empty in exactly that run.
        val counted = LedgerShare.deadTaps(listOf(nothing(1L), nothing(2L), nothing(3L)))
        assertTrue("the count is empty without effect lines: $counted", counted.contains("dead-taps 3 of 3"))
    }

    @Test
    fun theLatestDeadPressIsFlagged() {
        val rows = listOf(EventRow("e1", "الصف الأول"))
        val flagged = LedgerShare.effectFlags(listOf(nothing(1L)), rows)
        assertTrue("the row whose last press changed nothing is not flagged: $flagged", flagged.contains("الصف الأول"))
        assertTrue("the flag is not in the flags' sentence shape: $flagged", flagged.contains(EffectWatch.SENTENCE_DEAD))
    }

    @Test
    fun aPressThatLandsAfterADeadOneIsNotFlagged() {
        val rows = listOf(EventRow("e1", "الصف الأول"))
        val landed = RunLedger.pressElsewhereLine(
            at = 2L, event = "rowpath:e1", step = "s1", box = "10,10,100x100",
            share = 0.4f, popup = "no", gone = 1, acct = "a"
        )
        val flagged = LedgerShare.effectFlags(listOf(nothing(1L), landed), rows)
        assertFalse("a row that recovered is flagged for a fault that is gone: $flagged", flagged.contains("الصف الأول"))
    }
}
