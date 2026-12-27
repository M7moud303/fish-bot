package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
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
 * The colour check on the winning placement, end to end through the search.
 *
 * Two things are proved here. First, the rect a search returns is in the screen's own pixels even
 * though the walk runs on a 180-wide grid and converts back with a float inverse: if that conversion
 * were off by more than a grid cell, colour would be read from somewhere else on the screen and the
 * threshold would mean different things on different phones. Second, with colourMin on, a paste of
 * the same shape in other colours is refused while the taught crop is still found - and the ticket
 * guard's path, which passes no colourMin, is untouched by any of it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ColourMatchTest {

    /**
     * A ring on a dark field: the brightness pattern a real control has, an edge and a body, so the
     * brightness score can find it at all. A crop of two colours of the same brightness has no
     * brightness contrast whatsoever and findAt rightly refuses it - "a template with no contrast
     * cannot be found" - which is why the first version of this fixture proved nothing.
     */
    private fun crop(ring: Int, size: Int = 110): Bitmap {
        val bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val outer = size / 2 - 4
        val inner = size / 4
        for (y in 0 until size) {
            for (x in 0 until size) {
                val d2 = (x - size / 2) * (x - size / 2) + (y - size / 2) * (y - size / 2)
                bm.setPixel(x, y, if (d2 in (inner * inner)..(outer * outer)) ring else Color.rgb(40, 40, 40))
            }
        }
        return bm
    }

    /** Gold and a pink of exactly the same brightness: grey 173 to the byte on both. */
    private val gold = Color.rgb(220, 170, 60)
    private val otherGold = Color.rgb(220, 150, 168)

    /** A capture-shaped screen: 640 wide, so the grid is a 3.5:1 reduction, not a 1:1 read. */
    private fun screenWith(paste: Bitmap, atX: Int, atY: Int): Bitmap {
        val bm = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        for (y in 0 until bm.height) {
            for (x in 0 until bm.width) bm.setPixel(x, y, Color.rgb(20, 24, 28))
        }
        for (y in 0 until paste.height) {
            for (x in 0 until paste.width) bm.setPixel(atX + x, atY + y, paste.getPixel(x, y))
        }
        return bm
    }

    @Test
    fun theRectASearchReturnsIsInScreenPixels() {
        val taught = crop(gold)
        val screen = screenWith(taught, 200, 120)
        val m = TemplateMatcher.find(screen, taught, MatchThreshold.STEP)
        assertNotNull("the crop was not found at all", m)
        // One grid cell is 640/180 = 3.6 screen pixels, so the rect can sit a cell off and no more.
        assertTrue("x was ${m!!.x}, pasted at 200", kotlin.math.abs(m.x - 200) <= 4)
        assertTrue("y was ${m.y}, pasted at 120", kotlin.math.abs(m.y - 120) <= 4)
        assertTrue("width was ${m.width}, the crop is 110", kotlin.math.abs(m.width - 110) <= 6)
        assertTrue("height was ${m.height}, the crop is 110", kotlin.math.abs(m.height - 110) <= 6)
    }

    @Test
    fun theTaughtCropIsStillFoundWithColourOn() {
        val taught = crop(gold)
        val screen = screenWith(taught, 200, 120)
        val m = TemplateMatcher.find(screen, taught, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA)
        assertNotNull("the untouched crop was refused", m)
    }

    @Test
    fun theSameShapeInOtherColoursIsRefusedByTheSearch() {
        // The same ring in another colour of the same brightness: identical grey pattern, other chroma.
        // Without colourMin the search finds it - that is the whole hazard - and with it, nothing.
        val taught = crop(gold)
        val shown = crop(otherGold)
        val screen = screenWith(shown, 200, 120)
        assertNotNull(
            "the recoloured paste was not found at all, so this test proves nothing",
            TemplateMatcher.find(screen, taught, MatchThreshold.STEP)
        )
        assertNull(
            "the recoloured paste was accepted with colour on",
            TemplateMatcher.find(screen, taught, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA)
        )
    }

    @Test
    fun aColourRefusalSaysSoAndAMissDoesNot() {
        // The ledger has to be able to tell "the picture was there in another colour" from "the
        // picture was not there". Only the first is a refusal.
        val taught = crop(gold)
        val shown = crop(otherGold)
        val recoloured = screenWith(shown, 200, 120)
        assertNull(TemplateMatcher.find(recoloured, taught, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA))
        assertEquals("colour", TemplateMatcher.lastRefusal)

        // The same search on a screen with nothing on it is a miss, not a refusal.
        val empty = screenWith(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), 0, 0)
        assertNull(TemplateMatcher.find(empty, taught, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA))
        assertEquals("", TemplateMatcher.lastRefusal)

        // And a search that finds it leaves no refusal behind from the one before.
        val found = screenWith(taught, 200, 120)
        assertNotNull(TemplateMatcher.find(found, taught, MatchThreshold.STEP, colourMin = MatchThreshold.CHROMA))
        assertEquals("", TemplateMatcher.lastRefusal)
    }

    @Test
    fun aSearchThatPassesNoColourMinIsUnchanged() {
        // Every caller that does not ask for colour - the ticket guard among them - behaves exactly
        // as before: the recoloured paste is still a match to it.
        val taught = crop(gold)
        val shown = crop(otherGold)
        val screen = screenWith(shown, 200, 120)
        val m = TemplateMatcher.findTolerant(screen, taught, MatchThreshold.STEP, null, 0f, 0f, 0f)
        assertNotNull(m)
    }
}
