package com.fishbot

import com.fishbot.record.TeachMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mask that lets a step be taught on a button carrying a count, a timer or a price.
 *
 * The number on the button is different on every run, so a picture of it is a picture of that
 * second. The pixels that moved between the frames before the press are excluded from the match, and
 * what is left is the button itself. These tests are on plain pixel arrays, so they say what the
 * mask keeps without a bitmap or a device.
 */
class TeachMaskTest {

    private fun grey(v: Int): Int = (v shl 16) or (v shl 8) or v

    @Test
    fun theNumberThatChangedIsNotKept() {
        val w = 40
        val h = 20
        // A button: a flat plate with a small box in it where a count sits.
        val first = IntArray(w * h) { grey(90) }
        val second = first.copyOf()
        val third = first.copyOf()
        for (y in 6 until 14) {
            for (x in 12 until 28) {
                first[y * w + x] = grey(200)   // "4"
                second[y * w + x] = grey(40)   // "5"
                third[y * w + x] = grey(150)   // "6"
            }
        }
        val keep = TeachMask.keep(listOf(first, second, third), w, h)
        // The plate around the number is kept, and the number is not.
        assertTrue(keep[0])
        assertTrue(keep[19 * w + 39])
        for (y in 6 until 14) {
            for (x in 12 until 28) {
                assertFalse("the number moved, so pixel ($x,$y) is not the button", keep[y * w + x])
            }
        }
        val share = TeachMask.keptShare(keep)
        assertTrue("most of a button is not the number: $share", share > 0.5f && share < 1f)
    }

    @Test
    fun aStillPictureKeepsEveryPixel() {
        val w = 12
        val h = 9
        val a = IntArray(w * h) { grey(it % 256) }
        val b = a.copyOf()
        val c = a.copyOf()
        val keep = TeachMask.keep(listOf(a, b, c), w, h)
        assertEquals(1.0f, TeachMask.keptShare(keep), 0.0001f)
    }

    @Test
    fun oneFrameSaysNothingAboutWhatMoves() {
        val a = IntArray(10 * 10) { grey(it % 256) }
        val keep = TeachMask.keep(listOf(a), 10, 10)
        assertEquals(1.0f, TeachMask.keptShare(keep), 0.0001f)
    }

    @Test
    fun aSmallShiftIsStillTheSamePixel() {
        // Compression and the game's own dithering move a pixel by a couple of levels; that is not
        // the button changing, and treating it as a change would blank out the whole picture.
        val w = 8
        val h = 8
        val a = IntArray(w * h) { grey(100 + (it % 20)) }
        val b = IntArray(w * h) { i -> grey(100 + (i % 20) + 3) }
        assertEquals(1.0f, TeachMask.keptShare(TeachMask.keep(listOf(a, b), w, h)), 0.0001f)
    }

    @Test
    fun theMaskIsWhiteWhereItKeepsAndBlackWhereItIgnores() {
        val keep = booleanArrayOf(true, false, true, false)
        val px = TeachMask.pixels(keep)
        assertEquals(0xFFFFFFFF.toInt(), px[0])
        assertEquals(0xFF000000.toInt(), px[1])
        assertEquals(0xFFFFFFFF.toInt(), px[2])
        assertEquals(0xFF000000.toInt(), px[3])
    }

    @Test
    fun aMaskOfTheWrongSizeIsNotMade() {
        assertEquals(null, TeachMask.bitmap(BooleanArray(6), 3, 4))
    }
}
