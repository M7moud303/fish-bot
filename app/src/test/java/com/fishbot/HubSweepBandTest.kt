package com.fishbot

import com.fishbot.record.HubSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The band an entry picture is looked at through, in the row's own shape.
 *
 * His teach picture is a square window around his press (114 capture px square), and a hub row is 188 by
 * 66 - so the square is taller than the row and reaches into the rows above and below it. The band is
 * the picture's full width at the row's aspect, from the middle where his press was.
 *
 * The matching itself needs bitmaps and is not covered here.
 */
class HubSweepBandTest {

    @Test
    fun aSquarePictureIsCutToTheRowsAspect() {
        // 114 square against a 188 by 66 row: 114 * 66 / 188 = 40 tall, centred.
        val band = HubSweep.bandIn(pictureW = 114, pictureH = 114, rowW = 188, rowH = 66)!!
        assertEquals(0, band.left)
        assertEquals(114, band.right)
        assertEquals(40, band.height)
        assertEquals((114 - 40) / 2, band.top)
    }

    @Test
    fun aPictureAlreadyInTheRowsShapeIsUsedWhole() {
        val band = HubSweep.bandIn(pictureW = 188, pictureH = 66, rowW = 188, rowH = 66)!!
        assertEquals(188, band.width)
        assertEquals(66, band.height)
        assertEquals(0, band.top)
    }

    @Test
    fun aBandFollowsTheRowsAspectAndNeverCollapses() {
        // A row much wider than it is tall gives a thin band - the picture's width at the row's aspect,
        // 40 * 20 / 400 = 2 - and never zero, because a zero-height band is no reference at all.
        val band = HubSweep.bandIn(pictureW = 40, pictureH = 40, rowW = 400, rowH = 20)!!
        assertEquals(2, band.height)
        // And a band taller than the picture is capped at the picture.
        val capped = HubSweep.bandIn(pictureW = 40, pictureH = 20, rowW = 40, rowH = 200)!!
        assertEquals(20, capped.height)
    }

    @Test
    fun aShapeWithNoSizeIsNoBand() {
        assertNull(HubSweep.bandIn(0, 114, 188, 66))
        assertNull(HubSweep.bandIn(114, 114, 0, 66))
        assertNull(HubSweep.bandIn(114, 0, 188, 66))
        assertNull(HubSweep.bandIn(114, 114, 188, 0))
    }
}
