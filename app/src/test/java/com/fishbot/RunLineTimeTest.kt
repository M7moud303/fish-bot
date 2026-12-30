package com.fishbot

import com.fishbot.record.RunLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row's time is the played part, with the rest said beside it.
 *
 * EventRow.lastRunMs is the whole span; the header's played-today subtracts the time the phone was away and the
 * time spent teaching. Printing the whole span on the row gave two numbers for the same runs that did not add up,
 * and lost the difference between «the bot was slow» and «the phone was away».
 */
class RunLineTimeTest {

    private val at = 1_800_000_000_000L

    @Test
    fun aRunWithNeitherAwayNorTeachKeepsItsTimeExactly() {
        val line = RunLine.of(at = at, now = at, done = 3, of = 3, ms = 134_000L, first = 3)
        assertTrue(line, line.contains("2:14"))
        assertTrue("no parentheses when there is nothing to say", !line.contains("("))
    }

    @Test
    fun theAwayPartIsSaidBesideThePlayedPart() {
        val line = RunLine.of(
            at = at, now = at, done = 3, of = 3, ms = 1_200_000L, first = 3,
            awayMs = 600_000L
        )
        assertTrue(line, line.contains("10:00"))
        assertTrue(line, line.contains("بعيد 10:00"))
    }

    @Test
    fun bothPartsAreNamedAndThePlayedPartIsWhatIsLeft() {
        val line = RunLine.of(
            at = at, now = at, done = 3, of = 3, ms = 1_200_000L, first = 3,
            awayMs = 600_000L, teachMs = 30_000L
        )
        assertTrue(line, line.contains("9:30"))
        assertTrue(line, line.contains("بعيد 10:00"))
        assertTrue(line, line.contains("تعليم 0:30"))
    }

    @Test
    fun partsLongerThanTheSpanCannotPrintANegativeTime() {
        val line = RunLine.of(
            at = at, now = at, done = 1, of = 1, ms = 60_000L, first = 1,
            awayMs = 90_000L
        )
        assertTrue(line, line.contains("0:00"))
        assertTrue(!line.contains("-"))
    }
}
