package com.fishbot

import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.fishbot.render.Render

/** The deck on its own, with two plain children: if this hangs, the deck is the cause. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckAloneTest {
    private fun mark(m: String) = Render.file("deck-alone.txt").appendText(m + "\n")

    @Test
    fun alone() {
        mark("start")
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().get()
        mark("activity")
        val deck = com.fishbot.ui.PageDeck(a)
        val one = View(a).apply { setBackgroundColor(0xFF101010.toInt()) }
        val two = View(a).apply { setBackgroundColor(0xFF202020.toInt()) }
        deck.homeSlot.addView(one, android.view.ViewGroup.LayoutParams(1080, 2000))
        deck.settingsSlot.addView(two, android.view.ViewGroup.LayoutParams(1080, 2000))
        deck.markReady()
        mark("children")
        deck.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY)
        )
        mark("measured")
        deck.layout(0, 0, 1080, 2000)
        mark("laid out")
        deck.setProgressForTest(0.5f)
        mark("progress")
    }

}
