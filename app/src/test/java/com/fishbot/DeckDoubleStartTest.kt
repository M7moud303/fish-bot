package com.fishbot

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * The deck under a hand that does not wait for it: a tap that lands while the page is moving, a
 * second tap on the same page, a drag back from a page that has another one above it, a page torn
 * out from under a running move, and a diagonal drag that belongs to the list rather than the deck.
 *
 * Each of these is a state the deck used to be able to reach and stay in; the numbers are in the
 * comments next to the assertion that changed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckDoubleStartTest {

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

    private fun looper() = Shadows.shadowOf(android.os.Looper.getMainLooper())

    /** Hands the main looper one frame every 16ms of real time, the way a device does. */
    private fun frames(n: Int) {
        repeat(n) {
            Thread.sleep(16)
            looper().runOneTask()
        }
    }

    private fun settleToRest(d: com.fishbot.ui.PageDeck, limit: Int = 240) {
        var n = 0
        while (d.settlingNow && n < limit) {
            Thread.sleep(16)
            looper().runOneTask()
            n++
        }
    }

    /**
     * Events are dispatched the way the framework dispatches them: while the deck has not claimed
     * the gesture, onInterceptTouchEvent is consulted for every event; once it returns true it has
     * the finger, the framework stops asking it, and everything goes to onTouchEvent. Calling both
     * for every event is not what a device does, and it hides the handover.
     */
    private var claimed = false

    private fun send(d: com.fishbot.ui.PageDeck, action: Int, x: Float, y: Float, at: Long) {
        val e = MotionEvent.obtain(at, at, action, x, y, 0)
        if (!claimed) claimed = d.onInterceptTouchEvent(e)
        d.onTouchEvent(e)
        e.recycle()
    }

    private fun down(d: com.fishbot.ui.PageDeck, x: Float, y: Float) {
        claimed = false
        send(d, MotionEvent.ACTION_DOWN, x, y, android.os.SystemClock.uptimeMillis())
    }

    private fun move(d: com.fishbot.ui.PageDeck, x: Float, y: Float) {
        send(d, MotionEvent.ACTION_MOVE, x, y, android.os.SystemClock.uptimeMillis() + 20)
    }

    private fun up(d: com.fishbot.ui.PageDeck, x: Float, y: Float) {
        send(d, MotionEvent.ACTION_UP, x, y, android.os.SystemClock.uptimeMillis() + 40)
    }

    /**
     * A tap that lands during a move used to stop the settle on ACTION_DOWN and start nothing, so
     * the deck stayed at 0.4 for ever - two pages half on screen and no move running to finish it.
     */
    @Test
    fun aTapDuringTheMoveFinishesIt() {
        val d = deck()
        d.open()
        frames(4)
        val halfWay = d.pos
        assertTrue("the move is running", d.settlingNow)
        assertTrue("and it is half way", halfWay > 0.05f && halfWay < 0.95f)
        down(d, 500f, 900f)
        up(d, 500f, 900f)
        assertTrue("a tap does not cancel the move", d.settlingNow)
        settleToRest(d)
        assertEquals("the page arrives where it was going", 1f, d.pos, 0.001f)
        assertFalse("and nothing is left running", d.settlingNow)
    }

    /**
     * A second tap on the page the deck is already going to restarted the settle from wherever the
     * page had got to: three taps started three settles and cancelled two of them.
     */
    @Test
    fun aSecondTapOnTheSamePageIsTheSameMove() {
        val d = deck()
        d.open()
        frames(4)
        val before = d.pos
        d.open()
        d.open()
        assertEquals("one move was started", 1, d.settlesStarted)
        assertEquals("nothing was cancelled", 0, d.settlesCancelled)
        assertEquals("both taps were dropped", 2, d.settlesIgnored)
        assertEquals("and the page did not jump", before, d.pos, 0.001f)
        settleToRest(d)
        assertEquals(1f, d.pos, 0.001f)
    }

    /**
     * Letting go of a drag back added one page whatever the direction, so on a page that has
     * another one above it the drag went deeper instead of back - and from the tree page, with
     * nothing above it, the swipe back did nothing at all.
     */
    @Test
    fun aBackDragFromAPageWithOneAboveGoesBack() {
        val d = deck()
        d.addPage()
        d.setProgressForTest(2f)
        assertEquals("the deck is on the page above settings", 2, d.currentPage)
        down(d, 800f, 900f)
        // A finger arrives as a stream of moves, not as one jump: measured the same way. 500px to
        // the left is 46% of a page - past the 35% threshold, so it commits.
        for (x in listOf(700f, 600f, 500f, 400f, 300f)) move(d, x, 900f)
        up(d, 300f, 900f)
        settleToRest(d)
        assertEquals("the drag goes back, not deeper", 1f, d.pos, 0.001f)
    }

    /**
     * A flick has to take less time than a careful drag, or the deck ignores the hand.
     *
     * The settle used to be distance alone: 60ms plus 200ms a page, so a full page took 260ms
     * however hard he threw it, and the release speed only changed the shape of the curve inside
     * that fixed window.
     */
    @Test
    fun aFlickSettlesFasterThanACarefulDrag() {
        val careful = com.fishbot.ui.PageDeck.settleMs(1f, 0f, 1080f)
        val flick = com.fishbot.ui.PageDeck.settleMs(1f, 12000f, 1080f)
        val violent = com.fishbot.ui.PageDeck.settleMs(1f, 99000f, 1080f)
        assertEquals("a careful release takes the whole beat", 260L, careful)
        assertTrue("a hard flick takes less: " + flick, flick < careful)
        assertEquals("and a violent one still moves rather than jumps", 143L, violent)
        assertEquals("a quarter page is quicker than a whole one", true,
            com.fishbot.ui.PageDeck.settleMs(0.25f, 0f, 1080f) < careful)
    }

    /**
     * The cap on the release curve is the curve's own boundary, not a round number.
     *
     * At the cap the page lands at the same moment the curve reaches it, so nothing is held; a
     * faster start would pass the page and wait for the clock. The cap was 2.2, a third below that
     * boundary, so a hard flick was braked at the start and then took the same 260ms anyway.
     */
    @Test
    fun theFastestReleaseCurveNeverPassesThePageItIsGoingTo() {
        val ms = com.fishbot.ui.PageDeck.settleMs(1f, 0f, 1080f)
        val cap = com.fishbot.ui.PageDeck.maxSlope(1f, ms)
        var atCap = 0.0
        var pastCap = 0.0
        var u = 0.0
        while (u <= 1.0) {
            atCap = Math.max(atCap, com.fishbot.ui.PageDeck.curveAt(0f, 1f, cap, ms, u))
            pastCap = Math.max(pastCap, com.fishbot.ui.PageDeck.curveAt(0f, 1f, cap * 1.5, ms, u))
            u += 0.01
        }
        assertTrue("at the cap the page is never passed: " + atCap, atCap <= 1.0001)
        assertTrue("past the cap it would be: " + pastCap, pastCap > 1.0)
    }

    /**
     * The back gesture's own position: a page's worth of travel, and nothing past the bottom page.
     *
     * This is what the platform's predictive back feeds the deck frame by frame. It never says how
     * far the finger is in pixels, so the deck's position is the progress itself.
     */
    @Test
    fun aBackGestureMovesTheDeckByItsOwnProgress() {
        assertEquals("half way from the tree page", 1.5f, com.fishbot.ui.PageDeck.previewPos(2, 0.5f), 0.001f)
        assertEquals("a committed gesture leaves the page it began on", 1f, com.fishbot.ui.PageDeck.previewPos(2, 1f), 0.001f)
        assertEquals("nothing past the commit moves it further", 1f, com.fishbot.ui.PageDeck.previewPos(2, 1.7f), 0.001f)
        assertEquals("a gesture from home has nowhere to go", 0f, com.fishbot.ui.PageDeck.previewPos(0, 0.5f), 0.001f)
        assertEquals("a negative progress is no progress", 2f, com.fishbot.ui.PageDeck.previewPos(2, -0.2f), 0.001f)
    }

    /**
     * A full back swipe must still read as a deck that has left home, or the commit takes the exit.
     *
     * At progress 1 from settings the deck would sit at pos 0 - home - with nothing left to settle.
     * The host asks "is the deck off home" (currentPage > 0 || progress > 0f) to decide between
     * closing the deck and asking for a second press to exit, so that answer has to stay true for
     * the whole gesture: otherwise the commit asks him to press again, the deck is left where the
     * finger let go, and the preview flag stays set - which refuses every drag after it.
     */
    @Test
    fun aPreviewThatReachesTheCommitStillReadsAsOffHome() {
        val d = deck()
        d.setProgressForTest(1f)
        assertEquals("the deck starts on settings", 1, d.currentPage)
        d.previewBack(1f)
        assertTrue(
            "the host must still see the deck as off home: page " + d.currentPage + ", progress " + d.progress,
            d.currentPage > 0 || d.progress > 0f
        )
        d.close()
        settleToRest(d)
        assertEquals("and the commit lands on home", 0f, d.pos, 0.001f)
    }

    /**
     * The landing decision as a function of the drag alone - the specification, without a gesture.
     *
     * This is the case that took three wrong explanations to find: a back drag was measured in the
     * forward frame, where a negative velocity means "the hand is pulling back, do not commit", so
     * a leftward flick - the one gesture that asks to go back - cancelled itself and the page
     * sprang forward. A back swipe only worked if the finger dragged slowly and stopped dead.
     */
    @Test
    fun aReleaseIsDecidedByDirectionDistanceAndThrow() {
        // The platform's minimum fling velocity at this density, passed in so the function is pure.
        val min = 150f
        val short = 0.185f // under the 35% threshold, over the 15% a flick needs
        // A back flick: committed by the throw alone.
        assertEquals(0f, com.fishbot.ui.PageDeck.releaseTarget(1f, 1f - short, -6000f, 2, min), 0.001f)
        // The same drag with the hand flicking the other way: cancelled.
        assertEquals(1f, com.fishbot.ui.PageDeck.releaseTarget(1f, 1f - short, 6000f, 2, min), 0.001f)
        // No throw at all: the threshold decides, and 18.5% is not past it.
        assertEquals(1f, com.fishbot.ui.PageDeck.releaseTarget(1f, 1f - short, 0f, 2, min), 0.001f)
        // A slow drag carried past the threshold goes back.
        assertEquals(0f, com.fishbot.ui.PageDeck.releaseTarget(1f, 1f - 0.46f, 0f, 2, min), 0.001f)
        // The forward direction, the same three ways.
        assertEquals(1f, com.fishbot.ui.PageDeck.releaseTarget(0f, short, 6000f, 2, min), 0.001f)
        assertEquals(0f, com.fishbot.ui.PageDeck.releaseTarget(0f, short, 0f, 2, min), 0.001f)
        // And it can never land outside the stack.
        assertEquals(0f, com.fishbot.ui.PageDeck.releaseTarget(0f, -0.2f, -6000f, 2, min), 0.001f)
        assertEquals(2f, com.fishbot.ui.PageDeck.releaseTarget(2f, 2.2f, 6000f, 2, min), 0.001f)
    }

    /**
     * The wiring, end to end: a real event stream, the platform's own velocity tracker, the release
     * function, the settle. This is the part that broke once and the part the pure-function test
     * cannot cover - it starts at MotionEvent and ends at the page the deck came to rest on.
     *
     * 260px of a 1080px page is 24%: not past the 35% threshold, so distance alone would spring
     * back. The events are 20ms apart, so the tracker reports about 13,000px/s and the throw
     * commits it. Robolectric's VelocityTracker is a real estimate (LegacyVelocityTrackerStrategy,
     * 200ms horizon, 10ms minimum), not a constant zero.
     */
    @Test
    fun aBackFlickCommitsOnItsSpeedAlone() {
        val d = deck()
        d.setProgressForTest(1f)
        assertEquals("the deck is on settings", 1, d.currentPage)
        down(d, 800f, 900f)
        move(d, 540f, 900f)
        up(d, 540f, 900f)
        settleToRest(d)
        assertEquals("the throw carried it back, not the distance", 0f, d.pos, 0.001f)
    }

    /** The same wiring the other way: a short throw forward opens the page above. */
    @Test
    fun aForwardFlickCommitsOnItsSpeedAlone() {
        val d = deck()
        down(d, 200f, 900f)
        move(d, 460f, 900f)
        up(d, 460f, 900f)
        settleToRest(d)
        assertEquals("the throw carried it in", 1f, d.pos, 0.001f)
    }

    /** The page a running move is travelling to was torn out of the window, mid-move. */
    @Test
    fun aPageTheMoveIsHeadingForIsNotTornDown() {
        val d = deck()
        d.addPage()
        d.setProgressForTest(1f)
        d.open()
        frames(3)
        val moving = d.pos
        assertTrue("the move is under way", moving > 1.02f)
        d.removePagesAbove(1)
        assertEquals("the page is still there", 3, d.childCount)
        assertTrue("the deck did not snap back to where the move started", d.pos >= moving)
        settleToRest(d)
        assertEquals("and it arrives", 2f, d.pos, 0.001f)
    }

    /**
     * A page the deck drops used to be only removed from the window: whatever it had built stayed
     * alive. A gallery page is the expensive one - two loader threads and a back callback each time
     * - so the drop has to reach the page, once, however many times the trim is asked for.
     */
    @Test
    fun aDroppedPageIsShutDownOnce() {
        val d = deck()
        var dropped = 0
        d.addPage { dropped++ }
        d.addPage { dropped++ }
        assertEquals("nothing is dropped by adding a page", 0, dropped)
        d.removePagesAbove(1)
        assertEquals("both pages above settings are dropped", 2, dropped)
        d.removePagesAbove(1)
        assertEquals("and trimming again drops nothing twice", 2, dropped)
    }

    /** The page a move is heading for is kept, so its drop hook must not run either. */
    @Test
    fun aPageAMoveIsHeadingForIsNotShutDown() {
        val d = deck()
        var dropped = 0
        d.addPage { dropped++ }
        d.setProgressForTest(1f)
        d.open()
        frames(3)
        d.removePagesAbove(1)
        assertEquals("the page the move is heading for is still on the deck", 0, dropped)
        settleToRest(d)
        assertEquals("and the deck lands on it", 2, d.currentPage)
        assertEquals("still not dropped", 0, dropped)
    }

    /**
     * A drag 40px across and 30px down is a diagonal scroll. The deck used to take it as soon as
     * sideways beat vertical by one pixel, cancelling the list's scroll and moving the page.
     */
    @Test
    fun aDiagonalDragScrollsThePage() {
        val d = deck()
        down(d, 500f, 900f)
        // 40px across, 30px down: a list scroll that leans. The deck needs 30 * 1.4 = 42px across
        // before it takes the finger, so this stays with the list.
        move(d, 540f, 870f)
        assertEquals("a diagonal drag is not a page move", 0f, d.progress, 0.001f)
        // 60px across and 70px down is the other way round: the list's, not the deck's.
        move(d, 560f, 830f)
        assertEquals("and it is still the list's", 0f, d.progress, 0.001f)
        // A drag that is genuinely sideways still moves the page, from the next frame on.
        down(d, 500f, 900f)
        move(d, 700f, 910f)
        move(d, 800f, 912f)
        assertTrue("a sideways drag still moves the page", d.progress > 0.05f)
    }
}
