package com.fishbot

import com.fishbot.learn.Recut
import com.fishbot.learn.Recut.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The crop of his own screen offered as a step's new picture, and the band it has to land in.
 *
 * Plain pixel arrays again, so the decision is proved without a phone: after a reskin the old
 * template scored 0.53 to 0.59, and six hundredths under that it matched a different item.
 */
class LearnRecutTest {

    private val width = 40
    private val height = 30

    /** A frame: two tones in a checker, so any crop of it has contrast. */
    private fun frame(): IntArray = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        if ((x / 2 + y / 2) % 2 == 0) 0xFF2244AA.toInt() else 0xFFEEDDCC.toInt()
    }

    /** A frame with no shape at all: one flat colour. */
    private fun flat(): IntArray = IntArray(width * height) { 0xFF334455.toInt() }

    @Test
    fun aCropIsExactlyTheBoxItWasAskedFor() {
        val crop = Recut.crop(frame(), width, height, Box(4, 6, 5, 3))!!
        assertEquals(15, crop.size)
        assertEquals(frame()[6 * width + 4], crop[0])
        assertEquals(frame()[8 * width + 8], crop[14])
    }

    @Test
    fun aBoxHangingOffTheFrameIsNotAPictureOfAnything() {
        assertNull(Recut.crop(frame(), width, height, Box(38, 6, 5, 3)))
        assertNull(Recut.crop(frame(), width, height, Box(-1, 6, 5, 3)))
        assertNull(Recut.crop(frame(), width, height, Box(4, 6, 0, 3)))
    }

    @Test
    fun aPressOutsideTheBoxMeansTheBoxIsNotTheControl() {
        // The tap he taught is the proof that this rectangle is the thing he pressed. If it is not
        // on the box, the box moved or the screen changed, and a crop of it would be of the wrong
        // thing - so nothing is offered.
        val candidate = Recut.candidate(
            frame(), width, height,
            taught = Box(4, 6, 10, 8),
            pressX = 30f, pressY = 10f,
            threshold = 0.86, look = 0.58
        )
        assertNull(candidate)
    }

    @Test
    fun aReskinnedControlIsOfferedWithItsScore() {
        // 0.58 is the measured score of a shipped template after a reskin: still the same control,
        // drawn differently, and far under the line that would let the app act on it.
        val candidate = Recut.candidate(
            frame(), width, height,
            taught = Box(4, 6, 10, 8),
            pressX = 9f, pressY = 10f,
            threshold = 0.86, look = 0.58
        )
        assertNotNull(candidate)
        assertEquals(80, candidate!!.pixels.size)
        assertEquals(0.58, candidate.look, 1e-9)
    }

    @Test
    fun aRegionThatIsNotTheControlAtAllIsNotOffered() {
        // Under the recognisable band the region is something else entirely; offering it would
        // replace a working picture with a wrong one.
        val candidate = Recut.candidate(
            frame(), width, height,
            taught = Box(4, 6, 10, 8),
            pressX = 9f, pressY = 10f,
            threshold = 0.86, look = 0.31
        )
        assertNull(candidate)
    }

    @Test
    fun aStepThatStillMatchesIsNotOfferedANewPicture() {
        val candidate = Recut.candidate(
            frame(), width, height,
            taught = Box(4, 6, 10, 8),
            pressX = 9f, pressY = 10f,
            threshold = 0.86, look = 0.90
        )
        assertNull(candidate)
    }

    @Test
    fun aFlatPatchIsNotATemplate() {
        val candidate = Recut.candidate(
            flat(), width, height,
            taught = Box(4, 6, 10, 8),
            pressX = 9f, pressY = 10f,
            threshold = 0.86, look = 0.60
        )
        assertNull(candidate)
    }

    @Test
    fun aBoxScalesWithTheCapture() {
        assertEquals(Box(2, 3, 5, 4), Box(4, 6, 10, 8).scaled(0.5f))
    }
}
