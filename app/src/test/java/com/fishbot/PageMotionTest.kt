package com.fishbot

import com.fishbot.ui.PageMotion
import org.junit.Assert.assertEquals
import org.junit.Test

/** One progress value drives the whole motion, so the drag and the animation cannot disagree. */
class PageMotionTest {

    private val width = 1080f

    @Test
    fun atRestTheNewPageIsAFullWidthAwayAndNothingIsScaledOrDimmed() {
        assertEquals(width, PageMotion.incomingTranslation(0f, width), 0.01f)
        assertEquals(1f, PageMotion.behindScale(0f), 0.001f)
        assertEquals(0f, PageMotion.scrimAlpha(0f), 0.001f)
    }

    @Test
    fun arrivedTheNewPageIsInPlaceAndTheOneBehindHasGivenGround() {
        assertEquals(0f, PageMotion.incomingTranslation(1f, width), 0.01f)
        assertEquals(-width * PageMotion.BEHIND_TRAVEL, PageMotion.behindTranslation(1f, width), 0.01f)
        assertEquals(1f - PageMotion.BEHIND_SCALE, PageMotion.behindScale(1f), 0.001f)
        assertEquals(PageMotion.SCRIM_ALPHA, PageMotion.scrimAlpha(1f), 0.001f)
    }

    @Test
    fun halfWayIsHalfOfEverything() {
        assertEquals(width * 0.5f, PageMotion.incomingTranslation(0.5f, width), 0.01f)
        assertEquals(PageMotion.SCRIM_ALPHA * 0.5f, PageMotion.scrimAlpha(0.5f), 0.001f)
    }

    @Test
    fun theLeadingCornerIsRoundWhileTravellingAndSquareAtRest() {
        assertEquals(0f, PageMotion.leadingRadius(1f, 3f), 0.01f)
        assertEquals(PageMotion.LEADING_RADIUS_DP * 3f, PageMotion.leadingRadius(0f, 3f), 0.01f)
    }

    @Test
    fun progressIsClampedSoADragPastTheEndCannotOvershoot() {
        // Past 1 the page cannot travel further than in place; below 0 it cannot travel further
        // than a full width away. Both ends stop at the same place they start from.
        assertEquals(0f, PageMotion.incomingTranslation(1.7f, width), 0.01f)
        assertEquals(width, PageMotion.incomingTranslation(-0.4f, width), 0.01f)
        assertEquals(0f, PageMotion.scrimAlpha(-0.4f), 0.001f)
        assertEquals(PageMotion.SCRIM_ALPHA, PageMotion.scrimAlpha(1.7f), 0.001f)
    }
}
