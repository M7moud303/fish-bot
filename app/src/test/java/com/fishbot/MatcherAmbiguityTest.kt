package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.MatchThreshold
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Two controls that look the same, and which one is his.
 *
 * Match has carried the runner-up since it was written - the best score anywhere that is not the
 * winner - and its own comment said that number is what an ambiguity gate would read. Nothing read it,
 * so a placement scoring 0.90 with an identical 0.898 three hundred pixels away was pressed exactly
 * like a unique one. His screens are full of lookalikes, and a press on the wrong one is not a miss: it
 * is a tap on the wrong control, which surfaces as the next step failing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MatcherAmbiguityTest {

    // 720 wide against a 180-pixel working grid is a whole number: every copy lands on a whole grid
    // pixel, so two copies of one control are really the same picture to the matcher. At 640 the
    // scale is 3.5556 and a copy lands on a different fraction of a grid pixel than the other, which
    // costs one of them 0.12 of score for reasons that have nothing to do with the gate.
    private val w = 720
    private val h = 1440
    private val side = 120

    /** Art rather than noise: slow bands and a bright shape, so a copy is really a copy. */
    private fun background(): IntArray = IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        val band = 40 + ((x / 20 + y / 30) % 6) * 12
        val shape = if (x % 160 in 40..120 && y % 200 in 60..150) 60 else 0
        argb(band + shape)
    }

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun paste(px: IntArray, atX: Int, atY: Int, pattern: IntArray, pw: Int, ph: Int) {
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                px[(atY + y) * w + (atX + x)] = pattern[y * pw + x]
            }
        }
    }

    private fun bitmap(pixels: IntArray): Bitmap =
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)

    /** A control with a bright face, a dark border and a line of "text" across it. */
    private fun control(): IntArray = IntArray(side * side) { i ->
        val x = i % side
        val y = i / side
        val border = x < 3 || y < 3 || x >= side - 3 || y >= side - 3
        val text = y in 50..64 && (x / 6) % 3 != 2 && x in 16..(side - 16)
        when {
            border -> argb(230)
            text -> argb(30)
            else -> argb(150 + (y - 3) * 60 / (side - 6))
        }
    }

    /** The control with only its face coloured: border and text stay achromatic. */
    private fun faceColoured(base: IntArray, r: Int, g: Int, b: Int): IntArray = IntArray(base.size) { i ->
        val v = base[i] and 0xFF
        when {
            v >= 210 -> base[i]
            v <= 60 -> base[i]
            else -> (0xFF shl 24) or ((v * r / 255) shl 16) or ((v * g / 255) shl 8) or (v * b / 255)
        }
    }

    /** The same control in a colour: same shape, different hue. */
    private fun coloured(base: IntArray, r: Int, g: Int, b: Int): IntArray = IntArray(base.size) { i ->
        val v = base[i] and 0xFF
        (0xFF shl 24) or ((v * r / 255) shl 16) or ((v * g / 255) shl 8) or (v * b / 255)
    }

    /** One screen with the same control pasted at each of the given places. */
    private fun screenWith(vararg places: Pair<Int, Int>): Bitmap {
        val px = background()
        val c = control()
        for ((x, y) in places) paste(px, x, y, c, side, side)
        return bitmap(px)
    }

    private fun templateOf(screen: Bitmap, atX: Int, atY: Int): Bitmap =
        Bitmap.createBitmap(screen, atX, atY, side, side)

    @Test
    fun twoIdenticalControlsWithNothingToDecideByAreRefused() {
        val screen = screenWith(42 to 81, 420 to 900)
        val template = templateOf(screen, 42, 81)
        val found = TemplateMatcher.find(screen, template, MatchThreshold.STEP)
        assertNull("two of the same thing and no taught position: nothing is pressed", found)
        assertEquals(TemplateMatcher.AMBIGUITY_REFUSAL, TemplateMatcher.lastRefusal)
    }

    @Test
    fun theTaughtPositionDecidesWhichOfTheTwoIsTaken() {
        // The copy he taught is the second one. Without the gate the walk keeps the first best, which
        // is the top-left copy - the coin flip this exists to stop.
        val screen = screenWith(42 to 81, 420 to 900)
        val template = templateOf(screen, 420, 900)
        val found = TemplateMatcher.findTolerant(
            screen, template, MatchThreshold.STEP, null,
            anchorFx = (420 + side / 2f) / w, anchorFy = (900 + side / 2f) / h
        )
        assertNotNull("the copy in his place is found", found)
        assertEquals(420f, found!!.x.toFloat(), 6f)
        assertEquals(900f, found.y.toFloat(), 6f)
    }

    @Test
    fun oneCopyOnTheScreenIsFoundAsItAlwaysWas() {
        val screen = screenWith(42 to 81)
        val template = templateOf(screen, 42, 81)
        val found = TemplateMatcher.find(screen, template, MatchThreshold.STEP)
        assertNotNull("a unique control is not refused", found)
        assertEquals(42f, found!!.x.toFloat(), 6f)
        assertTrue(
            "and the runner-up is far below it: ${found.score} against ${found.runnerUp}",
            found.score - found.runnerUp > MatchThreshold.AMBIGUITY
        )
    }

    @Test
    fun aTaughtPositionWithNoCopyNearItIsRefusedToo() {
        // The window he taught is empty of the picture, so there is nothing to accept: the answer is a
        // refusal, never the twin somewhere else on the screen.
        val screen = screenWith(42 to 81, 420 to 900)
        val template = templateOf(screen, 42, 81)
        val found = TemplateMatcher.findTolerant(
            screen, template, MatchThreshold.STEP, null,
            anchorFx = 300f / w, anchorFy = 300f / h
        )
        assertNull("nothing in his window means nothing is pressed", found)
        assertEquals(TemplateMatcher.AMBIGUITY_REFUSAL, TemplateMatcher.lastRefusal)
    }

    @Test
    fun twoControlsOfOneShapeInDifferentColoursAreNotACoinFlip() {
        // The commonest pair on his screens, and the one the gate must not refuse: two controls of one
        // shape that are not the same colour are not two of the same thing. The brightness score cannot
        // see the difference, and the chroma correlation abstains on flat colour - so the gate reads
        // the mean colour of both placements instead.
        val px = background()
        val shape = control()
        paste(px, 48, 84, coloured(shape, 220, 60, 60), side, side)
        paste(px, 480, 900, coloured(shape, 60, 60, 220), side, side)
        val screen = bitmap(px)
        val template = templateOf(screen, 48, 84)
        val found = TemplateMatcher.find(
            screen, template, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA
        )
        assertNotNull("the colour tells them apart, so the winner stands", found)
        assertEquals(48f, found!!.x.toFloat(), 6f)
        assertEquals(84f, found.y.toFloat(), 6f)
        // The number it was accepted on, so a pair let through at 62 that should have been refused is
        // findable in the line that records the look instead of turning up later as a wrong press.
        assertTrue(
            "the separation is kept: ${TemplateMatcher.lastColourSeparation}",
            TemplateMatcher.lastColourSeparation > MatchThreshold.COLOUR_SEPARATION
        )
    }

    @Test
    fun twoCopiesOfOneColourUnderDifferentLightAreStillRefused() {
        // A copy in shadow is the same thing in different light, not a different thing: the mean colour
        // moves by 26, well under the 60 that would read as two colours, so the gate still refuses.
        val px = background()
        val shape = control()
        paste(px, 48, 84, coloured(shape, 220, 60, 60), side, side)
        paste(px, 480, 900, coloured(shape, 154, 42, 42), side, side)
        val screen = bitmap(px)
        val template = templateOf(screen, 48, 84)
        val found = TemplateMatcher.find(
            screen, template, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA
        )
        assertNull("the same colour in shadow is still the same thing twice", found)
        assertEquals(
            "and nothing was accepted on colour, so there is no separation to record",
            -1.0, TemplateMatcher.lastColourSeparation, 1e-9
        )
        // Not asserted on lastRefusal: a search tries several sizes, and the word left there belongs
        // to whichever size was tried last. The refusal is the claim, not the word.
    }

    @Test
    fun theColourDistanceSeparatesAShadowFromAnotherHue() {
        // The reading the ticket guard uses, because colourScore abstains on a picture that is one hue
        // and an abstention reads as "the same colour" - the wrong answer for a guard deciding whether
        // the thing under the press is the button he marked. The three pairs, measured:
        val shape = control()
        val face = faceColoured(shape, 200, 130, 30)

        fun distanceTo(painted: IntArray): Double {
            val here = background()
            paste(here, 480, 900, painted, side, side)
            val screen = bitmap(here)
            val there = background()
            paste(there, 48, 84, face, side, side)
            val picture = templateOf(bitmap(there), 48, 84)
            val found = TemplateMatcher.findTolerant(screen, picture, MatchThreshold.STEP)
                ?: return Double.NaN
            return TemplateMatcher.colourDistance(screen, picture, found)
        }

        assertEquals("the same colour", 0.0, distanceTo(face), 12.0)
        val shadow = distanceTo(faceColoured(shape, 140, 91, 21))
        val otherHue = distanceTo(faceColoured(shape, 30, 130, 200))
        assertTrue("a shadow is under the floor: $shadow", shadow < 80.0)
        assertTrue("another hue is over it: $otherHue", otherHue > 80.0)
        assertTrue("and the shadow is nearer than the hue: $shadow against $otherHue", shadow < otherHue)
    }
}
