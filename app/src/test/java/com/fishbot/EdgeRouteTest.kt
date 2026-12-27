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
 * After a reskin the luma matcher is the wrong tool: a picture the app shipped scored 0.53 to 0.59
 * against the new art, below any threshold worth having. A reskin changes fills and colours and keeps
 * the outline, so the outline is what is left to look at.
 *
 * The edge route is a proposal, never a press: two controls can share an outline, and a wrong press
 * here costs a ticket or a stage. These tests fix the three things that decide whether that is honest -
 * that a recoloured control is invisible to luma and visible to edges at the same centre, that a
 * control that was not touched still resolves on the exact route first, and that an edge answer is
 * never mistaken for an exact one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class EdgeRouteTest {

    /** A control: a bright rounded body with a dark border, on a mid field. */
    private fun control(size: Int = 110, body: Int, border: Int, field: Int): Bitmap {
        val bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val edge = x < 3 || y < 3 || x >= size - 3 || y >= size - 3
                val inner = x > 8 && y > 8 && x < size - 8 && y < size - 8
                val colour = when {
                    edge -> border
                    inner -> body
                    else -> field
                }
                bm.setPixel(x, y, colour)
            }
        }
        return bm
    }

    private fun screenWith(paste: Bitmap, atX: Int, atY: Int, w: Int = 640, h: Int = 360): Bitmap {
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) for (x in 0 until w) bm.setPixel(x, y, Color.rgb(20, 24, 28))
        for (y in 0 until paste.height) {
            for (x in 0 until paste.width) bm.setPixel(atX + x, atY + y, paste.getPixel(x, y))
        }
        return bm
    }

    @Test
    fun aRecolouredControlIsInvisibleToLumaAndFoundByEdges() {
        // The same control, reskinned: a bright button on a dark field becomes a dark button on a
        // bright one, which is what a reskin really does to the brightness - and the outline is
        // exactly where it was.
        val taught = control(body = Color.rgb(240, 220, 140), border = Color.rgb(40, 30, 10), field = Color.rgb(120, 120, 120))
        val reskinned = control(body = Color.rgb(30, 40, 60), border = Color.rgb(250, 250, 250), field = Color.rgb(205, 205, 205))
        val screen = TemplateMatcher.Screen(screenWith(reskinned, 200, 120))

        assertNull(
            "the reskinned control still matched on luma, so this test proves nothing",
            TemplateMatcher.find(screen, taught, MatchThreshold.STEP)
        )
        val shape = TemplateMatcher.findEdges(screen, taught)
        assertNotNull("the outline was not found either", shape)
        assertEquals("the outline was found in the wrong place: x", 200.0, shape!!.x.toDouble(), 6.0)
        assertEquals("the outline was found in the wrong place: y", 120.0, shape.y.toDouble(), 6.0)
    }

    @Test
    fun anUntouchedControlStillResolvesOnTheExactRouteFirst() {
        val taught = control(body = Color.rgb(240, 220, 140), border = Color.rgb(40, 30, 10), field = Color.rgb(120, 120, 120))
        val screen = TemplateMatcher.Screen(screenWith(taught, 200, 120))
        val found = TemplateMatcher.chain(screen, taught, MatchThreshold.STEP)
        assertNotNull("an untouched control was not found by the chain", found)
        assertEquals(
            "the chain used the shape route for a control that is still there",
            TemplateMatcher.Route.EXACT,
            found!!.route
        )
    }

    @Test
    fun theShapeRouteIsOnlyReachedWhenTheFillsAreGone() {
        // Nothing on the screen at all: the chain must find nothing rather than invent a shape.
        val taught = control(body = Color.rgb(240, 220, 140), border = Color.rgb(40, 30, 10), field = Color.rgb(120, 120, 120))
        val empty = TemplateMatcher.Screen(screenWith(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), 0, 0))
        assertNull(TemplateMatcher.chain(empty, taught, MatchThreshold.STEP))
        assertNull(TemplateMatcher.findEdges(empty, taught))
    }

    @Test
    fun aShapeMatchIsReportedAsItsOwnRoute() {
        val taught = control(body = Color.rgb(240, 220, 140), border = Color.rgb(40, 30, 10), field = Color.rgb(120, 120, 120))
        val reskinned = control(body = Color.rgb(30, 40, 60), border = Color.rgb(250, 250, 250), field = Color.rgb(205, 205, 205))
        val screen = TemplateMatcher.Screen(screenWith(reskinned, 200, 120))
        val found = TemplateMatcher.chain(screen, taught, MatchThreshold.STEP)
        assertNotNull(found)
        assertEquals(
            "a shape answer must never be reported as an exact one",
            TemplateMatcher.Route.EDGE,
            found!!.route
        )
        assertTrue("the shape score was below the edge threshold", found.match.score >= MatchThreshold.EDGE)
    }
}
