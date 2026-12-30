package com.fishbot

import com.fishbot.record.pressAskedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line a stopped run writes about its own presses.
 *
 * The two numbers were already in memory and read by nobody: what the run asked the phone to do, and
 * what actually left it. A run that counted presses and dispatched none - a gesture the system would
 * not take, a service that went away between the gate and the call - used to leave a log that reads
 * exactly like a run that pressed and changed nothing, which is the question the log is read for.
 */
class PressAskedLineTest {

    @Test
    fun aRunThatPressedNothingSaysNothing() {
        assertEquals("no press, nothing to explain", "", pressAskedLine(0, 0))
        assertEquals("a negative ask is not a sentence either", "", pressAskedLine(-3, -3))
    }

    @Test
    fun theLineCarriesBothNumbers() {
        val line = pressAskedLine(12, 11)
        assertTrue("the presses it asked for: $line", line.contains("12"))
        assertTrue("the gestures that left: $line", line.contains("11"))
    }

    @Test
    fun aCancelledPressIsNamedSoTheLineCannotContradictItself() {
        // Ten asked, ten taken by Android, one of them abandoned by the phone: the count of presses
        // the run made is nine, and a line built from that count alone read «asked 9, left 10».
        val line = pressAskedLine(10, 10, cancelled = 1)
        assertTrue("what it asked for: $line", line.contains("10"))
        assertTrue("and the one the phone abandoned is said: $line", line.contains("اتلغت 1"))
    }

    @Test
    fun anOrdinaryRunKeepsTheLineItHad() {
        val line = pressAskedLine(12, 11, cancelled = 0)
        assertEquals(
            "no third number when there is nothing to explain",
            "طلبت 12 دوسة · طلع منهم 11",
            line
        )
    }

    @Test
    fun aCounterThatWentBackwardsIsClamped() {
        val line = pressAskedLine(5, -2)
        assertTrue("never a negative count: $line", line.contains("0"))
        assertTrue("and never the minus sign: $line", !line.contains("-"))
    }

    @Test
    fun aRunOfTwoEventsWithNoCancellationSaysZero() {
        // The defect this replaced: asked was run-level and the other side was the event's count, so a mode
        // playing three events printed the two earlier events' presses as cancellations.
        assertEquals(0, com.fishbot.record.cancelledOf(12, 12))
        assertEquals("طلبت 12 دوسة · طلع منهم 12", com.fishbot.record.pressAskedLine(12, 12, 0))
        // And one real cancellation still shows as one.
        assertEquals(1, com.fishbot.record.cancelledOf(12, 11))
    }

    @Test
    fun aPressThePhoneCancelledMakesTheThirdNumberMove() {
        // The defect this exists for: asked and made were two ints incremented together and only one was
        // ever decremented, so cancelled was zero on every run and the third number never printed. The
        // tally owns both sides, so a press and a cancellation have to be able to disagree.
        val tally = com.fishbot.record.PressTally()
        tally.press()
        tally.press()
        tally.press()
        assertEquals(0, tally.cancelledCount)
        assertEquals("طلبت 3 دوسة · طلع منهم 3", com.fishbot.record.pressAskedLine(tally.asked, tally.made, tally.cancelledCount))
        tally.cancelled()
        assertEquals(1, tally.cancelledCount)
        assertEquals(
            "طلبت 3 دوسة · طلع منهم 2 · اتلغت 1",
            com.fishbot.record.pressAskedLine(tally.asked, tally.made, tally.cancelledCount)
        )
        // And it is run-level: more presses after a cancellation keep both sides moving.
        tally.press()
        assertEquals(4, tally.asked)
        assertEquals(3, tally.made)
        assertEquals(1, tally.cancelledCount)
    }
}
