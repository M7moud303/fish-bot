package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.RunLedger
import com.fishbot.store.LastRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The run that was cut off has to leave something behind that survives the kill.
 *
 * A half-played event replayed from step 0 with nothing anywhere saying why, and the sentence he got was
 * about the service coming back on its own rather than about his run. This is the record that fixes that:
 * one per run, written when it starts, when it moves, and when it ends - and closed as killed when the app
 * starts and finds one still open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LastRunTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("last_run", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun begin(steps: Int = 4) = LastRun.begin(
        context = context,
        id = "run-1",
        startedAt = 1_000L,
        account = "acc1",
        eventId = "row-1",
        eventName = "الحدث الأول",
        steps = steps,
        stepId = "step-0"
    )

    private fun awaitStep(expected: Int): Int {
        var spins = 0
        var step = -1
        while (spins++ < 200) {
            step = LastRun.last(context)?.step ?: -1
            if (step == expected) return step
            Thread.sleep(5)
        }
        return step
    }

    @Test
    fun aRunThatStartsIsOpenAndSaysWhereItIs() {
        begin()
        val open = LastRun.open(context)
        assertTrue("a run with no end is open", open != null && open.open)
        assertEquals("run-1", open!!.id)
        assertEquals(0, open.step)
    }

    @Test
    fun aPositionIsWrittenAndReadBack() {
        begin()
        LastRun.atStep(context, index = 2, steps = 4, stepId = "step-2")
        assertEquals("the position lands", 2, awaitStep(2))
        assertEquals("step-2", LastRun.last(context)?.stepId)
    }

    @Test
    fun theFirstEndWins() {
        begin()
        LastRun.end(context, endedAt = 5_000L, reason = "خلص")
        LastRun.end(context, endedAt = 9_000L, reason = "الخدمة وقفت")
        val last = LastRun.last(context)
        assertEquals("the run stopped once, and that is the ending it keeps", 5_000L, last!!.endedAt)
        assertEquals("خلص", last.reason)
        assertFalse(last.open)
    }

    @Test
    fun anOpenRecordIsReconciledAsKilled() {
        begin()
        LastRun.atStep(context, index = 2, steps = 4, stepId = "step-2")
        awaitStep(2)

        val killed = LastRun.reconcile(context, now = 60_000L)
        assertTrue("there was an open record to close", killed != null)
        assertEquals(LastRun.KILLED, killed!!.reason)
        assertEquals("and it kept the step it died on", 2, killed.step)
        assertNull("nothing is open any more", LastRun.open(context))
        assertNull("and a second start finds nothing to close", LastRun.reconcile(context, 61_000L))
    }

    /**
     * The death notice is not the run's last activity.
     *
     * The service writes `run=killed` before anything else on the next launch, so the newest ledger
     * line at the moment the record is reconciled is that notice - and the run was dated by it. A run
     * killed at 22:40 and reopened at 09:00 read «آخر نشاط 09:00»: the run appeared to have played all
     * night, and the gap between death and launch, which the sentence exists to say, was the one thing
     * it could not say.
     */
    @Test
    fun aDeathNoticeIsNotTheRunsLastActivity() {
        begin()
        RunLedger.file(context).delete()
        RunLedger.begin(context, 1_000L, "rowpath:arena", loop = 0)
        RunLedger.append(context, "t=61000 run=attempt event=x step=s0")
        RunLedger.killed(context, 7_201_000L, 1_000L, "rowpath:arena")
        var spins = 0
        while (RunLedger.pending() > 0 && spins++ < 200) Thread.sleep(5)

        val killed = LastRun.reconcile(context, now = 7_201_000L)
        assertTrue("there was an open record to close", killed != null)
        assertEquals(
            "the death notice was read as the run's last activity",
            61_000L,
            killed!!.endedAt
        )
        assertEquals("the launch that noticed the death is not in the record", 7_201_000L, killed.detectedAt)
        val line = LastRun.line(killed)
        assertTrue("the sentence lost the last activity: $line", line.contains("آخر نشاط"))
        assertTrue("the sentence lost the gap between death and launch: $line", line.contains("اتعرف عليه"))
    }

    @Test
    fun theSentenceSaysWhereTheRunWas() {
        val record = LastRun.Record(
            id = "run-1", startedAt = 1_000L, account = "acc1",
            eventId = "row-1", eventName = "الحدث الأول",
            step = 2, steps = 4, stepId = "step-2",
            endedAt = 60_000L, reason = LastRun.KILLED
        )
        assertEquals(
            "آخر تشغيل: وقف فجأة عند «الحدث الأول» خطوة 3 من 4",
            LastRun.line(record)
        )
        assertEquals(
            "a clean end does not alarm him",
            "آخر تشغيل: خلص «الحدث الأول» خطوة 3 من 4",
            LastRun.line(record.copy(reason = ""))
        )
        assertEquals("and no record says nothing at all", "", LastRun.line(null))
    }
}
