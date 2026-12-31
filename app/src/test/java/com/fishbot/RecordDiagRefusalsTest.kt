package com.fishbot

import com.fishbot.capture.RecordDiag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a teach's refusals say when he sends the log.
 *
 * `lastRefusal` is one field, so a session with four refused presses for three reasons printed one of them - and the
 * counters above it said presses were lost without saying why. Six sites refuse for six reasons, and each one is a
 * different thing to fix: a press outside the game, a press on our own panel, the bot's own press during a run, a
 * screen that did not change, a diff that failed.
 */
class RecordDiagRefusalsTest {

    private val outside = "دوسة بره اللعبة — مش هتتسجل كخطوة"
    private val panel = "دوسة على البانل — مش هتتسجل كخطوة"

    @Test
    fun everyReasonIsCountedInTheOrderItHappened() {
        RecordDiag.reset()
        RecordDiag.refusal(outside)
        RecordDiag.refusal(panel)
        RecordDiag.refusal(outside)

        assertEquals("refusals: 2×$outside · 1×$panel", RecordDiag.refusalsLine())
        // And the live line still has the last one, which is its own question.
        assertEquals(outside, RecordDiag.lastRefusal)
    }

    @Test
    fun theCountsAddUpToTheRefusedPresses() {
        RecordDiag.reset()
        RecordDiag.refusal(outside)
        RecordDiag.refusal(outside)
        RecordDiag.refusal("diff failed")

        val body = RecordDiag.refusalsLine().removePrefix("refusals: ")
        val total = body.split(" · ").sumOf { part ->
            part.substringBefore("×").toIntOrNull() ?: 0
        }
        assertEquals("three refusals were counted", 3, total)
    }

    @Test
    fun theSummaryCarriesThemBesideTheLastOne() {
        RecordDiag.reset()
        RecordDiag.refusal(outside)
        RecordDiag.refusal(panel)

        val summary = RecordDiag.summary()
        assertTrue("the last refusal is still there", summary.contains("last refusal: $panel"))
        assertTrue("and every reason with its count", summary.contains("refusals: 1×$outside · 1×$panel"))
    }

    @Test
    fun aSessionWithNoRefusalsSaysNothing() {
        RecordDiag.reset()
        assertEquals("", RecordDiag.refusalsLine())
        assertFalse(RecordDiag.summary().contains("refusals:"))
        // A blank reason is not a refusal: a caller with nothing to say leaves both alone.
        RecordDiag.refusal("")
        assertEquals("", RecordDiag.refusalsLine())
        assertEquals("", RecordDiag.lastRefusal)
    }

    @Test
    fun aResetStartsTheSessionOver() {
        RecordDiag.reset()
        RecordDiag.refusal(outside)
        RecordDiag.reset()

        assertEquals("", RecordDiag.refusalsLine())
        assertEquals("", RecordDiag.lastRefusal)
    }
}
