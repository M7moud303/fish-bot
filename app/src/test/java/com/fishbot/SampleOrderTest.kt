package com.fishbot

import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sampled picture has to be the same picture, in the same order.
 *
 * `sample` used to fill an ArrayList of boxed Integers and copy it to an array at the end; it now
 * writes into an array of the exact size. For a 55x55 picture that is 784 objects allocated and
 * thrown away per size tried, up to seven times a frame, on the thread that also feeds the bot its
 * next picture. The numbers must not move: the walk compares them index for index against the screen,
 * so a different order is a different picture.
 */
class SampleOrderTest {

    /** What the old implementation produced, kept here as the answer to match. */
    private fun boxed(template: IntArray, tw: Int, th: Int): IntArray {
        val out = ArrayList<Int>((tw / 2 + 1) * (th / 2 + 1))
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                out.add(template[y * tw + x])
                x += 2
            }
            y += 2
        }
        return out.toIntArray()
    }

    @Test
    fun theArrayIsTheSameOneTheListProduced() {
        var compared = 0
        for (tw in 3..41) {
            for (th in 3..41 step 7) {
                val template = IntArray(tw * th) { (it * 37 + tw * 11 + th) % 256 }
                val expected = boxed(template, tw, th)
                val actual = TemplateMatcher.sample(template, tw, th)
                assertEquals("size ${tw}x$th: length", expected.size, actual.size)
                for (i in expected.indices) {
                    assertEquals("size ${tw}x$th at $i", expected[i], actual[i])
                }
                compared++
            }
        }
        assertTrue("nothing was compared", compared > 100)
    }

    @Test
    fun anOddSizeDoesNotLoseItsLastRowOrColumn() {
        // 5x5 sampled every second pixel is 3x3: rows 0,2,4 and columns 0,2,4.
        val template = IntArray(25) { it }
        val out = TemplateMatcher.sample(template, 5, 5)
        assertEquals(9, out.size)
        assertEquals(listOf(0, 2, 4, 10, 12, 14, 20, 22, 24), out.toList())
    }

    @Test
    fun aPictureSmallerThanOneStepStillGivesOneSample() {
        // A 1x1 or 2x2 window is still one sample, not an empty array: an empty array is how the
        // walk says "this picture cannot be found at this size", and it must not happen by accident.
        assertEquals(1, TemplateMatcher.sample(IntArray(1) { 7 }, 1, 1).size)
        assertEquals(1, TemplateMatcher.sample(IntArray(4) { 9 }, 2, 2).size)
    }
}
