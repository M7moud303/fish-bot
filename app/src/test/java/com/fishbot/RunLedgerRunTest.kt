package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.learn.AttemptHistory
import com.fishbot.record.Match
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A run that never ended has to be visible as that, and nothing more.
 *
 * A low-memory kill, an OEM cleaner, a force-stop, a reboot or accessibility being taken away all
 * end a run without throwing anything, so nothing is written and a page that reads only the last
 * run's outcome shows «تمام» for a run that died at step 2. One line at the start and one at the
 * end is the whole fix: a begin with no end after it is a run that was cut off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunLedgerRunTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        RunLedger.file(context).delete()
    }

    /** The ledger is written on its own thread, so a test waits for the lines it queued. */
    private fun settle(lines: Int) {
        repeat(200) {
            val file = RunLedger.file(context)
            if (file.isFile && file.readLines().count { it.isNotBlank() } >= lines) return
            Thread.sleep(10)
        }
    }

    private fun attempt(step: String, outcome: String) = RunLedger.line(
        1_700_000_001_000, "الصيد بالرمح تحت الماء", step, 1,
        Match(1, 2, 3, 4, 0.93, 0.4, templateScale = 0.5f), 0.86, 420L, outcome
    )

    @Test
    fun aRunThatNeverEndedIsReportedWithItsStart() {
        RunLedger.begin(context, 1_700_000_000_000, "الصيد بالرمح تحت الماء", 2)
        RunLedger.append(context, attempt("step-1", "found"))
        RunLedger.append(context, attempt("step-2", "timeout"))
        settle(3)

        val open = RunLedger.unfinished(context)

        assertTrue(open != null && open.at == 1_700_000_000_000L && open.loop == 2 && open.event == "الصيد بالرمح تحت الماء")
    }

    @Test
    fun theLastLineTimeIsTheNewestLineNotTheOldest() {
        // read() hands the file back in the order it was written, so the newest line is the last one.
        // The scan took the first - a line older than the run itself - and LastRun's floor check threw
        // that away, so every run the phone killed was dated by the launch that noticed it rather than
        // by the last moment it wrote anything.
        RunLedger.begin(context, 1_700_000_000_000, "الصيد", 1)
        RunLedger.append(
            context,
            RunLedger.line(
                1_700_000_500_000, "rowpath:e1", "step-1", 1,
                Match(1, 2, 3, 4, 0.93, 0.4, templateScale = 0.5f), 0.86, 420L, "found"
            )
        )
        settle(2)

        assertEquals(1_700_000_500_000L, RunLedger.lastLineTime(context))
    }

    @Test
    fun theRunLinesAreNotAttempts() {
        RunLedger.begin(context, 1_700_000_000_000, "الصيد", 1)
        RunLedger.append(context, attempt("step-1", "found"))
        RunLedger.append(context, attempt("step-2", "timeout"))
        settle(3)

        val attempts = AttemptHistory.parseAll(RunLedger.read(context, 50).joinToString("\n"))

        assertEquals("two attempts are still two attempts, not three", 2, attempts.size)
    }

    @Test
    fun aRunThatEndedIsNotUnfinished() {
        RunLedger.begin(context, 1_700_000_000_000, "الصيد", 1)
        RunLedger.end(context, 1_700_000_003_000, "FINISHED")
        settle(2)

        assertNull(RunLedger.unfinished(context))
    }

    @Test
    fun theNewestRunIsTheOneReported() {
        RunLedger.begin(context, 1_700_000_000_000, "الصيد", 1)
        RunLedger.end(context, 1_700_000_001_000, "FINISHED")
        RunLedger.begin(context, 1_700_000_002_000, "حدث تاني", 1)
        settle(3)

        val open = RunLedger.unfinished(context)

        assertEquals(1_700_000_002_000L, open?.at)
        assertEquals("a name with spaces comes back whole", "حدث تاني", open?.event)
    }

    @Test
    fun anEmptyLedgerHasNoUnfinishedRun() {
        assertNull(RunLedger.unfinished(context))
    }
}
