package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Measures the corner a drawable actually paints, in the same way he measures a render. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RadiusTest {

    private fun ratio(drawable: android.graphics.drawable.Drawable, w: Int, h: Int): String {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.BLACK)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(c)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        fun lit(x: Int, y: Int): Boolean {
            val p = px[y * w + x]
            return ((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3 > 6
        }
        val top = (0 until h).first { y -> (0 until w).any { x -> lit(x, y) } }
        val lefts = (top until h).map { y -> (0 until w).firstOrNull { x -> lit(x, y) } ?: 9999 }
        val edge = lefts.min()
        val stop = lefts.indexOfFirst { it <= edge + 1 }
        return "h=$h span=$stop ratio=${"%.3f".format(stop.toFloat() / (h - top))}"
    }

    @Test
    fun corners() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = ctx.resources.displayMetrics.density
        println("density=$d")
        println("row(14dp): " + ratio(com.fishbot.ui.Surface.row(ctx), 328, (56 * d).toInt()))
        println("kpi(18dp): " + ratio(com.fishbot.ui.Surface.kpi(ctx), 200, (56 * d).toInt()))
        println("card(22dp): " + ratio(com.fishbot.ui.Surface.card(ctx), 328, (100 * d).toInt()))
        println("control(14dp): " + ratio(com.fishbot.ui.Surface.control(ctx), 120, (44 * d).toInt()))
    }
}
