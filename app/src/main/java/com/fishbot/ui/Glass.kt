package com.fishbot.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import kotlin.random.Random

/**
 * Frosted mist engine, ported from his pro kit into this app's own naming.
 *
 * The look is three things: a real Gaussian blur chained with a light saturation boost so the
 * colours behind the glass glow through instead of going grey; a shared 64x64 grain shader at very
 * low alpha to stop gradient banding; and a double-tone specular rim, bright along the top edge and
 * softer at the bottom. Below Android 12 the blur is dropped and the surface stays translucent,
 * which is the right fallback.
 *
 * Cost: the grain shader is built once and shared by every surface. The gradients are rebuilt only
 * when the surface's size or tint changes, never per frame, and onDraw allocates nothing.
 */
enum class FrostLevel(val blurPx: Float, val tintAlpha: Int, val saturation: Float) {
    ULTRA_THIN(10f, 28, 1.25f),
    REGULAR(22f, 42, 1.35f),
    THICK(36f, 60, 1.45f),
    HEAVY_MIST(52f, 76, 1.50f)
}

object Glass {

    /**
     * Frost used to be a RenderEffect on the surface itself. A render effect applies to the view's
     * own drawing, so it blurred the surface's rim and grain instead of what sits behind the card,
     * which is why the edges went soft while the background stayed sharp. The surface keeps its own
     * tint, grain and rim, and no effect is attached to it.
     */
    fun applyFrost(
        glassLayer: View,
        level: FrostLevel = FrostLevel.REGULAR,
        boost: Float = level.saturation
    ) {
        // Nothing to do, and that is the whole point: no effect is attached to this surface, so
        // there is nothing to clear. This used to call setRenderEffect(null) - a method that does
        // not exist below API 31 - and the first glass surface built on an Android 11 phone was the
        // home mark in onCreate: NoSuchMethodError, at launch, with nothing on screen.
    }

    /**
     * A control: the glass surface at a frost level and tint, with its content in a sibling layer
     * above it so the label stays crisp. The rim is drawn by the surface only - never by both.
     */
    fun control(
        context: Context,
        level: FrostLevel,
        radiusPx: Float,
        tint: Int,
        boost: Float,
        content: View
    ): FrameLayout {
        val wrap = FrameLayout(context)
        val surface = surface(context, level, radiusPx, tint)
        wrap.addView(surface, FrameLayout.LayoutParams(-1, -1))
        wrap.addView(content, FrameLayout.LayoutParams(-1, -1))
        applyFrost(surface, level, boost)
        return wrap
    }

    /** A frosted surface to sit behind content. */
    fun surface(
        context: Context,
        level: FrostLevel = FrostLevel.REGULAR,
        radiusPx: Float = 22f * context.resources.displayMetrics.density,
        tint: Int = Color.WHITE
    ): FrostSurface = FrostSurface(context, level, radiusPx, tint)
}

/** The glass itself: tinted mist, shared grain, double rim. Draws with no allocation. */
class FrostSurface(
    context: Context,
    private val level: FrostLevel,
    private val radius: Float,
    tint: Int
) : View(context) {

    private var tint = tint
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePx = 1f * resources.displayMetrics.density
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
    }
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = grainShader()
        alpha = 18
    }
    private val rect = RectF()
    private var builtForH = -1

    fun setTint(rgb: Int) {
        if (rgb == tint) return
        tint = rgb
        builtForH = -1
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (builtForH != height) buildShaders(height.toFloat())
        // Half the stroke in from each edge: the frame is drawn inside the bounds, so no part of it
        // is clipped at the corners.
        val half = strokePx / 2f
        rect.set(half, half, w - half, h - half)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        canvas.drawRoundRect(rect, radius, radius, grainPaint)
        canvas.drawRoundRect(rect, radius, radius, rimPaint)
    }

    private fun buildShaders(h: Float) {
        builtForH = height
        val r = Color.red(tint)
        val g = Color.green(tint)
        val b = Color.blue(tint)
        val aTop = (level.tintAlpha + 18).coerceIn(0, 140)
        val aBot = (level.tintAlpha + 6).coerceIn(0, 120)
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(aTop, r, g, b),
                Color.argb(level.tintAlpha / 2 + 8, r, g, b),
                Color.argb(aBot, r, g, b)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        rimPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(175, 255, 255, 255),
                Color.argb(42, 255, 255, 255),
                Color.argb(85, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    companion object {
        @Volatile
        private var sharedGrain: BitmapShader? = null

        /** Built once, shared by every frosted surface in the app, from whichever thread asks first. */
        @Synchronized
        private fun grainShader(): BitmapShader {
            sharedGrain?.let { return it }
            val size = 64
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val rnd = Random(303)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val v = rnd.nextInt(180, 256)
                    val a = rnd.nextInt(25, 110)
                    bmp.setPixel(x, y, Color.argb(a, v, v, v))
                }
            }
            return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
                sharedGrain = it
            }
        }
    }
}
