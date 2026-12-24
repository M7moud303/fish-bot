package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The settings page with the way back on it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsTest {

    @Test
    fun settings() {
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.AppBackdrop.hue = 206f
        // متقدم open, so every row on the page is in the picture.
        org.robolectric.RuntimeEnvironment.getApplication()
            .getSharedPreferences("settings_page", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("advanced_open", true).apply()
        val a = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).setup().get()
        val back = a.findViewById<android.view.View>(com.fishbot.R.id.backRow)
        println("BACKROW=" + back + " visible=" + back?.visibility + " h=" + back?.height)
        val sv = a.findViewById<android.widget.ScrollView>(com.fishbot.R.id.mainScrollView)
        val col = sv?.getChildAt(0) as? android.widget.LinearLayout
        println("COLUMN children=" + col?.childCount + " first=" + col?.getChildAt(0)?.javaClass?.simpleName)
        val dm = a.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("v158-settings-open.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
