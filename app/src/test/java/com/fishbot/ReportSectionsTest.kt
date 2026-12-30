package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The report he sends carries the reasons, not only the attempts.
 *
 * A day of use produced a file with fourteen hundred attempt lines and one crash record, and nothing in it
 * saying why a run stopped: the stop line lives in log.txt and the refusals in safety.log, and neither
 * could leave the phone. The two sections are added inside the cap that already exists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReportSectionsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "runledger").deleteRecursively()
        File(context.filesDir, "last-crash.txt").delete()
        RunLedger.file(context).delete()
        File(context.filesDir, "log.txt").delete()
        File(context.filesDir, "safety.log").delete()
    }

    private fun seedLedger() {
        // A report is only built when there is something in it: one line is enough.
        RunLedger.append(context, "t=1 step=step-0 outcome=found waited=900")
        var spins = 0
        while (RunLedger.pending() > 0 && spins++ < 200) Thread.sleep(5)
    }

    private fun report(): String {
        val file = LedgerShare.report(context) ?: error("no report was built")
        return file.readText()
    }

    @Test
    fun theStopLineAndTheRefusalsTravelWithTheReport() {
        seedLedger()
        File(context.filesDir, "log.txt").writeText(
            "سكان: 40 ms\nوقف آمن: اللعبة مش قدامي — row-x اتحول لـ«محل نظر»\n"
        )
        File(context.filesDir, "safety.log").writeText(
            "tap refused: the ticket guard did not clear this press\n"
        )

        val text = report()
        assertTrue("the log section is there", text.contains("--- log (last"))
        assertTrue(
            "and it carries the stop line, which is the sentence he needs",
            text.contains("وقف آمن")
        )
        assertTrue("the safety section is there", text.contains("--- safety (last"))
        assertTrue(
            "with the refusal in it",
            text.contains("the ticket guard did not clear this press")
        )
        assertTrue("and the header counts both", text.contains("log lines 2") && text.contains("safety lines 1"))
    }

    @Test
    fun anEventThatEndedWithNoPressIsCountedInTheHeader() {
        // The runner writes presses= on every event=done line; without this count a day of events that
        // ended having touched nothing reads exactly like a day of good ones.
        val lines = listOf(
            "t=1 event=done id=row-1 presses=4 done=true",
            "t=2 event=done id=row-2 presses=0 done=false",
            "t=3 event=done id=row-3 presses=0 done=false",
            "t=4 event=rowpath:event-1 step=s1 attempt=1 outcome=found score=0.9"
        )
        assertEquals(
            "events 3 · pressed 1 · zero-press 2",
            LedgerShare.eventPresses(lines)
        )
    }

    @Test
    fun aLedgerWithoutEventLinesSaysDashRatherThanZero() {
        // Older builds write no event=done lines at all, and an attempt line is not one.
        assertEquals("events —", LedgerShare.eventPresses(listOf("t=1 step=s1 outcome=found")))
        assertEquals("events —", LedgerShare.eventPresses(emptyList()))
    }

    @Test
    fun theHeaderCountsWhatThePressesWereProvenToHaveDone() {
        // One of each: a press seen to land, one watched and not seen to do anything, and a step that
        // declared nothing. Unchecked is not a pass, so it is counted on its own.
        val lines = listOf(
            "t=1 effect=changed event=rowpath:e1 step=s1 delta=0.41 waited=700",
            "t=2 effect=unchanged event=rowpath:e1 step=s2 delta=0.02 waited=2500",
            "t=3 effect=unchecked event=rowpath:e1 step=s3 delta=- waited=0",
            "t=4 event=rowpath:e1 step=s3 attempt=1 outcome=ambiguous score=0.88"
        )
        assertEquals(
            "effects 3 · changed 1 · unchanged 1 · unchecked 1 · ambiguous 1",
            LedgerShare.effectHealth(lines)
        )
    }

    @Test
    fun theCutOffLineNamesTheNewestKilledRunAndItsThreeMoments() {
        // Three runs the phone ended today, oldest first. The newest began at now-7000, last spoke at
        // now-1500 and was noticed at now-1000. The line used to say "unknown" three times and describe
        // the first of the three: every field was read with its key written without the "=", so each
        // value came back as "=123" and no number parsed out of it - including the one that picks the
        // newest.
        val now = 1_800_000_000_000L
        val lines = listOf(
            RunLedger.boundaryLine(
                now - 3000, "run-1", RunLedger.BOUNDARY_KILLED, "e1", "s1", "n",
                began = now - 9000, last = now - 4000
            ),
            RunLedger.boundaryLine(
                now - 2000, "run-2", RunLedger.BOUNDARY_KILLED, "e2", "s2", "n",
                began = now - 8000, last = now - 2500
            ),
            RunLedger.boundaryLine(
                now - 1000, "run-3", RunLedger.BOUNDARY_KILLED, "e3", "s3", "n",
                began = now - 7000, last = now - 1500
            )
        )
        // The three moments are printed as times, not as the epoch the seam stores. A 13-digit number
        // in this line means the reader was left to subtract two of them himself.
        val cutOff = LedgerShare.cutOffLine(lines, now) ?: ""
        assertTrue("no raw epoch in «$cutOff»", !Regex("\\d{10,}").containsMatchIn(cutOff))
        assertTrue(
            "the three moments are named: «$cutOff»",
            cutOff.startsWith("cut off — newest began ") &&
                cutOff.contains(" · last activity ") && cutOff.contains(" · noticed ")
        )
        // A day the phone did not end a run prints no line at all, never a row of unknowns.
        assertNull(LedgerShare.cutOffLine(listOf("t=1 event=rowpath:e1 step=s1 attempt=1 outcome=found"), now))
    }

    @Test
    fun aLedgerWithNoEffectLinesSaysDashAndOnlyNamesRefusalsItActuallyHas() {
        assertEquals("effects —", LedgerShare.effectHealth(listOf("t=1 event=rowpath:e1 step=s1 outcome=found")))
        assertEquals(
            "effects — · ambiguous 2",
            LedgerShare.effectHealth(
                listOf(
                    "t=1 event=rowpath:e1 step=s1 attempt=1 outcome=ambiguous score=0.88",
                    "t=2 event=rowpath:e1 step=s1 attempt=2 outcome=ambiguous score=0.87"
                )
            )
        )
    }

    @Test
    fun theReasonsSurviveTheCapAndTheNewestLinesAreWhatStay() {
        // A full day's log against the report's ceiling: the file must stay inside it and still carry the
        // newest lines, because the trim drops from the front.
        seedLedger()
        val filler = "x".repeat(200_000)
        File(context.filesDir, "log.txt").writeText(filler + "\nآخر سطر: وقفت على صفحتنا\n")
        File(context.filesDir, "safety.log").writeText("آخر سطر أمان\n")

        val text = report()
        assertTrue("inside the cap", text.length < 1_500_000)
        assertTrue("the newest log line is in it", text.contains("آخر سطر: وقفت على صفحتنا"))
        assertTrue("and the newest safety line", text.contains("آخر سطر أمان"))
    }
}
