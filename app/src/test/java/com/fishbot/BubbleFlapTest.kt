package com.fishbot

import com.fishbot.capture.VisibilitySettle
import com.fishbot.capture.bubbleVisibleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bubble does not blink while he sits on the game doing nothing.
 *
 * Every window state change is reported, ours included - the bubble's own window, the marker layer, a
 * system dialog - so a single report saying "ours" is not evidence that he opened the app. The capture half
 * of the visibility decision was settled and the foreground half was not, which is the half he watched
 * flash.
 */
class BubbleFlapTest {

    private companion object {
        const val OURS = "com.fishbot"
        const val GAME = "com.igg.android.castleclasharb"
    }

    @Test
    fun theGameInFrontKeepsTheBubbleUp() {
        assertEquals(true, bubbleVisibleFor(GAME, OURS))
    }

    @Test
    fun ourOwnAppPutsItAway() {
        assertEquals("the app itself is not the game", false, bubbleVisibleFor(OURS, OURS))
        assertEquals("nor is a sub-process of it", false, bubbleVisibleFor("$OURS:remote", OURS))
        assertEquals(false, bubbleVisibleFor("$OURS.overlay", OURS))
    }

    @Test
    fun aBlankReportIsNoAnswer() {
        assertNull("the service not saying where he is must not hide anything", bubbleVisibleFor("", OURS))
        assertNull(bubbleVisibleFor("   ", OURS))
    }

    @Test
    fun anotherAppKeepsItUp() {
        // The launcher, the recents screen and any other app are all "outside", so the bubble is there.
        assertEquals(true, bubbleVisibleFor("com.android.launcher3", OURS))
        assertTrue(bubbleVisibleFor("com.android.dialer", OURS) == true)
    }

    @Test
    fun aReportThatFlipsBackMovesNothing() {
        // This is the blink, in the smallest form: the game, then a stray report of our own window 200ms
        // later, then the game again. The settle has to refuse every one of them.
        val settle = VisibilitySettle(settleMs = 1_000L)
        assertFalse("the first answer only primes it", settle.shouldAct(true, 1_000L))
        assertFalse("the stray one is a change, and a change never acts", settle.shouldAct(false, 1_200L))
        assertFalse("back to the game inside the settle", settle.shouldAct(true, 1_400L))
        assertFalse("still inside the settle from the last change", settle.shouldAct(true, 2_000L))
        assertTrue("and only a state that held for a second is acted on", settle.shouldAct(true, 2_500L))
    }

    @Test
    fun aRealChangeIsStillFollowed() {
        val settle = VisibilitySettle(settleMs = 1_000L)
        settle.shouldAct(true, 1_000L)
        assertFalse(settle.shouldAct(false, 1_400L))
        assertFalse(settle.shouldAct(false, 2_000L))
        assertTrue("he really did open the app, and the bubble follows after a second", settle.shouldAct(false, 2_500L))
    }
}
