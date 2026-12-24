package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/**
 * The card's glass with rows behind it.
 *
 * He asked for the list to run under the card and for the card to be see-through, so the rows go by
 * blurred behind it. That cannot be argued: the picture has to show the card's interior carrying the
 * shape of the rows instead of a flat field. This draws home at rest and then scrolled so two rows
 * sit behind the card, from the same code the phone runs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotGlassTest {

    private fun findScroll(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun shot(v: View, name: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(Render.path(name))).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SHOT " + Render.path(name))
    }

    private fun seedEvents(count: Int) {
        val dir = File(RuntimeEnvironment.getApplication().filesDir, "window").apply { mkdirs() }
        for (i in 1..count) {
            File(dir, "ev$i.json").writeText("""{"name":"حدث $i"}""")
        }
    }

    @Test
    fun rowsBehindTheCard() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        // The glass is the thing being photographed, so the capture path stays on: this is the one
        // render where the harness must not fall back to the flat plate.
        com.fishbot.ui.CardBlur.enabled = true
        seedEvents(6)

        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val dm = a.resources.displayMetrics
        val decor = a.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val sv = findScroll(decor)
        // Where the card's bottom edge is, in the list's own coordinates.
        val d = dm.density
        val cardBottomDp = 24 + 12 + 28 + 84
        println("GLASS scroll=${sv?.let { it.scrollY }} cardBottom=${cardBottomDp}dp rows=${sv?.childCount}")

        com.fishbot.ui.CardBlur.forceCapture(a)
        shot(decor, "glass-rest.png")

        // Two rows behind the card: a row is 84dp with a 12dp gap, so 240dp of scroll puts one row
        // across the card's upper half and the next across its lower half.
        sv?.scrollTo(0, (240 * d).toInt())
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        println("GLASS scrolled to=${sv?.scrollY}")
        com.fishbot.ui.CardBlur.forceCapture(a)
        shot(decor, "glass-rows-behind-card.png")
    }
}
