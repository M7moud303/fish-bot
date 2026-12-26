package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import com.fishbot.render.Render

/** Build 213: the four screens, and the navigation readout as it will look on the phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Shot213Test {

    private fun shot(v: View, path: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(path)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // A shot that cannot fail is worse than no shot: this one says the frame was painted.
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val distinct = px.toHashSet().size
        org.junit.Assert.assertTrue("$path drew only $distinct distinct colours", distinct > 20)

        println("SHOT $path")
    }

    /** Heights and gaps in dp, so the report quotes measured numbers and not intentions. */
    private fun measure(label: String, v: View) {
        val d = v.resources.displayMetrics.density
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val c = v.getChildAt(i)
                val lp = c.layoutParams as? ViewGroup.MarginLayoutParams
                val text = (c as? android.widget.TextView)?.text?.toString()?.take(24) ?: ""
                println(
                    "MEASURE $label[$i] ${c.javaClass.simpleName} h=${(c.height / d).roundToInt()}dp " +
                        "top=${((lp?.topMargin ?: 0) / d).roundToInt()}dp $text"
                )
            }
        }
    }

    private fun seedEvents(count: Int) {
        val dir = File(RuntimeEnvironment.getApplication().filesDir, "window").apply { mkdirs() }
        for (i in 1..count) {
            File(dir, "ev$i.json").writeText("""{"name":"حدث $i"}""")
        }
    }

    @Test
    fun screens() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false

        val home = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(home.window.decorView, Render.path("v213-home.png"))
        measure("home", home.findViewById<ViewGroup>(android.R.id.content))

        val settings = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(settings.window.decorView, Render.path("v213-settings.png"))
        val content = settings.findViewById<android.widget.ScrollView>(R.id.mainScrollView)
            ?.getChildAt(0) as? ViewGroup
        if (content != null) measure("settings", content)

        val gallery = Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).setup().get()
        shot(gallery.window.decorView, Render.path("v213-gallery.png"))

        val i = android.content.Intent(
            RuntimeEnvironment.getApplication(), com.fishbot.ui.BrowseActivity::class.java
        ).putExtra(
            com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_TREE
        )
        val browse = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, i).setup().get()
        shot(browse.window.decorView, Render.path("v213-browse.png"))
    }

    @Test
    fun homeWithEvents() {
        com.fishbot.ui.NavTrace.enabled = false
        com.fishbot.ui.PageTransition.enabled = false
        seedEvents(6)
        val home = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        shot(home.window.decorView, Render.path("v213-home-events.png"))
        val root = home.findViewById<ViewGroup>(android.R.id.content)
        measure("home-events", (root.getChildAt(0) as? ViewGroup) ?: root)
    }

    @Test
    fun readout() {
        com.fishbot.ui.NavTrace.enabled = true
        com.fishbot.ui.PageTransition.enabled = false
        val controller = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create()
        val a = controller.get()
        controller.start()
        com.fishbot.ui.NavTrace.begin(
            "تصفح/LEVEL_TREE", com.fishbot.ui.NavTrace.Source.TAP, 340, "0,0", slide = true
        )
        com.fishbot.ui.NavTrace.onResumed(a)
        com.fishbot.ui.NavReadout.attach(a)
        // Hidden state: only the handle is on the page.
        shot(a.window.decorView, Render.path("v214-readout-hidden.png"))
        // Visible state: a move just finished, so the readout is up.
        com.fishbot.ui.NavReadout.refresh()
        shot(a.window.decorView, Render.path("v214-readout-shown.png"))
    }
}
