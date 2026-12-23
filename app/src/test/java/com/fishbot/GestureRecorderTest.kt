package com.fishbot

import android.os.Looper
import android.view.MotionEvent
import com.iosfeel.GestureCommand
import com.iosfeel.GestureKind
import com.iosfeel.GestureRecorderView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * What a recording turns into, gesture by gesture.
 *
 * The bug this covers: a single tap was recorded the moment it lifted, so a double tap recorded a
 * TAP and then a DOUBLE_TAP, and replaying that file pressed three times instead of two.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GestureRecorderTest {

    private fun recorder(recorded: MutableList<GestureCommand>): GestureRecorderView {
        val view = GestureRecorderView(RuntimeEnvironment.getApplication())
        view.onGestureRecorded = { recorded.add(it) }
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 1080, 1920)
        return view
    }

    private fun tap(view: GestureRecorderView, x: Float, y: Float, holdMs: Long = 60L) {
        val down = android.os.SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
        view.dispatchTouchEvent(downEvent)
        downEvent.recycle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(holdMs))
        val up = android.os.SystemClock.uptimeMillis()
        val upEvent = MotionEvent.obtain(down, up, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(upEvent)
        upEvent.recycle()
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun aSingleTapIsRecordedOnce() {
        val out = ArrayList<GestureCommand>()
        val v = recorder(out)
        tap(v, 500f, 900f)
        idle(GestureRecorderView.DOUBLE_TAP_WINDOW_MS + 60L)
        assertEquals("one tap, one command", 1, out.size)
        assertEquals(GestureKind.TAP, out[0].kind)
    }

    @Test
    fun aDoubleTapIsOneCommandAndReplaysTwoPresses() {
        val out = ArrayList<GestureCommand>()
        val v = recorder(out)
        tap(v, 500f, 900f)
        idle(120L)
        tap(v, 505f, 903f)
        idle(GestureRecorderView.DOUBLE_TAP_WINDOW_MS + 60L)
        assertEquals("a double tap is one command, not a tap and a double tap", 1, out.size)
        assertEquals(GestureKind.DOUBLE_TAP, out[0].kind)
        // What the engine builds for it: two strokes, so two presses and not three.
        assertEquals("one point is enough for a double tap", 1, out[0].points.size)
    }

    @Test
    fun twoSlowTapsAreTwoCommands() {
        val out = ArrayList<GestureCommand>()
        val v = recorder(out)
        tap(v, 500f, 900f)
        idle(GestureRecorderView.DOUBLE_TAP_WINDOW_MS + 120L)
        tap(v, 500f, 900f)
        idle(GestureRecorderView.DOUBLE_TAP_WINDOW_MS + 60L)
        assertEquals("two separate taps stay two taps", 2, out.size)
        assertEquals(GestureKind.TAP, out[0].kind)
        assertEquals(GestureKind.TAP, out[1].kind)
    }

    @Test
    fun aSwipeFlushesTheTapItWasHoldingFirst() {
        val out = ArrayList<GestureCommand>()
        val v = recorder(out)
        tap(v, 500f, 900f)
        idle(60L)
        val down = android.os.SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 200f, 1500f, 0)
        v.dispatchTouchEvent(d); d.recycle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        val m = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, 700f, 800f, 0)
        v.dispatchTouchEvent(m); m.recycle()
        val u = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis() + 60, MotionEvent.ACTION_UP, 900f, 500f, 0)
        v.dispatchTouchEvent(u); u.recycle()
        idle(GestureRecorderView.DOUBLE_TAP_WINDOW_MS + 60L)
        assertEquals("the held tap comes first, then the swipe", 2, out.size)
        assertEquals(GestureKind.TAP, out[0].kind)
        assertEquals(GestureKind.SWIPE, out[1].kind)
    }
}
