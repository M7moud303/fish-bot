package com.fishbot

import com.fishbot.safety.BadgePlate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Finding the plate that carries a slot's cost and owned count.
 *
 * A fixed corner offset lands on the slot's art, so the plate is searched for as the one small,
 * dark, even patch in the slot's bottom right. These tests are about that search, on plain pixel
 * arrays, so they run without a bitmap.
 */
class BadgePlateTest {

    private val width = 58
    private val height = 62

    /** A slot: bright art everywhere, and a dark plate where it is put. */
    private fun slot(plateX: Int, plateY: Int, plateW: Int = 18, plateH: Int = 11): IntArray {
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            // Busy, bright art: a checker of two loud colours.
            if ((x / 3 + y / 3) % 2 == 0) 0xFF66CCDD.toInt() else 0xFFFF88AA.toInt()
        }
        for (y in plateY until plateY + plateH) {
            for (x in plateX until plateX + plateW) {
                pixels[y * width + x] = 0xFF1E2A33.toInt()
            }
        }
        return pixels
    }

    @Test
    fun thePlateIsFoundWhereItIsEvenWhenTheArtIsLoud() {
        val found = BadgePlate.find(slot(34, 48), width, height)
        assertNotNull(found)
        // The darkest window is inside the plate, so it has to overlap it rather than sit on art.
        val plate = found!!
        assertEquals(true, plate.x in 26..34 && plate.y in 40..48)
    }

    @Test
    fun aSlotWithNoPlateAnswersNothingRatherThanTheDarkestArt() {
        // No plate at all: the darkest patch is the art, and digits read off that would be invented.
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            if ((x / 3 + y / 3) % 2 == 0) 0xFF66CCDD.toInt() else 0xFFFF88AA.toInt()
        }
        assertNull(BadgePlate.find(pixels, width, height))
    }

    @Test
    fun aCropTooSmallToHoldAPlateAnswersNothing() {
        assertNull(BadgePlate.find(IntArray(8 * 8), 8, 8))
    }
}
