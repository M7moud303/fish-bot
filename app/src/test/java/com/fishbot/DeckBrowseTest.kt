package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import com.fishbot.render.Render

/** The tree page as a deck page, photographed mid-drag between settings and itself. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckBrowseTest {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        java.io.FileOutputStream(java.io.File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theTreePageMovesWithTheDeck() {
        com.fishbot.ui.AppBackdrop.hue = 226f
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        a.buildSettingsForTest()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        fun layout() {
            a.window.decorView.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        }
        layout()
        val deck = (a.window.decorView.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
            as? com.fishbot.ui.PageDeck) ?: error("no deck")
        deck.setProgressForTest(1f)
        a.openTreePage()
        ShadowLooper.idleMainLooper()
        deck.setProgressForTest(1.5f)
        assertEquals("half way between settings and the tree page", 1, deck.currentPage)
        layout()
        shot(a.window.decorView, Render.path("deck-browse-half.png"))
        deck.setProgressForTest(2f)
        layout()
        shot(a.window.decorView, Render.path("deck-browse-full.png"))
    }
}
