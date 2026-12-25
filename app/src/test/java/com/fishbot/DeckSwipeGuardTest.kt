package com.fishbot

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.fishbot.ui.DeckPage
import com.fishbot.ui.PageDeck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The deck asks the page whether it owns the horizontal drag before it takes it.
 *
 * A page that owns it - one with a sideways scroller under the thumb - keeps the finger and the deck
 * does not move. A page that does not own it gives the finger to the deck, which follows. Proved on
 * the deck itself, through the touch path the phone uses, with a page that answers the one question:
 * no device, no frames, and no guessing at a dx/dy angle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckSwipeGuardTest {

    /** A page that answers one question, which is the whole of the interface. */
    private class Page(context: Context, var owns: Boolean) : FrameLayout(context), DeckPage {
        override fun ownsHorizontalGesture(): Boolean = owns
    }

    private fun deckWith(page: Page): PageDeck {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val d = PageDeck(a)
        a.setContentView(d)
        d.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        d.layout(0, 0, 1080, 1920)
        d.markReady()
        val slot = d.addPage()
        slot.addView(page, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        // Two pages are the deck's own: the added one is third, so that is where the deck rests.
        d.setProgressForTest(2f)
        return d
    }

    /**
     * A finger landing and then travelling left in [steps] moves: a back drag. Returns whether the
     * deck took the gesture, and where it stood after the last move.
     *
     * The two questions are answered by two different methods, which is how the framework delivers
     * them: the deck decides whether the drag is its own in onInterceptTouchEvent, and once it has
     * claimed the gesture every later move arrives at onTouchEvent, which is where the page is
     * actually moved. A test that only intercepts proves the decision and nothing about the travel.
     */
    private fun drag(d: PageDeck, vararg steps: Float): Pair<Boolean, Float> {
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 500f, 900f, 0)
        d.onInterceptTouchEvent(down)
        down.recycle()
        var claimed = false
        for ((i, x) in steps.withIndex()) {
            val move = MotionEvent.obtain(t, t + 20L * (i + 1), MotionEvent.ACTION_MOVE, x, 900f, 0)
            if (claimed) d.onTouchEvent(move) else claimed = d.onInterceptTouchEvent(move)
            move.recycle()
        }
        return claimed to d.pos
    }

    @Test
    fun aPageThatOwnsTheDragKeepsTheFinger() {
        val d = deckWith(Page(RuntimeEnvironment.application, owns = true))
        val (claimed, after) = drag(d, 300f, 100f)
        assertFalse("the page scrolls sideways itself, so the deck must not take the drag", claimed)
        assertEquals("and the deck does not move", 2f, after, 0.0001f)
    }

    @Test
    fun aPageThatDoesNotOwnTheDragGivesItToTheDeck() {
        val d = deckWith(Page(RuntimeEnvironment.application, owns = false))
        // The finger landed at 500 and the last move is at 100: 400px left, which at 1080 wide is
        // 0.37 of a page, so the deck ends at 2 - 0.37 and not somewhere near it. Nothing was
        // settling when the drag began, so the whole travel counts, slop included.
        val (claimed, after) = drag(d, 300f, 100f)
        assertTrue("nothing in the page scrolls sideways, so the deck owns the drag", claimed)
        assertEquals("and the deck travels 1:1 with the finger", 2f - 400f / 1080f, after, 0.001f)
    }
}
