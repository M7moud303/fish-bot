package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.store.EventRows
import com.fishbot.ui.StepTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step's wait, said in the two numbers the row carries.
 *
 * The row keeps the taught timeout and, beside it, a number he set by hand; the runner honours the
 * hand-set one when it is usable. So the line has exactly two cases - his number, and the taught one -
 * and the bounds are the store's own, not a second copy that can drift from what the write accepts.
 */
class StepTimeTest {

    @Test
    fun aStepHeSetSaysSoAndShowsHisNumber() {
        val line = StepTime.line(overrideMs = 20_000L, taughtMs = 15_000L)
        assertTrue("the number in force is not on the line", line.contains("20"))
        assertTrue("the line does not say the number is his", line.contains("وقتك"))
        assertFalse("the line claims the taught number while his is in force", line.contains("المتعلم"))
    }

    @Test
    fun aStepHeDidNotTouchShowsTheTaughtNumber() {
        val line = StepTime.line(overrideMs = 0L, taughtMs = 15_000L)
        assertTrue("the taught number is not on the line", line.contains("15"))
        assertTrue("the line does not say the number was taught", line.contains("المتعلم"))
        assertFalse("the line claims his number when he set none", line.contains("وقتك"))
    }

    @Test
    fun aNumberTheRunWouldNotUseIsNotShownAsHis() {
        // A row carrying 90000 - a hand edit, an older build, a restored backup - is not a number the run waits by:
        // timeoutInForce refuses it and the loop uses the taught one. The page said «90 ثانية — ده وقتك» about a
        // step that waits fifteen, on the line he reads to decide whether the step is fine.
        val line = StepTime.line(overrideMs = 90_000L, taughtMs = 15_000L)
        assertTrue("the number in force is not on the line: " + line, line.contains("15"))
        assertTrue("the line does not say the number was taught: " + line, line.contains("المتعلم"))
        assertFalse("the line claims a number the run does not wait by: " + line, line.contains("وقتك"))
        // The taught number is clipped the way the run clips it, so a row holding 200 seconds does not print 200.
        val clipped = StepTime.line(overrideMs = 0L, taughtMs = 200_000L)
        assertTrue("the clipped number is not on the line: " + clipped, clipped.contains("120"))
        assertFalse("the row's own number is printed as if the run used it: " + clipped, clipped.contains("200"))
        // And a row with nothing taught is the run's floor, not a zero.
        assertTrue(StepTime.line(overrideMs = 0L, taughtMs = 0L).contains("1 ثانية"))
    }

    @Test
    fun aLearnedWaitIsTheNumberOnTheLine() {
        // «المتعلم» promises the learned number, and the run waits by WaitBudget.effective, which takes the learned
        // wait when it is longer than the taught one. The line read the store's number instead, so a step whose wait
        // grew from 12 to 18 printed 12 under that word while the run waited 18.
        val step = FlowStep(
            id = "s1", image = "steps/s1.png", action = StepAction.TAP, timeoutMs = 12_000L,
            fallback = StepFallback.RETRY, waitMs = 18_000L
        )
        val line = StepTime.line(step.timeoutOverrideMs, step.timeoutMs, step.waitMs)
        assertTrue(line, line.contains("18"))
        assertTrue(line, line.contains("المتعلم"))
        assertFalse("the taught number is on a line that promises the learned one: " + line, line.contains("12"))
        // And it is the number the run itself uses.
        assertEquals(com.fishbot.record.budgetOf(step), 18_000L)
        // His own number still wins over the learned one, as the run's rule says.
        val his = step.copy(timeoutOverrideMs = 20_000L)
        assertTrue(StepTime.line(his.timeoutOverrideMs, his.timeoutMs, his.waitMs).contains("20"))
        assertEquals(com.fishbot.record.budgetOf(his), 20_000L)
    }

    @Test
    fun theDialogMessageAsksTheSameQuestionAsTheTitle() {
        // A number the store never took: the title above names the taught one, so the message cannot call the stored
        // number his - that is three numbers in one box, which is what the dialog said before this.
        val refused = StepTime.message(90_000L)
        assertTrue("the refused number is not named: " + refused, refused.contains("90"))
        assertTrue("the message does not say it is out of range: " + refused, refused.contains("بره المدى"))
        assertFalse("the message calls it his: " + refused, refused.contains("ده وقتك"))
        // His own number, inside the window, is still his and still resettable.
        val mine = StepTime.message(20_000L)
        assertTrue(mine, mine.contains("ده وقتك"))
        assertTrue(mine, mine.contains("رجّعه للمتعلم"))
        // And with nothing stored it is the taught number he can replace.
        val taught = StepTime.message(0L)
        assertTrue(taught, taught.contains("المتعلم"))
        assertFalse(taught, taught.contains("ده وقتك"))
    }

    @Test
    fun aNumberHeTypedIsSecondsAndMillisecondsBoth() {
        assertEquals("twenty seconds", 20_000L, StepTime.parseSeconds("20"))
        assertEquals("and around a stray space", 20_000L, StepTime.parseSeconds(" 20 "))
        assertNull("letters are not a wait", StepTime.parseSeconds("abc"))
        assertNull("an empty field is not a wait", StepTime.parseSeconds(""))
        assertNull("zero is not a wait", StepTime.parseSeconds("0"))
        assertNull("a negative number is not a wait", StepTime.parseSeconds("-5"))
    }

    @Test
    fun theBoundsAreTheStoresOwn() {
        assertTrue(StepTime.inBounds(EventRows.MIN_TIMEOUT_MS))
        assertTrue(StepTime.inBounds(EventRows.MAX_TIMEOUT_MS))
        assertFalse("under the floor", StepTime.inBounds(EventRows.MIN_TIMEOUT_MS - 1L))
        assertFalse("over the ceiling", StepTime.inBounds(EventRows.MAX_TIMEOUT_MS + 1L))
        // A typed number just outside the bounds parses and is still refused: the dialog refuses it with
        // the bounds rather than clamping it, which is what the store does too.
        assertEquals(7_000L, StepTime.parseSeconds("7"))
        assertFalse(StepTime.inBounds(StepTime.parseSeconds("7")!!))
        assertEquals(61_000L, StepTime.parseSeconds("61"))
        assertFalse(StepTime.inBounds(StepTime.parseSeconds("61")!!))
    }

    @Test
    fun theBoundsSaidInWordsMatchTheNumbers() {
        val words = StepTime.boundsWords()
        assertTrue("the floor is not said", words.contains(StepTime.seconds(EventRows.MIN_TIMEOUT_MS)))
        assertTrue("the ceiling is not said", words.contains(StepTime.seconds(EventRows.MAX_TIMEOUT_MS)))
    }

    @Test
    fun aWaitUnderOneFrameIsNotRoundedAway() {
        // Frames arrive about two and a half times a second, so the first lock after a step starts has waited under
        // 400ms - the ordinary case. Rounded to whole seconds that reads «0 ثانية», and 900ms reads «1 ثانية»: the
        // row would erase the difference it exists to show.
        assertEquals("0.4", StepTime.waited(400L))
        assertEquals("0.9", StepTime.waited(900L))
        assertEquals("2.5", StepTime.waited(2_500L))
        // A budget still reads as whole seconds, which is what seconds() is for.
        assertEquals("12", StepTime.waited(12_000L))
        // And a negative cannot reach the row as a minus.
        assertEquals("0.0", StepTime.waited(-5L))
    }
}
