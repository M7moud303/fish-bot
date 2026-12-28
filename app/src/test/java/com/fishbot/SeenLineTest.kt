package com.fishbot

import com.fishbot.ui.SeenLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A row that has not been seen for days says so; a row the app has never seen says nothing.
 */
class SeenLineTest {

    @Test
    fun aRowUnseenForAWhileSaysHowLong() {
        assertEquals("مش ظاهر من 5 أيام", SeenLine.of(5))
        assertEquals("مش ظاهر من 3 أيام", SeenLine.of(3))
    }

    @Test
    fun aRotationIsNotARetirement() {
        // A daily rotation can miss a member for two days running, and a line that fast teaches him to
        // ignore it.
        assertEquals("", SeenLine.of(0))
        assertEquals("", SeenLine.of(2))
    }

    @Test
    fun aRowNeverSeenSaysNothing() {
        // The app does not know, and silence is the honest answer to a question it cannot answer.
        assertEquals("", SeenLine.of(null))
    }

    @Test
    fun elevenDaysGoBackToTheSingularForm() {
        assertEquals("مش ظاهر من 12 يوم", SeenLine.of(12))
    }
}
