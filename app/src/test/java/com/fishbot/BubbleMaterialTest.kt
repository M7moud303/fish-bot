package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The bubble is dark whatever the page theme is, and it does not move the theme to get there.
 *
 * Surface is process-wide and the service shares the process, so a bubble that set the flag would
 * turn every page behind it night and leave it there. This test draws the bubble's material in both
 * themes and checks two things: the pixel is dark, and Surface.day is exactly what it was before.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BubbleMaterialTest {

    private fun centreLuma(day: Boolean): Pair<Double, Boolean> {
        com.fishbot.ui.Surface.applyTheme(day)
        val context = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        val before = com.fishbot.ui.Surface.day
        val drawable = com.fishbot.ui.Surface.bubblePanel(context)
        val bmp = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 120, 60)
        drawable.draw(Canvas(bmp))
        val p = bmp.getPixel(60, 30)
        val luma = 0.2126 * android.graphics.Color.red(p) +
            0.7152 * android.graphics.Color.green(p) +
            0.0722 * android.graphics.Color.blue(p)
        val unchanged = com.fishbot.ui.Surface.day == before
        bmp.recycle()
        return luma to unchanged
    }

    @Test
    fun theBubbleIsDarkInDaylightAndThePageThemeIsUntouched() {
        val (luma, unchanged) = centreLuma(true)
        assertTrue("the bubble's panel must stay dark in daylight, luma was $luma", luma < 60.0)
        assertTrue("the bubble must not change the process theme", unchanged)
        assertTrue("the page theme is still day", com.fishbot.ui.Surface.day)
    }

    @Test
    fun theBubbleIsDarkAtNightToo() {
        val (luma, unchanged) = centreLuma(false)
        assertTrue("the bubble's panel is dark at night, luma was $luma", luma < 60.0)
        assertTrue(unchanged)
        assertEquals(false, com.fishbot.ui.Surface.day)
    }
}
