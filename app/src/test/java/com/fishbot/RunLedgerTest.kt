package com.fishbot

import com.fishbot.record.Match
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line the ledger writes for one attempt.
 *
 * Nothing decides anything from it, so what matters is that it is one line, that it carries the
 * numbers that cannot be recovered later, and that a name he typed cannot break the format.
 */
class RunLedgerTest {

    private fun match(score: Double, second: Double, size: Float = 0.5f) =
        Match(x = 12, y = 34, width = 20, height = 10, score = score, runnerUp = second, templateScale = size)

    @Test
    fun oneAttemptIsOneLineWithTheNumbersThatCannotBeRecoveredLater() {
        val line = RunLedger.line(1L, "حدث الصيد", "step-2", 1, match(0.93, 0.41), 0.86, 420L, "found")
        assertTrue(line.contains("score=0.930"))
        assertTrue(line.contains("second=0.410"))
        assertTrue(line.contains("ratio=2.268"))
        assertTrue(line.contains("size=0.500"))
        assertTrue(line.contains("threshold=0.860"))
        assertTrue(line.contains("waited=420"))
        assertTrue(line.contains("outcome=found"))
        assertEquals(1, line.lines().size)
    }

    @Test
    fun aMissStillWritesALine() {
        val line = RunLedger.line(2L, "حدث", "step-1", 3, null, 0.86, 15000L, "timeout")
        assertTrue(line.contains("score=-"))
        assertTrue(line.contains("second=-"))
        assertTrue(line.contains("attempt=3"))
        assertTrue(line.contains("outcome=timeout"))
    }

    @Test
    fun aNameWithANewlineInItIsStillOneLine() {
        val line = RunLedger.line(3L, "اسم\nغريب", "step-1", 1, match(0.9, 0.2), 0.86, 10L, "found")
        assertEquals(1, line.lines().size)
    }
}
