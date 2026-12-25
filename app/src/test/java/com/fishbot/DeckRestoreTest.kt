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

    private fun deckOf() = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java)
        .setup().get().also {
            ShadowLooper.idleMainLooper()
            it.buildSettingsForTest()
            ShadowLooper.idleMainLooper()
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
    fun aRecreatedWindowComesBackOnTheSamePage() {
        com.fishbot.ui.PageTransition.enabled = false
        val controller = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup()
        ShadowLooper.idleMainLooper()
        controller.get().buildSettingsForTest()
        ShadowLooper.idleMainLooper()
        controller.get().deckForTest()!!.restore(1)

        controller.recreate()
        ShadowLooper.idleMainLooper()
        controller.get().buildSettingsForTest()
        ShadowLooper.idleMainLooper()

        val deck = controller.get().deckForTest()!!
        assertEquals("the rebuilt window is on the page it was on", 1, deck.currentPage)
        assertNull(deck.settleTarget)
    }
}
