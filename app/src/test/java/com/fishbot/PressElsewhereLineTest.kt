package com.fishbot

import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A press that landed somewhere else belongs to the day it happened on, and says which event it was.
 *
 * The line started with `press=elsewhere`, and the report's day filter reads the first field as `t=`. So every
 * one of these lines landed in the «earlier» bucket whatever day it was written on - the same defect the run
 * markers had - and with no `event=` on it the day's tap figures could not attribute it to anything.
 */
class PressElsewhereLineTest {

    @Test
    fun theLineStartsWithItsOwnTimeAndNamesItsEvent() {
        val line = RunLedger.pressElsewhereLine(
            at = 1_700_000_000_000L,
            event = "rowpath:event-1",
            step = "s1",
            box = "10,20,30x40",
            share = 0.42f,
            popup = "no"
        )
        assertTrue("the time is the first field, the one the day filter reads", line.startsWith("t=1700000000000"))
        assertTrue(line.contains("event=rowpath:event-1"))
        assertTrue(line.contains("press=elsewhere"))
    }

    @Test
    fun aPressFromTodayStaysInTodaysSection() {
        val at = System.currentTimeMillis()
        val line = RunLedger.pressElsewhereLine(at, "rowpath:event-1", "s1", "1,2,3x4", 0.5f, "unknown")
        val dayStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val (today, earlier) = LedgerShare.splitByDay(listOf(line), dayStart)
        assertEquals("the line is today's", 1, today.size)
        assertEquals("and nothing fell out of the day", 0, earlier)
    }
}
