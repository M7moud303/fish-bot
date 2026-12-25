package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import com.fishbot.render.Render

/**
 * A third page in the stack, rendered mid-drag. The deck's whole point is that any page can be the
 * next one, so this puts a page above settings and photographs the move at half way.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckStackTest {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        java.io.FileOutputStream(java.io.File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aThirdPageMovesWithTheSameDeck() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        a.buildEventsPageForTest()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val deck = (a.window.decorView.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
            as? com.fishbot.ui.PageDeck) ?: error("no deck")
        val third = deck.addPage()
        third.addView(TextView(a).apply {
            text = "الصفحة الثالثة"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 28f
            gravity = android.view.Gravity.CENTER
        }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        assertEquals("a third page can be added", true, deck.canGoDeeper)
        deck.setProgressForTest(1f)
        assertEquals("settings is the page the deck is on", 1, deck.currentPage)
        deck.setProgressForTest(1.5f)
        assertEquals("half way between settings and the third page", 1, deck.currentPage)
        assertEquals(0.5f, deck.progress, 0.001f)
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        shot(a.window.decorView, Render.path("deck-stack-half.png"))
        deck.setProgressForTest(2f)
        assertEquals("the third page is the top", 2, deck.currentPage)
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        shot(a.window.decorView, Render.path("deck-stack-third.png"))
    }
}
