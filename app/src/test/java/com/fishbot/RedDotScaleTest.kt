package com.fishbot

import com.fishbot.capture.RedDot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dot's box is the frame's, not the phone's.
 *
 * Every number in RedDot was measured on a 1080-wide frame, and the box and the count are derived from
 * whatever width the frame actually has. A box hard-coded to the size his phone captures at would read
 * the wrong pixels on any other phone, and would read them silently - a dot that is not seen is a row
 * he is told nothing about.
 */
class RedDotScaleTest {

    @Test
    fun theBoxFollowsTheFramesWidth() {
        assertEquals("the width it was measured at", 35, RedDot.boxSide(RedDot.REF_WIDTH))
        // His phone's capture is half the screen - 1200 wide - and the box there is half of 35.
        assertEquals("half the width, half the box", 17, RedDot.boxSide(1200))
        assertEquals("twice the width, twice the box", 70, RedDot.boxSide(4800))
        // A frame narrower than anything measured still gets a box: a few pixels is a reading, a
        // zero-sized box is not.
        assertTrue(RedDot.boxSide(40) >= 4)
    }

    @Test
    fun theCountIsAreaSoItScalesTwice() {
        // The count is pixels in a square box: a frame half as wide holds a quarter as many of them.
        assertEquals(300..700, RedDot.countRange(RedDot.REF_WIDTH))
        assertEquals(75..175, RedDot.countRange(1200))
        assertEquals(1200..2800, RedDot.countRange(4800))
        // A frame with no width is not a frame with no dot: the numbers fall back to the measured ones
        // rather than collapsing to an empty range.
        assertEquals(300..700, RedDot.countRange(0))
    }
}
