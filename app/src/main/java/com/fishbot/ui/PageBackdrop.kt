package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.os.Build

/**
 * The page underneath, blurred once, as the field for the page that opens on top of it.
 *
 * One snapshot and one blur per open: the page below is drawn into a small bitmap, box-blurred and
 * dimmed a little. The cost is one draw plus a few passes over about 15k pixels, paid once when a
 * page opens. Nothing here runs per frame and nothing runs while a page sits idle.
 *
 * If the snapshot cannot be taken, or the device is one we do not blur on, the caller falls back to
 * the plain field: a page never fails to open because of this.
 */
object PageBackdrop {

    private var shot: Bitmap? = null

    /** Bumped whenever the capture changes, so the glass knows to recompose itself. */
    @JvmField
    var generation: Int = 0

    /** The blurred capture itself, for the glass surfaces to sample. */
    fun shot(): Bitmap? = shot

    /** The page width the capture was taken at, so an element can map its own place onto it. */
    @JvmField
    var captureWidth: Int = 0

    /** How long the last blur took, for the record: the capture draw is not part of it. */
    @JvmField
    var lastBlurMs: Double = 0.0

    /** Low-end devices and reduced animations keep the plain field. */
    fun usable(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        if (am?.isLowRamDevice == true) return false
        val scale = try {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        } catch (e: Exception) {
            1f
        }
        return scale > 0f
    }

    /**
     * Take a page image that is already known to be correct (a rendered page, or a frame handed in
     * by a test) and turn it into the blurred field. Same lift and same blur as [capture].
     */
    fun adopt(page: Bitmap, pageWidth: Int): Boolean {
        if (pageWidth <= 0 || page.isRecycled) return false
        return try {
            val smallW = 224
            val smallH = (page.height * smallW / pageWidth).coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(page, smallW, smallH, true)
            val blurStart = System.nanoTime()
            boxBlur(small, 3)
            lastBlurMs = (System.nanoTime() - blurStart) / 1_000_000.0
            lift(small, 2.4f)
            shot = small
            captureWidth = pageWidth
            generation++
            true
        } catch (e: Throwable) {
            false
        }
    }

    /** Take the snapshot of the page that is on screen now. Called before the next page opens. */
    fun capture(activity: Activity): Boolean {
        if (!usable(activity)) return false
        val decor = activity.window.decorView
        val w = decor.width
        val h = decor.height
        if (w <= 0 || h <= 0) return false
        return try {
            captureWidth = w
            val smallW = 224
            val smallH = (h * smallW / w).coerceAtLeast(1)
            val small = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(small))
            val blurStart = System.nanoTime()
            boxBlur(small, 3)
            lastBlurMs = (System.nanoTime() - blurStart) / 1_000_000.0
            // Lift first: the page below is near-black, and a blur of black is black. Lifting the
            // capture keeps the card edges and the gold bar as soft grey shapes under the new page.
            lift(small, 2.4f)
            dim(small, 0.0f)
            shot = small
            generation++
            true
        } catch (e: Throwable) {
            false
        }
    }

    fun clear() {
        shot = null
    }

    /** The field for a page that opened over another one, or null when there is nothing to show. */
    fun field(context: Context): BitmapDrawable? {
        val bmp = shot ?: return null
        if (bmp.isRecycled) return null
        return BitmapDrawable(context.resources, bmp).apply { isFilterBitmap = true }
    }

    /**
     * Three box passes with a running sum, read from one buffer and written to another: an in-place
     * running sum reads pixels it has already overwritten and the error shows up as coloured bands.
     * Each pass is one add and one subtract per pixel, and every channel is clamped.
     */
    private fun boxBlur(bitmap: Bitmap, passes: Int) {
        val w = bitmap.width
        val h = bitmap.height
        var pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var scratch = IntArray(w * h)
        val radius = 2
        repeat(passes) {
            // Horizontal.
            for (y in 0 until h) {
                val base = y * w
                blurLine(pixels, scratch, base, 1, w, radius)
                for (x in 0 until w) pixels[base + x] = scratch[base + x]
            }
            // Vertical.
            for (x in 0 until w) {
                blurLine(pixels, scratch, x, w, h, radius)
                for (y in 0 until h) pixels[y * w + x] = scratch[y * w + x]
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    /** Box blur of one line: [start] is the first index, [step] the stride, [count] the length. */
    private fun blurLine(
        src: IntArray,
        dst: IntArray,
        start: Int,
        step: Int,
        count: Int,
        radius: Int
    ) {
        val window = radius * 2 + 1
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = src[start + i.coerceIn(0, count - 1) * step]
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        for (i in 0 until count) {
            val rv = (r / window).coerceIn(0, 255)
            val gv = (g / window).coerceIn(0, 255)
            val bv = (b / window).coerceIn(0, 255)
            dst[start + i * step] = (0xFF shl 24) or (rv shl 16) or (gv shl 8) or bv
            val out = src[start + (i - radius).coerceIn(0, count - 1) * step]
            val into = src[start + (i + radius + 1).coerceIn(0, count - 1) * step]
            r += ((into shr 16) and 0xFF) - ((out shr 16) and 0xFF)
            g += ((into shr 8) and 0xFF) - ((out shr 8) and 0xFF)
            b += (into and 0xFF) - (out and 0xFF)
        }
    }

    /** Brighten before blurring, so the shapes behind survive as soft grey instead of black. */
    private fun lift(bitmap: Bitmap, gain: Float) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (((c shr 16) and 0xFF) * gain).toInt().coerceAtMost(255)
            val g = (((c shr 8) and 0xFF) * gain).toInt().coerceAtMost(255)
            val b = ((c and 0xFF) * gain).toInt().coerceAtMost(255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun dim(bitmap: Bitmap, amount: Float) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val keep = 1f - amount
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (((c shr 16) and 0xFF) * keep).toInt()
            val g = (((c shr 8) and 0xFF) * keep).toInt()
            val b = ((c and 0xFF) * keep).toInt()
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}
