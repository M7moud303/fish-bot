package com.fishbot

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One settle at a time.
 *
 * A second tap while the first move is running used to start a second runnable that stepped the
 * same two pages from its own start point: the page jumped, which is what he sees as the navigation
 * being broken. This counts the settles instead of timing them, so the answer does not depend on a
 * clock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckSettleTest {

    private fun deck(): com.fishbot.ui.PageDeck {
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val d = com.fishbot.ui.PageDeck(a)
        a.setContentView(d)
        d.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
        )
        d.layout(0, 0, 1080, 1920)
        d.markReady()
        return d
    }

    @Test
    fun aSecondTapDoesNotStartASecondMove() {
        val d = deck()
        d.open()
        assertTrue(d.settlingNow)
        d.open()
        d.open()
        assertEquals("only one settle may be running", 1, if (d.settlingNow) 1 else 0)
        assertEquals("each tap was counted", 3, d.settlesStarted)
        assertEquals("the earlier settles were dropped", 2, d.settlesCancelled)
    }

    @Test
    fun aFingerStopsTheMoveWhereItIs() {
        val d = deck()
        d.open()
        assertTrue(d.settlingNow)
        val t = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 200f, 900f, 0)
        d.onInterceptTouchEvent(down)
        assertFalse("the settle stops the moment a finger lands", d.settlingNow)
        assertEquals(1, d.settlesCancelled)
        down.recycle()
    }

    @Test
    fun aDragPastTheThresholdOpensAndAShortOneGoesBack() {
        val d = deck()
        assertEquals("a third of the way is past the threshold", 1f, d.targetFor(0.36f, 0f))
        assertEquals("under the threshold springs back", 0f, d.targetFor(0.30f, 0f))
        assertEquals("most of the way opens", 1f, d.targetFor(0.70f, 0f))
        assertEquals("a quarter of the way springs back", 0f, d.targetFor(0.25f, 0f))
    }

    @Test
    fun aFlickCanDecideButOnlyNearTheBoundary() {
        val d = deck()
        // A rightward throw (positive) is the way settings is pulled in; a leftward one is back.
        assertEquals(1f, d.targetFor(0.20f, 4000f))
        assertEquals(0f, d.targetFor(0.80f, -4000f))
        // A throw cannot undo a drag that is already decided the other way.
        assertEquals(0f, d.targetFor(0.05f, -4000f))
        assertEquals(1f, d.targetFor(0.95f, 4000f))
    }

    @Test
    fun thePageTravelsTheWayTheFingerDoes() {
        val d = deck()
        val t = android.os.SystemClock.uptimeMillis()
        fun move(x: Float) {
            val e = MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, 900f, 0)
            d.onInterceptTouchEvent(e)
            d.onTouchEvent(e)
            e.recycle()
        }
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 500f, 900f, 0)
        d.onInterceptTouchEvent(down); d.onTouchEvent(down); down.recycle()
        // Rightward: settings is off the left edge, so this is what pulls it in.
        move(700f)
        assertEquals("a rightward drag brings settings in, with the finger", 200f / 1080f, d.progress, 0.01f)
        // And back again.
        move(300f)
        assertEquals("a leftward drag takes it back out", 0f, d.progress, 0.01f)
    }

    @Test
    fun openAndCloseOnAPageThatIsAlreadyThereDoNothing() {
        val d = deck()
        d.close() // already at home
        assertEquals(0, d.settlesStarted)
    }
}
