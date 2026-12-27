package com.fishbot

import com.fishbot.capture.PressOutcome
import com.fishbot.capture.ScreenDiff
import com.fishbot.capture.pressOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a press did, in the three shapes the runner can act on.
 *
 * The runner already measured all of this on every matched frame - the change, where it was, how much of
 * the screen it covered - and wrote it to the ledger and acted on none of it. This is the rule that says
 * what those numbers mean, kept where the change measurement lives.
 */
class PressOutcomeTest {

    private val cells = 24 * 48

    private fun result(changed: Int) = ScreenDiff.Result(0, 0, changed, cells, "")

    @Test
    fun noChangeAtAllIsTheLaddersCase() {
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(0), changedInBox = false))
    }

    @Test
    fun aChangeInsideTheBoxLanded() {
        assertEquals(PressOutcome.LANDED, pressOutcome(result(40), changedInBox = true))
    }

    @Test
    fun aSmallChangeSomewhereElseDidNotLand() {
        // Twenty cells out of 1152 is a real change - a small panel, a badge, a line of text - and it is
        // not where the press was aimed.
        assertEquals(PressOutcome.ELSEWHERE, pressOutcome(result(20), changedInBox = false))
    }

    @Test
    fun aChangeAcrossTheScreenIsAPageOpening() {
        // Tapping a row opens a page, and a page opening changes everything. That is not a wrong press,
        // and stopping there would end a run on a page that did move.
        assertEquals(PressOutcome.LANDED, pressOutcome(result(cells / 2), changedInBox = false))
    }

    @Test
    fun noiseIsNotEvidenceOfAWrongPress() {
        // One or two cells is what this app already refuses to call a change at all. It belongs to the
        // ladder, which waits, and not to a rule that stops a run.
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(1), changedInBox = false))
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(2), changedInBox = false))
    }
}
