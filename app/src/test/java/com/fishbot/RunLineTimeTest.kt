package com.fishbot

import com.fishbot.record.RunLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row's time is the played part, with the rest said beside it.
 *
 * EventRow.lastRunMs is already the played time - the one writer stores RunClock.playedMs, which subtracts the away
 * and teach parts - so the row prints that number and says the parts beside it in brackets. Subtracting them again
 * was a real bug for one commit: a run that stored 10:00 printed «7:00 (بعيد 3:00)».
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
    fun bothPartsAreNamedAndTheTimeIsNotSubtractedTwice() {
        // 9:30 played, of which 10:00 away and 0:30 teaching - the stored ms is already what was played, so the
        // line prints it as it stands and the parts only as the bracket.
        val line = RunLine.of(
            at = at, now = at, done = 3, of = 3, ms = 570_000L, first = 3,
            awayMs = 600_000L, teachMs = 30_000L
        )
        assertTrue(line, line.contains("9:30"))
        assertTrue(line, line.contains("بعيد 10:00"))
        assertTrue(line, line.contains("تعليم 0:30"))
    }

    @Test
    fun aRunWithNothingPlayedPrintsZeroAndNeverANegative() {
        val line = RunLine.of(
            at = at, now = at, done = 1, of = 1, ms = 0L, first = 1,
            awayMs = 90_000L
        )
        assertTrue(line, line.contains("—"))
        assertTrue(!line.contains("-0"))
    }
}
