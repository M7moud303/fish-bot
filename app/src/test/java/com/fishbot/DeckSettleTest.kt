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

    /**
     * A second tap on the page the deck is already going to.
     *
     * This test used to assert three settles started and two cancelled - that every tap started a
     * new settle from wherever the page had got to. That was the bug, not the fix: dropping the
     * running step and starting again from 40% of the way made the page stutter and made the move
     * last longer than the one tap that asked for it. A tap on the destination of the move that is
     * already running is the same move, so it is dropped and counted instead.
     */
    @Test
    fun aSecondTapOnTheSamePageIsTheSameMove() {
        val d = deck()
        d.open()
        assertTrue(d.settlingNow)
        d.open()
        d.open()
        assertEquals("only one settle may be running", 1, if (d.settlingNow) 1 else 0)
        assertEquals("one tap started the move", 1, d.settlesStarted)
        assertEquals("no settle was restarted", 0, d.settlesCancelled)
        assertEquals("the repeats were dropped", 2, d.settlesIgnored)
    }

    /**
     * A finger on a page that is moving.
     *
     * This test used to assert that the settle stops the moment a finger lands. That was the bug:
     * a tap - a finger that lands and lifts without dragging - cancelled the move and started
     * nothing, so the deck stood half way between two pages with nothing running to finish it, and
     * stayed there. A finger that only taps lets the move finish. A finger that drags takes it over
     * from the position the page has reached, which is what the second half of this measures.
     */
    @Test
    fun aFingerThatDragsTakesTheMoveOverWhereItIs() {
        val d = deck()
        // The move is a real-time animation: its clock is the wall clock and its frame re-posts
        // the moment it returns, so idling the looper runs all 260ms of it in one go and there is
        // no position to look at in between. The frames are driven here instead - one frame at
        // zero, then one a third of the way in - so the deck is looked at where the test means it
        // to be, and the failure, when there is one, is about the handover and not about the
        // scheduler.
        val frames = Frames()
        d.frameDriver = frames
        d.open()
        assertTrue(d.settlingNow)
        frames.step(0)
        assertTrue("the move is still running", d.settlingNow)
        frames.step(100)
        assertTrue("the move is still running a third of the way in", d.settlingNow)
        assertEquals("one page is 260ms, so a third of the way in is where this frame lands", 1, d.settlesStarted)
        val t = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 200f, 900f, 0)
        d.onInterceptTouchEvent(down)
        assertTrue("a finger landing does not cancel the move", d.settlingNow)
        assertEquals(0, d.settlesCancelled)
        val reached = d.pos
        assertTrue("the move is under way", reached > 0.1f && reached < 0.9f)
        // The same finger now drags: the move stops here and the page follows the finger from
        // where it actually is, not from where it was when the finger landed - so the handover
        // itself does not move the page at all, however far the finger had travelled to get here.
        val claim = MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, 300f, 900f, 0)
        d.onInterceptTouchEvent(claim)
        d.onTouchEvent(claim)
        assertFalse("a drag takes the move over", d.settlingNow)
        assertEquals(1, d.settlesCancelled)
        assertEquals("the handover does not move the page", reached, d.pos, 0.02f)
        // And from there it is the finger's own distance, 1:1.
        val drag = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_MOVE, 400f, 900f, 0)
        d.onInterceptTouchEvent(drag)
        d.onTouchEvent(drag)
        assertEquals("the page follows the finger from where it was", reached + 100f / 1080f, d.pos, 0.02f)
        claim.recycle()
        drag.recycle()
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
    /**
     * A clock and a frame post the test owns, so a move can be looked at between frames.
     *
     * [step] runs exactly one frame of the move at [ms] into it, which is what the app's own frame
     * callback would do at that moment.
     */
    private class Frames : com.fishbot.ui.PageDeck.FrameDriver {
        private var nowMs = 0L
        private var next: Runnable? = null

        override fun now(): Long = nowMs * 1_000_000L

        override fun post(next: Runnable) {
            this.next = next
        }

        fun step(ms: Long) {
            nowMs = ms
            next?.run()
        }
    }
}
