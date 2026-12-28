package com.fishbot

import com.fishbot.record.CropMap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A rectangle of the screen mapped into the crop's own pixels, one factor per axis.
 *
 * The frame is 528x1200 for a 1080x2400 screen: 2.0455 across, 2.0 down. One factor for both put the
 * bottom of the bubble about 26 pixels higher than it is, which left that strip of the bubble inside
 * the picture and the mask - at the bottom of the screen, where the game's own buttons are.
 */
class CropMapTest {

    private val scaleX = 1080f / 528f
    private val scaleY = 2400f / 1200f

    @Test
    fun theBubbleLandsWhereItIsOnBothAxes() {
        // A bubble 200x200 at the bottom-right corner of the screen, crop origin at the frame's origin.
        val r = CropMap.rectInCrop(880, 2200, 1080, 2400, 0, 0, scaleX, scaleY)
        assertArrayEquals(intArrayOf(430, 1100, 528, 1200), r)
    }

    @Test
    fun oneFactorWouldHaveLeftTheBottomOfTheBubbleInThePicture() {
        val perAxis = CropMap.rectInCrop(880, 2200, 1080, 2400, 0, 0, scaleX, scaleY)
        val oneFactor = CropMap.rectInCrop(880, 2200, 1080, 2400, 0, 0, scaleX, scaleX)
        // With one factor the bottom sits ~26 crop pixels above the real one, and those pixels are
        // bubble that the picture would have kept.
        assertTrue("one factor stops short: ${oneFactor[3]} vs ${perAxis[3]}", perAxis[3] - oneFactor[3] >= 25)
    }

    @Test
    fun theCropOriginIsSubtracted() {
        val r = CropMap.rectInCrop(100, 200, 300, 400, 40, 60, 2f, 2f)
        assertArrayEquals(intArrayOf(10, 40, 110, 140), r)
    }

    @Test
    fun theEdgeGrowsTheRectangleOnEverySide() {
        val r = CropMap.rectInCrop(100, 200, 300, 400, 0, 0, 2f, 2f, edge = 2)
        assertArrayEquals(intArrayOf(48, 98, 152, 202), r)
    }

    @Test
    fun noVerticalFactorMeansTheSameOne() {
        val r = CropMap.rectInCrop(100, 200, 300, 400, 0, 0, 2f, 0f)
        assertArrayEquals(intArrayOf(50, 100, 150, 200), r)
    }
}
