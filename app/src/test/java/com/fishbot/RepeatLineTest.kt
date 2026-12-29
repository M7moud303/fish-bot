package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.ui.repeatLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The step card's «دوسة مكررة» line, on its three states.
 *
 * The defect this pins: nothing ever wrote `repeatChosen`, so the middle state - the recorder saw a
 * double press and he has not confirmed it - had no way to be seen or answered, and the run played a
 * single press for a step he really double-tapped. These are the real strings, so a change to any of
 * them has to be deliberate.
 */
class RepeatLineTest {

    private fun step(repeat: Boolean, chosen: Boolean) = FlowStep(
        id = "s1",
        image = null,
        action = StepAction.TAP,
        timeoutMs = 15000L,
        fallback = StepFallback.RETRY,
        repeat = repeat,
        repeatChosen = chosen
    )

    @Test
    fun aConfirmedRepeatSaysItIsHisChoice() {
        assertEquals("البوت بيدوس مرتين — اختيارك", repeatLine(step(repeat = true, chosen = true)))
    }

    @Test
    fun anUnconfirmedDoublePressSaysWhatTheRecorderSaw() {
        assertEquals(
            "البوت بيدوس مرة واحدة — التسجيل شاف دوسة مكررة",
            repeatLine(step(repeat = true, chosen = false))
        )
    }

    @Test
    fun aSinglePressSaysNothingAboutAChoice() {
        assertEquals("البوت بيدوس مرة واحدة", repeatLine(step(repeat = false, chosen = false)))
    }
}
