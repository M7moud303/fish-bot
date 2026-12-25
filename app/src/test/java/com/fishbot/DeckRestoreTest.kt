package com.fishbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

/**
 * The deck survives a rebuilt window.
 *
 * The assertion is on the deck's target, not only on its page: a restore that sets the position
 * but leaves a settle travelling reads right for one frame and then carries the page away, and
 * `currentPage` is correct at that moment. `settleTarget` is null only when nothing is going to
 * move, so that is the thing to check.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckRestoreTest {

    /**
     * A bounded idle, never an unbounded one: a page with a reposting runnable makes an unbounded
     * idle run forever, which is how a test hangs on any box rather than failing.
     */
    private fun settle() = ShadowLooper.getShadowMainLooper().idleFor(Duration.ofMillis(300))

    private fun deckOf() = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
        .setup().get().also {
            settle()
            it.buildEventsPageForTest()
            settle()
        }

    @Test
    fun restorePutsTheDeckOnThePageAndLeavesNothingTravelling() {
        com.fishbot.ui.PageTransition.enabled = false
        val deck = deckOf().deckForTest()!!
        deck.restore(1)
        assertEquals("the deck is on the page it was told", 1, deck.currentPage)
        assertNull("nothing may still be travelling after a restore", deck.settleTarget)
        assertEquals("the position is a page at rest, not a page in a move", 1f, deck.pos, 0.0001f)
    }

    @Test
    fun restoreCannotPutTheDeckPastItsLastPage() {
        com.fishbot.ui.PageTransition.enabled = false
        val deck = deckOf().deckForTest()!!
        deck.restore(99)
        assertEquals(1, deck.currentPage)
        assertNull(deck.settleTarget)
    }

    @Test
    fun aRestorePutsThePagesWhereThePositionSays() {
        com.fishbot.ui.PageTransition.enabled = false
        val deck = deckOf().deckForTest()!!
        deck.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
        )
        deck.layout(0, 0, 1080, 1920)
        deck.restore(1)
        assertEquals("the deck is on settings", 1, deck.currentPage)
        // The pages, not only the number: apply() is what moves them, and a restore that skips it
        // reads as settings while the frame still shows home.
        assertEquals("settings is in front", 0f, deck.getChildAt(1).translationX, 0.5f)
        assertEquals("home is a page to the right", 1080f, deck.getChildAt(0).translationX, 0.5f)
    }

    @Test
    fun aRestoreDropsAPreviewThatWasInFlight() {
        com.fishbot.ui.PageTransition.enabled = false
        val deck = deckOf().deckForTest()!!
        deck.restore(1)
        deck.previewBack(0.5f)
        // The window is rebuilt in the middle of the gesture, and the platform cancels it on the
        // new deck. A preview flag left over from the old one would start a move from a page this
        // deck never showed.
        deck.restore(1)
        deck.previewCancel()
        org.junit.Assert.assertFalse("a cancelled preview from the old window starts no move", deck.settlingNow)
        assertEquals("and the deck stays where it was restored", 1, deck.currentPage)
    }

    @Test
    fun aRecreatedWindowComesBackOnTheSamePage() {
        com.fishbot.ui.PageTransition.enabled = false
        val controller = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup()
        settle()
        controller.get().buildEventsPageForTest()
        settle()
        controller.get().deckForTest()!!.restore(1)

        controller.recreate()
        settle()
        controller.get().buildEventsPageForTest()
        settle()

        val deck = controller.get().deckForTest()!!
        assertEquals("the rebuilt window is on the page it was on", 1, deck.currentPage)
        assertNull(deck.settleTarget)
    }
}
