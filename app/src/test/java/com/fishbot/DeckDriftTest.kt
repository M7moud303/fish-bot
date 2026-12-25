package com.fishbot

import android.view.ViewGroup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Fifty moves in one session: does the lag grow?
 *
 * Each iteration is one forward move - home to settings - and one back, which is the only move the
 * deck makes now that a sub-page is a window of its own. The first and the last are reported side by
 * side, together with what the deck is holding at the end - a page kept in the deck, or a listener
 * added per move, is what would make the last move slower than the first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckDriftTest {

    private fun step(deck: com.fishbot.ui.PageDeck, looper: org.robolectric.shadows.ShadowLooper): Long {
        val start = System.nanoTime()
        var frames = 0
        while (deck.settlingNow && frames < 240) {
            Thread.sleep(16)
            looper.runOneTask()
            frames++
        }
        return (System.nanoTime() - start) / 1_000_000L
    }

    @Test
    fun fiftyMovesDoNotGetSlower() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        a.buildEventsPageForTest()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(dm.widthPixels, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(dm.heightPixels, android.view.View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val deck = (a.window.decorView.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
            as? com.fishbot.ui.PageDeck) ?: error("no deck")
        deck.setProgressForTest(0f)
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())

        var firstForward = -1L
        var firstBack = -1L
        var lastForward = -1L
        var lastBack = -1L
        for (i in 1..50) {
            deck.open()
            val forward = step(deck, looper)
            deck.close()
            val back = step(deck, looper)
            // Back on home, ready for the next one.
            deck.setProgressForTest(0f)
            ShadowLooper.idleMainLooper()
            if (i == 1) { firstForward = forward; firstBack = back }
            if (i == 50) { lastForward = forward; lastBack = back }
        }
        println(
            "DRIFT first=${firstForward}ms/${firstBack}ms last=${lastForward}ms/${lastBack}ms " +
                "deckChildren=${deck.childCount}"
        )
    }
}
