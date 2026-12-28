package com.fishbot

import com.fishbot.record.StopWhy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line a stopped farm shows him names what the loop saw, not what it guessed.
 *
 * ATTEMPTS_GONE fires when the entry picture is not on the screen, which on this game is a purchase
 * sheet, a reward page or a level-up as often as it is a used-up event. It said «المحاولات خلصت» -
 * a cause nothing in the loop ever observed - and sent him to wait for attempts that were not coming.
 */
class StopWhySaysWhatItSawTest {

    @Test
    fun theMissingPictureStopSaysThePictureIsMissing() {
        val line = StopWhy.ATTEMPTS_GONE.line()
        assertTrue("it says what it saw: $line", line.contains("مفيش صورة الدخول"))
        assertFalse("it does not claim the attempts are gone: $line", line.contains("المحاولات خلصت"))
        assertTrue("and it leaves the cause to him: $line", line.contains("بص على الشاشة"))
    }
}
