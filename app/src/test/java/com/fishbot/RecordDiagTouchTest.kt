package com.fishbot

import com.fishbot.capture.RecordDiag
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The touch count on the page is one session's, not the whole day's.
 *
 * The line reads «لمسات: N • اتسجل منها: M», and he opens it to answer one question: did my presses
 * reach the app during that teach? A count that kept rising while he tapped around the app afterwards
 * made every teach look as though it had dropped the presses he made after it - and the number it was
 * added to explain, the presses that arrived before the recorder armed, was thrown away by a reset at
 * arm time, which is the one moment it had to survive.
 */
class RecordDiagTouchTest {

    @Test
    fun aTouchOutsideASessionIsNotCounted() {
        RecordDiag.reset()
        for (i in 0 until 3) RecordDiag.onTouch(false)
        assertEquals("his finger on this app is not a touch the teach lost", 0, RecordDiag.touchesSeen)
    }

    @Test
    fun aTouchWhileASessionIsAimedIsCounted() {
        RecordDiag.reset()
        RecordDiag.onTouch(true)
        RecordDiag.onTouch(true)
        assertEquals("the presses that take him into the game are this session's", 2, RecordDiag.touchesSeen)
        assertEquals("and none of them was recorded yet", 0, RecordDiag.touchStarts)
    }

    @Test
    fun theSessionEndsAndTheCountStops() {
        RecordDiag.reset()
        RecordDiag.onTouch(true)
        RecordDiag.touchStarts++
        RecordDiag.onTouch(true)
        for (i in 0 until 5) RecordDiag.onTouch(false)
        assertEquals("two touches reached the session", 2, RecordDiag.touchesSeen)
        assertEquals("one of them was recorded", 1, RecordDiag.touchStarts)
        RecordDiag.reset()
        assertEquals("a new session starts from zero", 0, RecordDiag.touchesSeen)
    }
}
