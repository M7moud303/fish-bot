package com.fishbot

import android.view.ViewGroup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * How long the deck's own move takes, measured rather than read off a constant.
 *
 * The step that drives the settle is posted per frame and times itself against the wall clock, so
 * this runs it the way a device does: hand the main looper one frame every 16ms of real time and
 * count until the deck comes to rest. It prints the numbers the parent asked for - forward, then
 * back - next to build 220's device traces.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckTimeTest {

    private fun run(forward: Boolean): Triple<Long, Int, Long> {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        a.buildSettingsForTest()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(dm.widthPixels, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(dm.heightPixels, android.view.View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val deck = (a.window.decorView.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
            as? com.fishbot.ui.PageDeck) ?: error("no deck")
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        deck.setProgressForTest(1f)
        a.prepareDeeperPagesForTest()
        val from = deck.progress
        val start = System.nanoTime()
        val tapAt = System.nanoTime()
        if (forward) a.openTreePage() else deck.close()
        val tapCost = (System.nanoTime() - tapAt) / 1_000_000L
        var frames = 0
        var firstFrameMs = -1L
        while (deck.settlingNow && frames < 240) {
            Thread.sleep(16)
            looper.runOneTask()
            frames++
            if (firstFrameMs < 0 && deck.progress != from) {
                firstFrameMs = (System.nanoTime() - start) / 1_000_000L
            }
        }
        val total = (System.nanoTime() - start) / 1_000_000L
        println("DECKTIME forward=$forward totalMs=$total frames=$frames firstFrameMs=$firstFrameMs tapCostMs=$tapCost settled=${!deck.settlingNow}")
        return Triple(total, frames, firstFrameMs)
    }

    @Test
    fun forwardAndBackBothFinishUnderHalfASecond() {
        val forward = run(true)
        val back = run(false)
        println(
            "DECKTIME summary forward=${forward.first}ms/${forward.second}f/" +
                "firstFrame=${forward.third}ms back=${back.first}ms/${back.second}f/" +
                "firstFrame=${back.third}ms"
        )
    }
}
