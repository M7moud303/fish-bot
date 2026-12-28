package com.fishbot

import com.fishbot.record.EventRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one rectangle a step's picture is cut from.
 *
 * The picture and the mask that belongs to it are two callers of this, and they were two copies of
 * the same arithmetic. A mask a few pixels off its picture is silent: the matcher would leave out
 * the wrong pixels, keep the ones that move, and every step taught on a button with a count would
 * look like a bad teach.
 */
class EventCropTest {

    @Test
    fun aPressInTheMiddleIsCentred() {
        val box = EventRecorder.cropBox(frameW = 640, frameH = 288, cx = 320f, cy = 144f, scale = 1f)
        assertNotNull(box)
        val b = box!!
        // A 220 pixel window on the screen, in a frame that is the screen at this scale: 62 cells
        // of this frame's 3.556 pixels, which is 221 pixels - the nearest whole number of cells.
        assertEquals(221, b[2])
        assertEquals(221, b[3])
        assertEquals(209, b[0])
        assertEquals(33, b[1])
    }

    @Test
    fun aPressAtTheEdgeIsClampedInsideTheFrame() {
        // The window is not slid back into the frame, it is cut short by the edge: a press in the
        // corner gets a smaller picture, which is what the recorder has always done and what the
        // proof on that picture expects.
        val box = EventRecorder.cropBox(frameW = 640, frameH = 288, cx = 635f, cy = 280f, scale = 1f)!!
        assertTrue("left ${box[0]} + width ${box[2]} must fit 640", box[0] + box[2] <= 640)
        assertTrue("top ${box[1]} + height ${box[3]} must fit 288", box[1] + box[3] <= 288)
        assertEquals(524, box[0])
        assertEquals(116, box[2])
        assertEquals(169, box[1])
        assertEquals(119, box[3])
    }

    @Test
    fun theFrameScaleShrinksTheWindowWithTheFrame() {
        // The recorder keeps frames at a third of the screen, so a 220 pixel window is a third of
        // that in the frame. This is the whole reason the scale is a parameter.
        val box = EventRecorder.cropBox(frameW = 640, frameH = 288, cx = 320f, cy = 144f, scale = 3f)!!
        assertEquals(75, box[2])
        assertEquals(75, box[3])
        assertEquals(282, box[0])
    }

    @Test
    fun aScreenTapIsDividedBeforeTheWindowIsCut() {
        // The tap comes off the touchscreen in screen pixels; the frame is the screen divided by
        // the capture scale. A tap at screen x=900 on a 3x screen is frame x=300, and the window is
        // the same one cropBox gives for that frame coordinate - not a one-pixel sliver.
        val box = EventRecorder.screenTapBox(
            frameW = 360, frameH = 640, screenX = 900f, screenY = 600f, scale = 3f
        )!!
        val same = EventRecorder.cropBox(frameW = 360, frameH = 640, cx = 300f, cy = 200f, scale = 3f)!!
        assertArrayEquals(same, box)
        assertEquals(74, box[2])
        assertEquals(263, box[0])
        assertTrue("a screen tap at x=900 cut a ${box[2]} pixel window", box[2] >= 60)
    }

    @Test
    fun aScreenTapFedStraightToCropBoxIsTheBugThisFixes() {
        // What the recorder used to do: the raw screen coordinate handed to cropBox. On a 3x screen
        // it lands past the end of the frame, clamps to the last column and the window is one pixel
        // wide - which cropBox refuses. The anchor then came back zero with no mask, and every step
        // taught on the phone was marked fragile.
        assertNull(EventRecorder.cropBox(frameW = 360, frameH = 640, cx = 900f, cy = 600f, scale = 3f))
    }

    @Test
    fun aFrameTooSmallToHoldAWindowGivesNothing() {
        assertNull(EventRecorder.cropBox(frameW = 10, frameH = 10, cx = 5f, cy = 5f, scale = 1f))
    }

    @Test
    fun aZeroScaleIsTreatedAsOneRatherThanDividingByZero() {
        val box = EventRecorder.cropBox(frameW = 640, frameH = 288, cx = 320f, cy = 144f, scale = 0f)
        assertNotNull(box)
        assertEquals(221, box!![2])
    }
}
