package com.fishbot

import com.fishbot.ui.StepCount
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A card claims only the steps the bot can see.
 */
class StepCountTest {

    @Test
    fun aNumberThatIsTheWholeTruthStaysANumber() {
        assertEquals("5", StepCount.of(total = 5, seen = 5))
        assertEquals("0", StepCount.of(total = 0, seen = 0))
    }

    @Test
    fun aStepWithoutAPictureIsNotClaimed() {
        assertEquals("2 من 5", StepCount.of(total = 5, seen = 2))
        assertEquals("0 من 5", StepCount.of(total = 5, seen = 0))
    }

    @Test
    fun moreSeenThanStoredCannotHappenAndSaysTheTotal() {
        assertEquals("5", StepCount.of(total = 5, seen = 9))
    }
}
