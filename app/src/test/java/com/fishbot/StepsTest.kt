package com.fishbot

import com.fishbot.ui.Steps
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Arabic counts a dual and changes its plural at eleven, and every sentence that counts steps reads
 * its words from here.
 */
class StepsTest {

    @Test
    fun oneStepIsItsOwnWord() {
        assertEquals("خطوة واحدة", Steps.of(1))
    }

    @Test
    fun twoStepsAreADual() {
        assertEquals("خطوتين", Steps.of(2))
    }

    @Test
    fun threeToTenTakeThePlural() {
        assertEquals("3 خطوات", Steps.of(3))
        assertEquals("10 خطوات", Steps.of(10))
    }

    @Test
    fun elevenAndUpGoBackToTheSingularForm() {
        assertEquals("11 خطوة", Steps.of(11))
        assertEquals("20 خطوة", Steps.of(20))
    }

    @Test
    fun zeroIsNotOne() {
        // Nothing counts as none, and it must not borrow the singular's word.
        assertEquals("0 خطوة", Steps.of(0))
    }
}
