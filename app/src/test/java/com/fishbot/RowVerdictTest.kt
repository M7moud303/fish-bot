package com.fishbot

import com.fishbot.record.RunLedger
import com.fishbot.record.StopWhy
import com.fishbot.store.EventStore
import com.fishbot.ui.RowVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row card's verdict, without a phone and without a run.
 *
 * The rule under all of these: «تمام» comes from the clean finish and from nothing else, and a
 * number that was never measured is not a zero. A blank stop note used to mean three different
 * things - clean, cut off, stopped by the app - and the card printed the first one for all three.
 */
class RowVerdictTest {

    /** A fixed formatter, so a failure names the state and not the clock. */
    private val stamp: (Long) -> String = { at -> "T$at" }

    private fun run(
        at: Long = 1_000L,
        done: Int = 9,
        of: Int = 9,
        why: String = "",
        skipped: Int = 0,
        first: Int = 6
    ) = EventStore.LastRun(
        at = at, ms = 60_000L, done = done, of = of, tries = 9, first = first,
        why = why, v = "test", skipped = skipped
    )

    private fun verdict(
        lastRun: EventStore.LastRun? = null,
        unfinished: RunLedger.RunStart? = null,
        runs: Int = 0,
        lastRunAt: Long = 0L,
        stopNote: String = ""
    ) = RowVerdict.of(
        lastRun = lastRun,
        unfinished = unfinished,
        runs = runs,
        lastRunAt = lastRunAt,
        stopNote = stopNote,
        // Named: the two interruption parameters were added between stopNote and stamp, and the
        // positional call passed the stamp function into a Long - the test source set did not compile,
        // so the whole unit-test task could not run.
        stamp = stamp
    )

    @Test
    fun aRowTaughtAndNeverRunSaysSoAndHasNoHistory() {
        val v = verdict()
        assertEquals(RowVerdict.State.NEVER, v.state)
        assertEquals("لسه ماتشغّلش", v.line)
        assertEquals("ماتشغّلش", v.short)
        assertNull(v.bar)
        assertEquals("", v.history)
    }

    @Test
    fun aRunThatBeganAndNeverEndedIsCutOffWithNoBar() {
        val v = verdict(
            lastRun = run(),
            unfinished = RunLedger.RunStart(at = 2_000L, loop = 1, event = "event-1"),
            runs = 1,
            lastRunAt = 2_000L
        )
        assertEquals(RowVerdict.State.CUT, v.state)
        assertEquals("آخر تشغيل T2000 · اتقطع قبل ما يخلص", v.line)
        assertEquals("اتقطع قبل ما يخلص", v.short)
        // The repair only: the line already says it was cut off.
        assertEquals(StopWhy.RUN_CUT_OFF.next, v.note)
        assertNull(v.bar)
    }

    @Test
    fun aStoppedRunKeepsTheRunnersOwnWordsAndAFilledBar() {
        val why = StopWhy.STEP_NOT_MATCHED.line()
        val v = verdict(lastRun = run(done = 4, of = 9, why = why), runs = 1, lastRunAt = 1_000L)
        assertEquals(RowVerdict.State.STOPPED, v.state)
        // done = 4 is the index the run was waiting on, so the sentence names step 5.
        assertEquals("آخر تشغيل T1000 · وقفت عند الخطوة 5 من 9", v.line)
        assertEquals("وقف عند 5 من 9", v.short)
        assertEquals(why, v.note)
        assertEquals(4f / 9f, v.bar!!, 0.0001f)
        assertTrue(v.warn)
    }

    @Test
    fun aStopAtTheFirstStepIsStepOneAndNotStepZero() {
        // The index is 0 for a run that stopped while waiting for the very first step, and a card that
        // printed it as a step number said «الخطوة 0», which is not a step of any event.
        val v = verdict(
            lastRun = run(done = 0, of = 9, why = StopWhy.STEP_TIMEOUT.line()),
            runs = 1, lastRunAt = 1_000L
        )
        assertEquals(RowVerdict.State.STOPPED, v.state)
        assertEquals("آخر تشغيل T1000 · وقفت عند الخطوة 1 من 9", v.line)
        assertEquals("وقف عند 1 من 9", v.short)
        assertEquals("and the bar still measures how far it got", 0f, v.bar!!, 0.0001f)
    }

    @Test
    fun onlyTheCleanFinishSaysTammam() {
        val v = verdict(lastRun = run(), runs = 1, lastRunAt = 1_000L)
        assertEquals(RowVerdict.State.DONE, v.state)
        assertEquals("آخر تشغيل T1000 · تمام، 9 خطوات من غير وقفة", v.line)
        assertEquals("تمام · 9 خطوات · 6 من أول مرة", v.short)
        assertEquals(1f, v.bar!!, 0f)
        assertFalse(v.warn)
    }

    @Test
    fun aFinishThatPassedOverStepsIsNotClean() {
        val v = verdict(lastRun = run(skipped = 2), runs = 1, lastRunAt = 1_000L)
        assertEquals(RowVerdict.State.DONE_SKIPPED, v.state)
        assertEquals("آخر تشغيل T1000 · خلص — بس عدّى خطوتين. الحدث مش كامل.", v.line)
        assertEquals("خلص · عدّى خطوتين", v.short)
        assertEquals(1f, v.bar!!, 0f)
        assertTrue(v.warn)
    }

