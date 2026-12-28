package com.fishbot

import com.fishbot.record.TeachMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bubble's rectangle is cleared out of a taught picture, and the share of the picture that stayed
 * still is judged on what is left.
 *
 * The bubble is the stillest thing on the screen, so the frames say "this did not move" about it more
 * reliably than about any control - and a run moves the bubble out of the press before it looks, so a
 * picture that still holds it can never match. It is cleared, never hidden: he still sees his bubble.
 */
class TeachMaskBubbleTest {

    private fun all(w: Int, h: Int) = BooleanArray(w * h) { true }

    @Test
    fun theBubbleIsClearedAndTheRestIsKept() {
        val keep = all(10, 10)
        TeachMask.ignore(keep, 10, 10, 0, 0, 5, 5)
        // The top-left 5x5 corner is gone, the other 75 pixels stay.
        assertEquals(75, keep.count { it })
        assertEquals(0.75f, TeachMask.keptShare(keep), 0.0001f)
        assertFalse("inside the bubble", keep[0])
        assertFalse("inside the bubble", keep[4 * 10 + 4])
        assertTrue("one pixel past it", keep[5 * 10 + 5])
        assertTrue("beside it", keep[0 * 10 + 5])
    }

    @Test
    fun aRectangleThatRunsOffThePictureIsClamped() {
        val keep = all(8, 8)
        TeachMask.ignore(keep, 8, 8, -5, -5, 3, 3)
        assertEquals("only the 3x3 corner that is on the picture", 64 - 9, keep.count { it })
        val past = all(8, 8)
        TeachMask.ignore(past, 8, 8, 6, 6, 40, 40)
        assertEquals(64 - 4, past.count { it })
    }

    @Test
    fun aRectangleEntirelyOutsideChangesNothing() {
        val keep = all(8, 8)
        TeachMask.ignore(keep, 8, 8, 20, 20, 30, 30)
        assertEquals(64, keep.count { it })
    }

    @Test
    fun aCellBesideTheBubbleIsNotTheBubble() {
        // The cell ends where the bubble begins: touching, not overlapping.
        assertFalse(TeachMask.overlaps(0, 0, 10, 10, 10, 0, 20, 10))
        // One pixel of it is inside.
        assertTrue(TeachMask.overlaps(0, 0, 10, 10, 9, 0, 20, 10))
        assertTrue("the bubble inside the cell", TeachMask.overlaps(0, 0, 10, 10, 2, 2, 4, 4))
    }
}
