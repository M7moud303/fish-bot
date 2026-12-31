package com.fishbot

import com.fishbot.capture.PressOutcome
import com.fishbot.capture.ScreenDiff
import com.fishbot.capture.pressOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    /** The tapped control's own box: how many of its cells changed, out of how many it covers. */
    private fun box(changed: Int, of: Int = 60) = ScreenDiff.BoxChange(changed, of)

    @Test
    fun noChangeAtAllIsTheLaddersCase() {
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(0), box(0)))
    }

    @Test
    fun aChangeInsideTheBoxLanded() {
        assertEquals(PressOutcome.LANDED, pressOutcome(result(40), box(40)))
    }

    @Test
    fun aSmallChangeSomewhereElseDidNotLand() {
        // Twenty cells out of 1152 is a real change - a small panel, a badge, a line of text - and it is
        // not where the press was aimed.
        assertEquals(PressOutcome.ELSEWHERE, pressOutcome(result(20), box(0)))
    }

    @Test
    fun aChangeAcrossTheScreenIsAPageOpening() {
        // Tapping a row opens a page, and a page opening changes everything. That is not a wrong press,
        // and stopping there would end a run on a page that did move.
        assertEquals(PressOutcome.LANDED, pressOutcome(result(cells / 2), box(0)))
    }

    @Test
    fun noiseIsNotEvidenceOfAWrongPress() {
        // One or two cells is what this app already refuses to call a change at all. It belongs to the
        // ladder, which waits, and not to a rule that stops a run.
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(1), box(0)))
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(2), box(0)))
    }

    @Test
    fun oneCellInTheBoxIsNotALanding() {
        // The defect: a game that animates inside its controls changed one sample point inside the box, that was
        // enough for LANDED, the step advanced, and the run failed one step later - the shape he describes as the
        // bot skipping a step and moving on. A pressed control lights across its face; a flicker does not.
        assertNotEquals(PressOutcome.LANDED, pressOutcome(result(40), box(1)))
        assertEquals(PressOutcome.ELSEWHERE, pressOutcome(result(40), box(1)))
    }

    @Test
    fun aFlickerInTheBoxOnAStillScreenWaits() {
        // One cell inside the box and almost nothing anywhere else is under the floor this file already uses for
        // "a change at all": the ladder owns it, and it waits rather than advancing on a flicker.
        assertEquals(PressOutcome.NOTHING, pressOutcome(result(1), box(1)))
    }

    @Test
    fun aOneCellControlLandsOnItsOneCell() {
        // The small controls: a small icon, an «X», a small «تم» keeps its padded box - the step's picture plus 8 on
        // each side - inside a single 45x50 cell. A floor of two could never be met there, so a press that landed and
        // changed its one cell fell through to the whole-screen share and was judged ELSEWHERE: the step was retried
        // or benched although it had worked.
        assertEquals(PressOutcome.LANDED, pressOutcome(result(1), box(1, of = 1)))
        assertEquals(PressOutcome.LANDED, pressOutcome(result(40), box(1, of = 1)))
        // A box that covers no cell at all is still no evidence: there is nothing to have changed in it.
        assertNotEquals(PressOutcome.LANDED, pressOutcome(result(40), box(0, of = 0)))
    }

    @Test
    fun aBiggerBoxStillNeedsTwoCells() {
        // The cap is the box's own size, not a licence to land on a flicker: a two-cell box that changed one cell is
        // the case the two-cell floor was written for.
        assertEquals(PressOutcome.ELSEWHERE, pressOutcome(result(40), box(1, of = 2)))
        assertEquals(PressOutcome.LANDED, pressOutcome(result(40), box(2, of = 2)))
        // And the floor a box of any size gets is the constant, capped by the box.
        assertEquals(0, com.fishbot.capture.pressFloorFor(0))
        assertEquals(1, com.fishbot.capture.pressFloorFor(1))
        assertEquals(2, com.fishbot.capture.pressFloorFor(2))
        assertEquals(2, com.fishbot.capture.pressFloorFor(60))
    }

    @Test
    fun aWholeFaceChangingIsStillALanding() {
        // The other half: a control that lights up over its face is a landing, and half its cells is well over the
        // share the rule asks for.
        assertEquals(PressOutcome.LANDED, pressOutcome(result(60), box(30)))
    }

    @Test
    fun theBoxIsAskedForACountOfItsOwnCellsNotAShare() {
        // This pinned a share of the box - two cells of 600 landed, two of the whole grid did not - and that share was
        // never in force: the whole-screen fraction it borrowed makes the number 2 for every control under about a
        // thousand of the frame's cells, so it decided nothing and described a rule the code did not have. The rule is
        // a count: two of the control's own cells is a landing whatever the control's size, and one is a flicker.
        assertEquals(PressOutcome.LANDED, pressOutcome(result(20), box(2, of = 600)))
        assertEquals(PressOutcome.LANDED, pressOutcome(result(20), box(2, of = cells)))
        assertEquals(PressOutcome.ELSEWHERE, pressOutcome(result(20), box(1, of = cells)))
    }
}
