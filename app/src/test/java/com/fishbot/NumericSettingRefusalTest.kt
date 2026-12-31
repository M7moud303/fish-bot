package com.fishbot

import com.fishbot.store.BotConfigLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The number dialog is told which rule refused it, and the range is the store's own.
 *
 * Both refusals used to arrive as one sentence - «القيمة دي مش مقبولة» - so a value outside the range
 * and a value with a fraction in it read the same, and he retyped the same shape of number.
 */
class NumericSettingRefusalTest {

    @Test
    fun aNumberInsideTheRangeIsTaken() {
        assertNull(BotConfigLoader.numericRefusal("tapDurationMs", 40.0))
        assertNull(BotConfigLoader.numericRefusal("matchThreshold", 0.5))
    }

    @Test
    fun aNumberOutsideTheRangeSaysSo() {
        assertEquals(
            BotConfigLoader.NumberRefusal.OUT_OF_RANGE,
            BotConfigLoader.numericRefusal("tapDurationMs", 0.0)
        )
        assertEquals(
            BotConfigLoader.NumberRefusal.OUT_OF_RANGE,
            BotConfigLoader.numericRefusal("tapDurationMs", 5001.0)
        )
    }

    @Test
    fun aFractionInADurationSaysItIsNotAWholeNumber() {
        assertEquals(
            BotConfigLoader.NumberRefusal.NOT_WHOLE,
            BotConfigLoader.numericRefusal("tapDurationMs", 40.5)
        )
        // The threshold is the one number that is not a count of milliseconds, so a fraction is its
        // own kind of value and not a refusal.
        assertNull(BotConfigLoader.numericRefusal("matchThreshold", 0.25))
    }

    @Test
    fun theRangeTheDialogSaysIsTheStoresOwn() {
        val range = BotConfigLoader.rangeOf("tapDurationMs")
        assertEquals(1.0, range!!.start, 0.0)
        assertEquals(5000.0, range.endInclusive, 0.0)
    }
}
