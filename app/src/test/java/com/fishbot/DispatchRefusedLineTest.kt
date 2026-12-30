package com.fishbot

import com.fishbot.capture.dispatchRefusedLine
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one press that used to leave no record of its own: the gesture Android refused to take.
 *
 * `dispatchGesture` answers false when it will not take the gesture - the service not connected,
 * another gesture still in flight - and no callback follows. The "gesture:" line is written before the
 * call, so the log read as a press that left, and the run's stop said only that the tap was refused.
 * The line is pure, so its two facts can be asserted without a service or a phone.
 */
class DispatchRefusedLineTest {

    @Test
    fun itNamesThePointThePressWasAimedAt() {
        val line = dispatchRefusedLine(412, 2331)
        assertTrue("the point has to be in the line: $line", line.contains("(412,2331)"))
    }

    @Test
    fun itSaysThatNoOutcomeWillFollow() {
        val line = dispatchRefusedLine(1, 2)
        assertTrue("the missing outcome is the fact: $line", line.contains("no callback will come"))
    }
}
