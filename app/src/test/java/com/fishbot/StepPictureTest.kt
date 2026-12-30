package com.fishbot

import com.fishbot.record.StepPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether a step's picture holds one of our own windows.
 *
 * The bubble is drawn over the game and the capture is of the screen, so a bubble parked beside the press
 * sits inside the picture cut around it. A run moves the bubble away before it looks, so a picture holding
 * our disc can never match - and the page called such a step taught.
 */
class StepPictureTest {

    /** A 220px picture with its origin at the top left, the way CropMap hands one over. */
    private val crop = 220

    @Test
    fun aBubbleInsideThePictureRefusesIt() {
        val bubble = intArrayOf(150, 20, 210, 80)
        assertEquals(
            StepPicture.OWN_BUBBLE,
            StepPicture.ownControlsIn(crop, crop, bubble, null)
        )
    }

    @Test
    fun halfABubbleAtTheEdgeStillRefusesIt() {
        // The matcher looks for the whole template, so a template holding part of our disc is still a
        // template of our disc.
        val bubble = intArrayOf(-40, 100, 30, 170)
        assertEquals(
            StepPicture.OWN_BUBBLE,
            StepPicture.ownControlsIn(crop, crop, bubble, null)
        )
    }

    @Test
    fun aBubbleBesideThePictureKeepsIt() {
        // The window is right of the picture: nothing of ours is in it.
        val bubble = intArrayOf(240, 20, 300, 80)
        assertNull(StepPicture.ownControlsIn(crop, crop, bubble, null))
    }

    @Test
    fun aBubbleTouchingTheEdgeFromOutsideIsNotInside() {
        // rectInCrop hands over the window's own rectangle, not a grown one, so a bubble whose left edge
        // lands exactly on the picture's right edge shares no pixel with it.
        val bubble = intArrayOf(220, 20, 280, 80)
        assertFalse(StepPicture.overlaps(crop, crop, bubble))
    }

    @Test
    fun thePanelIsNamedOnItsOwn() {
        // Two different windows, moved out of the way two different ways, so the step says which one.
        val panel = intArrayOf(10, 10, 200, 200)
        assertEquals(
            StepPicture.OWN_PANEL,
            StepPicture.ownControlsIn(crop, crop, null, panel)
        )
    }

    @Test
    fun theBubbleIsSaidBeforeThePanelWhenBothAreThere() {
        val bubble = intArrayOf(0, 0, 60, 60)
        val panel = intArrayOf(10, 10, 200, 200)
        assertEquals(
            StepPicture.OWN_BUBBLE,
            StepPicture.ownControlsIn(crop, crop, bubble, panel)
        )
    }

    @Test
    fun noWindowAtAllIsNotARefusal() {
        // Null is "no such window", never "unknown": refusing on a guess costs him a step he taught.
        assertNull(StepPicture.ownControlsIn(crop, crop, null, null))
    }

    @Test
    fun aPictureWithNoAreaRefusesNothing() {
        val bubble = intArrayOf(0, 0, 10, 10)
        assertFalse(StepPicture.overlaps(0, 0, bubble))
        assertNull(StepPicture.ownControlsIn(0, 0, bubble, null))
    }

    @Test
    fun aWindowEntirelyAboveThePictureIsNotInsideIt() {
        val bubble = intArrayOf(20, -80, 80, -10)
        assertFalse(StepPicture.overlaps(crop, crop, bubble))
        assertTrue(StepPicture.overlaps(crop, crop, intArrayOf(20, -80, 80, 10)))
    }
}
