package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The day's event line, on the two kinds of line the runner writes for an event.
 *
 * A failed event wrote nothing the ledger could count: it reaches failEvent or abort, never finishEvent,
 * so a day of twelve events where eight failed read as a day of four. These are the rules that fix it, and
 * they are pure - the writer half needs a runner and a phone.
 */
class LedgerFailCountTest {

    private fun done(id: String, presses: Int, done: Boolean = true, pass: String = "") =
        RunLedger.eventDoneLine(1000L, id, presses, done, pass)

    private fun fail(id: String, presses: Int, step: Int = 6, of: Int = 8) =
        RunLedger.eventFailLine(1000L, id, presses, step, of, "الصورة مش موجودة")

    @Test
    fun aFailedEventIsCountedAndSitsBesideItsPresses() {
        val line = LedgerShare.eventPresses(listOf(done("a", 20), fail("b", 20)))
        assertEquals(
            "event runs 2 · finished 1 · failed 1 · pressed 2 · zero-press 0",
            line
        )
    }

    @Test
    fun aDryPassThatStoppedIsNotAFailedEvent() {
        // The proof the fail line owes, and the reason it carries pass= at all: a monitor pass and a
        // rehearsal press nothing by construction, so their stops are not events the bot broke on.
        val line = LedgerShare.eventPresses(
            listOf(
                RunLedger.eventFailLine(1000L, "real", 3, 2, 5, "الصورة مش موجودة"),
                RunLedger.eventFailLine(1000L, "dry", 0, 3, 5, "شاشة مش معروفة", pass = "monitor")
            )
        )
        assertEquals("event runs 1 · finished 0 · failed 1 · pressed 1 · zero-press 0 · passes 1", line)
    }

    @Test
    fun theTwoPartitionsEachSumToTheEvents() {
        // A clean event, a row's own failure, a stop the phone caused, and a failure before the first
        // press. finished + failed + stopped = 1 + 2 + 1 = 4, and pressed + zero-press = 3 + 1 = 4.
        val line = LedgerShare.eventPresses(
            listOf(
                done("clean", 5),
                fail("broke", 3, step = 2, of = 5),
                RunLedger.eventFailLine(1000L, "phone", 2, 3, 5, "الموبايل مش لاقي", blamed = false),
                fail("never-pressed", 0, step = 1, of = 5)
            )
        )
        assertEquals("event runs 4 · finished 1 · failed 2 · stopped 1 · pressed 3 · zero-press 1", line)
    }

    @Test
    fun aStopThePhoneCausedIsStoppedAndNotFailed() {
        // «الموبايل مش لاقي» is a line he has actually seen. It must not send him looking for a row that
        // is fine.
        val line = LedgerShare.eventPresses(
            listOf(RunLedger.eventFailLine(1000L, "phone", 2, 3, 5, "SLOW_DEVICE", blamed = false))
        )
        assertEquals("event runs 1 · finished 0 · stopped 1 · pressed 1 · zero-press 0", line)
    }

    @Test
    fun aDayOfFailuresIsNotADayOfNothing() {
        val line = LedgerShare.eventPresses(listOf(fail("a", 4), fail("b", 7), fail("c", 2)))
        assertEquals("event runs 3 · finished 0 · failed 3 · pressed 3 · zero-press 0", line)
    }

    @Test
    fun aFailedEventThatPressedNothingDoesNotCountAsPressed() {
        val line = LedgerShare.eventPresses(listOf(fail("a", 0), done("b", 5)))
        // An event that failed before its first press is in `events` and in zero-press: the two
        // partitions have to account for every event, or the line contradicts its own total.
        assertEquals("event runs 2 · finished 1 · failed 1 · pressed 1 · zero-press 1", line)
    }

    @Test
    fun anOlderBuildsLinesCarryNoFailedCountRatherThanAFailedZero() {
        // Nothing on these lines says whether an event failed - a build that wrote no fail line cannot
        // answer, and a «failed 0» here would be a measurement that was never taken.
        val line = LedgerShare.eventPresses(listOf(done("a", 3), done("b", 0, done = false)))
        assertEquals("event runs 2 · finished 2 · pressed 1 · zero-press 1", line)
        assertFalse("a zero here would be an answer the ledger never measured", line.contains("failed"))
    }

    @Test
    fun aDayWithNoEventLinesIsADash() {
        assertEquals("event runs —", LedgerShare.eventPresses(emptyList()))
    }

    @Test
    fun aDryPassIsNotAnEvent() {
        val line = LedgerShare.eventPresses(listOf(done("a", 0, done = false, pass = "monitor")))
        assertTrue(line, line.endsWith("passes 1"))
        assertTrue(line, line.startsWith("event runs 0 ·"))
    }

    @Test
    fun theFailLineCarriesWhereItStopped() {
        val line = fail("b", 20, step = 6, of = 8)
        assertTrue(line, line.startsWith("t=1000 event=fail id=b presses=20 "))
        assertTrue(line, line.contains(" step=6 "))
        assertTrue(line, line.contains(" of=8 "))
        assertTrue("«failed» without «where» is a fact he cannot act on", line.contains("why="))
    }
}
