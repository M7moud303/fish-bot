package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import com.fishbot.render.Render

/**
 * The pre-release list, as far as it can be answered without a phone.
 *
 * Opening a page many times must leave one page, not a stack of them; back must land on home; the
 * deck must come to rest where it is told.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PreReleaseTest {

    private fun home(): com.fishbot.ui.HomeActivity {
        com.fishbot.ui.PageTransition.enabled = false
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        a.window.decorView.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        a.window.decorView.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return a
    }

    private fun deckOf(a: android.app.Activity): com.fishbot.ui.PageDeck? =
        (a.window.decorView.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
            as? com.fishbot.ui.PageDeck)

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        java.io.FileOutputStream(java.io.File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

            /**
     * Rotation and restore cannot be answered here: Robolectric refuses to recreate an activity it
     * has already set up, and a recreate it does allow does not run the real configuration path.
     * Left ignored rather than turned into a passing test that proves nothing.
     */
    @org.junit.Ignore("needs a device: the harness cannot rotate an activity it has already set up")
    @Test
    fun thePageSurvivesBeingRecreated() {
        val a = home()
        val c = org.robolectric.android.controller.ActivityController.of(a)
        c.recreate()
        ShadowLooper.idleMainLooper()
        shot(a.window.decorView, Render.path("prerelease-recreated.png"))
    }
}
