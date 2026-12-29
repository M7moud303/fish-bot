package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * What the glass sits on: a few very soft glows drifting slowly up the field. No rims, no edges and
 * no highlights of their own - a bubble must read as a diffuse glow through a row, never as a
 * droplet on the lens. They live strictly behind the page and they stop when the page does.
 *
 * Three wide glows, built once per size, one circle each per frame at 25fps.
 */
class SoftBubblesView(context: Context) : View(context) {

    private companion object {
        /** One clock for the whole process: the glows carry on where the last page left them. */
        val clockStart = System.currentTimeMillis()
    }

    private class Blob(
        val xFrac: Float,
        val yFrac: Float,
        val radiusFrac: Float,
        val tint: Int,
        val speed: Float,
        val drift: Float,
        val phase: Float
    )

    /**
     * The same two glows the field has - emerald at the top corner, warm gold at the bottom - carried
     * inside the floating panel, so it reads as the app's glass over the game rather than a slab.
     * Two very wide, very faint washes: nothing here is a bubble you can point at.
     */
    private val blobs: List<Blob> = listOf(
        Blob(xFrac = 0.86f, yFrac = 0.08f, radiusFrac = 0.92f,
            tint = Color.argb(0x30, 16, 185, 129), speed = 0.00018f, drift = 0.008f, phase = 0.4f),
        Blob(xFrac = 0.14f, yFrac = 0.90f, radiusFrac = 0.88f,
            tint = Color.argb(0x26, 212, 175, 55), speed = 0.00014f, drift = 0.007f, phase = 2.1f)
    )

    /**
     * How often the panel redraws: eight times a second, not twenty-five.
     *
     * The blobs drift at a fraction of a pixel a frame, so the eye reads the slow slide the same at
     * either rate - while the cost is a radial gradient per blob, drawn over the game for the whole
     * run on the phone whose heat ends runs early.
     */
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** A faint edge, so an orb in the open field is a bubble and not a smear. */
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.2f
        color = Color.argb(0x33, 255, 255, 255)
    }
    private val shaders = arrayOfNulls<RadialGradient>(2)
    private var builtW = -1
    private var builtH = -1
    private var startedAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, FRAME_MS)
        }
    }

    init {
        // Nothing above this view may be affected by it, and it never takes a touch.
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(tick)
        postDelayed(tick, FRAME_MS)
    }

    /**
     * The panel is drawn over the game for the whole run, and it used to redraw twenty-five times a
     * second whether or not anyone could see it - a radial gradient per blob, on the phone whose heat
     * is the reason the run stops. Nothing to draw while the window is hidden, so the tick stops with
     * it and starts again when the panel comes back.
     */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        removeCallbacks(tick)
        if (visibility == VISIBLE) postDelayed(tick, FRAME_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    private companion object {
        /** One tick per this many milliseconds. */
        const val FRAME_MS = 120L
    }

    private fun build(w: Float, h: Float) {
        builtW = w.toInt()
        builtH = h.toInt()
        for ((i, blob) in blobs.withIndex()) {
            val r = w * blob.radiusFrac
            shaders[i] = RadialGradient(
                w * blob.xFrac, h * blob.yFrac, r,
                intArrayOf(blob.tint, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (w.toInt() != builtW || h.toInt() != builtH) build(w, h)
        val seconds = (System.currentTimeMillis() - clockStart) / 1000f
        for ((i, blob) in blobs.withIndex()) {
            val y = ((blob.yFrac - seconds * blob.speed) % 1f + 1f) % 1f
            val x = blob.xFrac + sin(seconds * 0.12f + blob.phase) * blob.drift
            val r = w * blob.radiusFrac
            // The gradient is built for the blob's home place; a shader translates with the canvas.
            canvas.save()
            canvas.translate(w * (x - blob.xFrac), h * (y - blob.yFrac))
            paint.shader = shaders[i]
            canvas.drawCircle(w * blob.xFrac, h * blob.yFrac, r, paint)
            canvas.restore()
        }
        paint.shader = null
    }
}
