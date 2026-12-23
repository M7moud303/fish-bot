package com.fishbot

import com.fishbot.ui.SwipeBetween
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One mapping, on every page: a rightward drag goes deeper (home pulls settings in from the left,
 * with the finger) and a leftward drag comes back. Asserted at the one place that decides it.
 */
class NavigationDirectionTest {

    @Test
    fun rightIsDeeper() {
        assertEquals(SwipeBetween.Direction.DEEPER, SwipeBetween.direction(120f))
    }

    @Test
    fun leftIsBack() {
        assertEquals(SwipeBetween.Direction.BACK, SwipeBetween.direction(-120f))
    }

    @Test
    fun theSignDecidesTheDirection() {
        assertEquals(SwipeBetween.Direction.BACK, SwipeBetween.direction(-0.5f))
        assertEquals(SwipeBetween.Direction.DEEPER, SwipeBetween.direction(0.5f))
    }
}
