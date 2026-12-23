package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas

/**
 * The page behind a dialog, blurred hard enough that nothing on it can be read through the card.
 *
 * A translucent card over live rows is what he could not tell apart: the rows and the settings row
 * showed straight through the dialog and the two layers read as one. Dimming alone only makes the
 * page darker - the shapes stay legible. So the page is drawn once into a small bitmap, blurred, and
 * that becomes the backdrop of the dialog window: the real page, blurred, in place.
 *
 * Once per dialog opening, at a fraction of the screen size: no per-frame cost, and nothing runs
 * while capture is on. On the phone it is one draw plus three passes over a small buffer.
 */
object DialogField {

    /** Small enough to blur in a millisecond, large enough that the upscale stays smooth. */
    private const val SCALE = 0.22f

    /** How dark the blurred page is left under the card. */
    private const val DIM = 0x66

    /**
     * Blur radius in the small bitmap's pixels. Three passes of 6 is water glass: what is behind
     * reads as shapes you can see but not read, instead of a grey field.
     */
    private const val RADIUS = 10

    /**
     * The page under this context, blurred, dimmed, ready to sit behind a dialog. Null when the
     * page has not been laid out yet, and then the caller falls back to a plain dark scrim.
     */
    fun blurred(context: Context): Bitmap? {
        val activity = activity(context) ?: return null
        val decor = activity.window?.decorView ?: return null
        val w = decor.width
        val h = decor.height
        if (w <= 0 || h <= 0) return null
        val sw = (w * SCALE).toInt().coerceAtLeast(1)
        val sh = (h * SCALE).toInt().coerceAtLeast(1)
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(small)
            canvas.scale(sw.toFloat() / w, sh.toFloat() / h)
            decor.draw(canvas)
        } catch (e: Throwable) {
            small.recycle()
            return null
        }
        boxBlur(small, RADIUS)
        // Dimmed after the blur, so the card keeps the same contrast it has on every other surface.
        Canvas(small).drawColor((DIM shl 24))
        return small
    }

    /** The activity behind a context, unwrapping the wrappers a dialog or a themed context adds. */
    private fun activity(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return c as? Activity
    }

    /** Three box passes: cheap, no libraries, and it reads as a real blur at this size. */
    private fun boxBlur(bitmap: Bitmap, radius: Int) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 2 || h < 2 || radius < 1) return
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)
        repeat(3) {
            blurPass(pixels, temp, w, h, radius, horizontal = true)
            blurPass(temp, pixels, w, h, radius, horizontal = false)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
        val span = radius * 2 + 1
        val outer = if (horizontal) h else w
        val inner = if (horizontal) w else h
        for (o in 0 until outer) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val x = i.coerceIn(0, inner - 1)
                val p = src[if (horizontal) o * w + x else x * w + o]
                a += p ushr 24 and 0xFF
                r += p ushr 16 and 0xFF
                g += p ushr 8 and 0xFF
                b += p and 0xFF
            }
            for (i in 0 until inner) {
                dst[if (horizontal) o * w + i else i * w + o] =
                    (a / span shl 24) or (r / span shl 16) or (g / span shl 8) or (b / span)
                val outX = (i - radius).coerceIn(0, inner - 1)
                val inX = (i + radius + 1).coerceIn(0, inner - 1)
                val pOut = src[if (horizontal) o * w + outX else outX * w + o]
                val pIn = src[if (horizontal) o * w + inX else inX * w + o]
                a += (pIn ushr 24 and 0xFF) - (pOut ushr 24 and 0xFF)
                r += (pIn ushr 16 and 0xFF) - (pOut ushr 16 and 0xFF)
                g += (pIn ushr 8 and 0xFF) - (pOut ushr 8 and 0xFF)
                b += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }
}
