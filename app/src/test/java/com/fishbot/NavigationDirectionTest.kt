package com.fishbot

import com.fishbot.ui.SwipeBetween
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * His mapping, asserted at the one place that decides it: a leftward drag goes deeper (home opens
 * settings) and a rightward drag comes back (settings returns home). The page tests cannot observe
 * a window, so the sign is pinned here instead of being described.
 */
class NavigationDirectionTest {

    @Test
    fun leftIsDeeper() {
        assertEquals(SwipeBetween.Direction.DEEPER, SwipeBetween.direction(-120f))
    }

    @Test
    fun rightIsBack() {
        assertEquals(SwipeBetween.Direction.BACK, SwipeBetween.direction(120f))
    }

    @Test
    fun theThresholdIsNotASecondMapping() {
        // Just past zero is still rightward: the sign decides, the distance only decides when it fires.
        assertEquals(SwipeBetween.Direction.BACK, SwipeBetween.direction(0.5f))
        assertEquals(SwipeBetween.Direction.DEEPER, SwipeBetween.direction(-0.5f))
    }
}
