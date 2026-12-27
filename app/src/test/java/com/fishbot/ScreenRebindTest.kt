package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
import com.fishbot.record.MatchThreshold
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A Screen that is rebound instead of rebuilt.
 *
 * A run reads a frame every 200ms or so, and each look used to build a new Screen: a screen-sized
 * brightness array, a grid array and a lattice, all thrown away one frame later - megabytes a frame
 * on a 1080x2400 capture, tens of megabytes a second of garbage on the capture thread, which comes
 * back as collection pauses and as frames that are old by the time a press leaves.
 *
 * What matters is that the reuse is invisible: the same arrays, the new pixels, and no answer from
 * the frame before. Two traps are tested here because both would look right and score stale pixels -
 * a lattice that survives the rebind, and anything keyed on the bitmap's identity, which is the same
 * scratch object every frame.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenRebindTest {

    private val ring = Color.rgb(220, 170, 60)

    private fun crop(size: Int = 110): Bitmap {
        val bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val outer = size / 2 - 3
        val inner = size / 4
        for (y in 0 until size) {
            for (x in 0 until size) {
                val d2 = (x - size / 2) * (x - size / 2) + (y - size / 2) * (y - size / 2)
                bm.setPixel(x, y, if (d2 in (inner * inner)..(outer * outer)) ring else Color.rgb(40, 40, 40))
            }
        }
        return bm
    }

    private fun frame(paste: Bitmap?, atX: Int, atY: Int, w: Int = 640, h: Int = 360): Bitmap {
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) for (x in 0 until w) bm.setPixel(x, y, Color.rgb(20, 24, 28))
        if (paste != null) {
            for (y in 0 until paste.height) {
                for (x in 0 until paste.width) bm.setPixel(atX + x, atY + y, paste.getPixel(x, y))
            }
        }
        return bm
    }

    @Test
    fun theArraysAreReusedAcrossARebind() {
        val first = frame(crop(), 200, 120)
        val screen = TemplateMatcher.Screen(first)
        val grey = screen.brightness()
        val grid = screen.grid()
        val lattice = screen.lattice()
        assertNotNull(lattice)

        val next = frame(crop(), 300, 150)
        screen.rebind(next)
        assertSame("the brightness array was rebuilt", grey, screen.brightness())
        assertSame("the grid array was rebuilt", grid, screen.grid())
        assertSame("the lattice was rebuilt", lattice, screen.lattice())
    }

    @Test
    fun aRebindScoresTheNewFrameAndNotTheOldOne() {
        val picture = crop()
        val screen = TemplateMatcher.Screen(frame(picture, 200, 120))
        val before = TemplateMatcher.find(screen, picture, MatchThreshold.STEP)
        assertNotNull("the picture was not found in the first frame", before)

        // The same scratch bitmap is what a real capture hands over every frame, so the identity is
        // the same object while the pixels are completely different. Only the size is compared.
        screen.rebind(frame(picture, 300, 150))
        val after = TemplateMatcher.find(screen, picture, MatchThreshold.STEP)
        assertNotNull("the picture was not found in the second frame", after)
        assertEquals("the answer came from the old frame: x", 300.0, after!!.x.toDouble(), 4.0)
        assertEquals("the answer came from the old frame: y", 150.0, after.y.toDouble(), 4.0)
        assertNotSame(before, after)
    }

    @Test
    fun aRebindToAFrameWithNothingInItFindsNothing() {
        // The stale-lattice trap: if the sums outlived the frame, this would still report the ring.
        val picture = crop()
        val screen = TemplateMatcher.Screen(frame(picture, 200, 120))
        assertNotNull(TemplateMatcher.find(screen, picture, MatchThreshold.STEP))
        screen.rebind(frame(null, 0, 0))
        assertEquals(null, TemplateMatcher.find(screen, picture, MatchThreshold.STEP))
    }

    @Test
    fun aRebindToADifferentSizeTakesNewArrays() {
        val picture = crop()
        val screen = TemplateMatcher.Screen(frame(picture, 200, 120))
        val grey = screen.brightness()
        val gridWidth = screen.gridWidth
        screen.rebind(frame(picture, 100, 50, w = 320, h = 180))
        assertEquals(320, screen.width)
        assertEquals(180, screen.height)
        assertNotSame("the arrays of the old size were kept", grey, screen.brightness())
        assertEquals(grey.size / 4, screen.brightness().size)
        assertEquals(gridWidth, screen.gridWidth)
        // And it still finds the picture in the new frame at its new size.
        val found = TemplateMatcher.find(screen, picture, MatchThreshold.STEP)
        assertNotNull(found)
        assertEquals(100.0, found!!.x.toDouble(), 6.0)
    }
}
