package com.fishbot

import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The stored-picture floor, at the three capture widths his phone has produced.
 *
 * The number is a length at the working width scaled to the capture, and the arithmetic has to round
 * up: a floor that rounds down stores a picture one pixel under the size the reader scores at.
 */
class PictureFloorTest {

    @Test
    fun theFloorAtTheThreeCaptureWidths() {
        assertEquals("a 540 capture", 72, TemplateMatcher.minPicturePx(540))
        assertEquals("a 720 capture", 96, TemplateMatcher.minPicturePx(720))
        assertEquals("a 640 capture rounds up, not down", 86, TemplateMatcher.minPicturePx(640))
    }

    @Test
    fun theFloorRoundsUpRatherThanDown() {
        // 24 * 181 / 180 is 24.13: a floor that truncates says 24 and stores a picture the reader
        // then scores below its own limit.
        assertEquals(25, TemplateMatcher.minPicturePx(181))
        // And an exact multiple stays exact, so the common widths do not drift by one.
        assertEquals(24, TemplateMatcher.minPicturePx(180))
        assertEquals(48, TemplateMatcher.minPicturePx(360))
    }

    @Test
    fun aWidthThatIsNotAWidthAsksForNothing() {
        // Called with 0 before the first frame, this must not ask the teaching side for a one-pixel
        // picture - a floor of 0 would let everything through.
        assertEquals(0, TemplateMatcher.minPicturePx(0))
        assertEquals(0, TemplateMatcher.minPicturePx(-1))
    }
}
