package com.fishbot

import com.fishbot.record.EventRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the press falls inside the picture the step carries.
 *
 * The picture is cut around the press, but the anchor then keeps only the part of it that held still,
 * and that box can sit anywhere inside the crop. Two origins are therefore involved, and getting
 * either wrong aims every press a little off with nothing failing: the runner presses the centre of
 * whatever it matches, which is up to about 110 screen pixels from his finger.
 *
 * Both functions are plain arithmetic on purpose, so the sign and the origin can be checked without a
 * Bitmap, a frame or a Context.
 */
class PressFractionTest {

    @Test
    fun `a press in the middle of the whole crop is a half`() {
        assertEquals(0.5f, EventRecorder.pressFraction(110f, 0, 220), 0.0001f)
        assertEquals(0.5f, EventRecorder.pressFraction(600f, 0, 1200), 0.0001f)
    }

    @Test
    fun `the kept box's origin moves the press inside the picture`() {
        // The crop is 220 wide and the anchor kept the box starting at 60, 100 wide: a press at 110
        // in the crop is 50 into that box, so half of it - not half of the crop.
        assertEquals(0.5f, EventRecorder.pressFraction(110f, 60, 100), 0.0001f)
        // And a press at the box's own left edge is zero, not 0.27.
        assertEquals(0f, EventRecorder.pressFraction(60f, 60, 100), 0.0001f)
    }

    @Test
    fun `a press outside the kept box is reported as it is, not rounded`() {
        // He pressed a control that moved and the anchor kept the background beside it. That is a
        // bad teach and the number should say so; clamping it to 0 or 1 would hide it.
        val f = EventRecorder.pressFraction(20f, 100, 100)
        assertTrue("a press left of the box is negative: $f", f < 0f)
        val g = EventRecorder.pressFraction(400f, 100, 100)
        assertTrue("a press right of the box is past one: $g", g > 1f)
    }

    @Test
    fun `not measured stays not measured`() {
        // -1 is the app's word for "no measurement": no crop, no frame, or a step taught before this
        // existed. It must not turn into a fraction of zero, which would aim at the picture's edge.
        assertEquals(-1f, EventRecorder.pressFraction(-1f, 0, 220), 0.0001f)
        assertEquals(-1f, EventRecorder.pressFraction(50f, 0, 0), 0.0001f)
    }

    @Test
    fun `the crop box keeps the press inside it`() {
        // The box the picture is cut from, from the same arithmetic the recorder uses: the press is
        // centred in it, and clamped at the frame's edges.
        val middle = EventRecorder.cropBox(1080, 2400, 540f, 1200f, 1f)!!
        assertTrue("left edge", 540f >= middle[0])
        assertTrue("right edge", 540f <= middle[0] + middle[2])
        val corner = EventRecorder.cropBox(1080, 2400, 2f, 2f, 1f)!!
        assertEquals("a press at the frame's corner starts the box at zero", 0, corner[0])
        assertEquals(0, corner[1])
        // Clamped, so the press is not the box's centre: this is the case the fraction has to carry.
        assertTrue("the press is left of the centre", 2f < corner[0] + corner[2] / 2f)
    }
}