    @Test
    fun aRunThatScoredStepsAndNoneFirstTimeSaysZero() {
        // Nine steps recorded and none of them first time is a real zero, and «مش مقيس» over it read
        // as a run that died on its first step. The number is measured; it is just zero.
        val v = verdict(lastRun = run(first = 0), runs = 1, lastRunAt = 1_000L)
        assertEquals("تمام · 9 خطوات · 0 من أول مرة", v.short)
    }

    @Test
    fun aRunThatEndedBeforeAnyStepWasScoredIsStoppedAndClaimsNoFirstTry() {
        // A run that ended before any step could be scored has no first-try number, and a zero there would read as
        // "every step needed a second go". It is also not a finished run: the card applies the report's own condition
        // now, so this is STOPPED at the first step, and its short line claims no first-try count at all - «مش مقيس»
        // belongs to the readers that still show a run with nothing scored (FirstTry itself, and the step's page).
        val v = verdict(lastRun = run(done = 0, first = 0), runs = 1, lastRunAt = 1_000L)
        assertEquals(RowVerdict.State.STOPPED, v.state)
        assertFalse("no first-try claim on a run that scored nothing", v.short.contains("مش مقيس"))
        assertFalse(v.short.contains("من أول مرة"))
    }

    @Test
    fun theHistoryLineCountsRunsAndStampsTheRowsOwnRunTime() {
        // The time comes from the row's last-run time, never from its update stamp: renaming a row
        // is not a run, and the line cannot move when it is renamed.
        assertEquals("اشتغل 3 مرات · آخرها T1000",
            verdict(run(at = 1_000L), runs = 3, lastRunAt = 1_000L).history)
        assertEquals("اشتغل مرة واحدة · آخرها T1000",
            verdict(run(at = 1_000L), runs = 1, lastRunAt = 1_000L).history)
        assertEquals("اشتغل مرتين · آخرها T1000",
            verdict(run(at = 1_000L), runs = 2, lastRunAt = 1_000L).history)
    }

    @Test
    fun aCountWithNoRecordIsNotNeverRan() {
        // Rows from before the runner wrote run objects: the count is real and the record is not.
        // «لسه ماتشغّلش» about a row that ran is the same kind of lie as «تمام».
        val v = verdict(runs = 4, lastRunAt = 0L)
        assertEquals(RowVerdict.State.RAN_UNRECORDED, v.state)
        assertEquals("اشتغل قبل كده — آخر تشغيل مش مسجل", v.line)
        assertEquals("اشتغل 4 مرات", v.history)
        // Nothing is asked of him to fill the gap.
        assertEquals("", v.note)
        assertNull(v.bar)
    }

    @Test
    fun aCountWithNoRecordStillPrintsWhatTheStopSaid() {
        // The missing timestamp is the app's gap, not his answer: the stop note is what happened.
        val v = verdict(runs = 4, lastRunAt = 1_700L, stopNote = "وقفت عند الخطوة 3 من 9")
        assertEquals(RowVerdict.State.RAN_UNRECORDED, v.state)
        assertEquals("وقفت عند الخطوة 3 من 9", v.note)
        assertEquals("اشتغل 4 مرات · آخرها T1700", v.history)
    }

    @Test
    fun aRunWithNoTotalHasNoBarToDraw() {
        // A record with no steps counted is not a zero, it is nothing to divide by.
        val v = verdict(run(done = 0, of = 0, why = StopWhy.RUN_TOO_LONG.line()), runs = 1, lastRunAt = 1_000L)
        assertNull(v.bar)
        assertEquals(RowVerdict.State.STOPPED, v.state)
    }
    @Test
    fun aRunThatReachedFewerStepsThanTheEventHasDidNotFinish() {
        // An older build's record has no reason field, so why is blank and the card called it done: «تمام، 7 من غير
        // وقفة» about a run that stopped at 3 of 7, while the report counted the same run as stopped.
        val v = verdict(lastRun = run(done = 3, of = 7, why = ""))
        assertEquals(RowVerdict.State.STOPPED, v.state)
        // done is the 0-based index the runner records, so stepNumber(3) is the fourth step: the sentence says
        // «وقف عند 4 من 7», the same rule the stopped branch above already applies.
        assertEquals("وقف عند 4 من 7", v.short)
        assertTrue("and it is a warning, not a clean finish", v.warn)
        assertTrue("the bar is the fraction it got", v.bar != null && v.bar!! < 1f)
    }

    @Test
    fun aRunThatFinishedStillReadsAsDone() {
        val v = verdict(lastRun = run(done = 7, of = 7, why = ""))
        assertEquals(RowVerdict.State.DONE, v.state)
        assertFalse(v.warn)
    }

    @Test
    fun theListDoesNotBorrowTheLedgersOpenRun() {
        // The ledger's open run has no event on it - the begin line is written before the event is known - so a list
        // that handed it to every row said «اتقطع قبل ما خلص» about every row while a run was still going. The row's
        // own card passes null for the same reason, and the row's own interrupted marker still carries a real kill.
        val home = java.io.File("src/main/java/com/fishbot/ui/HomeActivity.kt").readText()
        assertFalse(
            "the list must not read the ledger's open run",
            home.contains("RunLedger.unfinished(")
        )
        assertTrue(
            "and hands the verdict no unfinished run",
            home.contains("unfinished = null,")
        )
    }

}
