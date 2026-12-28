package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/**
 * The surface every sub-page stands on: one look, the same on all of them.
 *
 * It used to photograph the page underneath and draw the blurred capture here. On his phone that
 * photographed the page's own content as well - the gallery came back as grey blurred rectangles with
 * only the empty-state line legible, because the cards were in the capture and the text was drawn
 * after it. He then settled the question himself: every page should look like «ما يراه البوت», the one
 * he called right. So the surface draws one field and nothing else, and it is the read page's field:
 * the page's colour as a gradient with one pool of light, drawn small and stretched back up. No
 * capture, no smear, and the page's content is never inside anything.
 *
 * [source] and [refresh] are kept because every page already calls them; neither does anything now.
 */
class BlurPageSurface(context: Context) : View(context) {

    /**
     * The page underneath this one. Kept for the callers that set it; nothing is photographed now - see
     * the class comment. The field is the same whether there is a page behind this one or not.
     */
    var source: View? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /**
     * Whether this page is on the light ground.
     *
     * Read from the theme when the surface is built, so every page that paints itself gets the same
     * answer without each one remembering to ask: the night tint is a dark wash over the blur and
     * the day tint is white over it, and a page that keeps the night wash inside a light window is a
     * black page in a white frame. The fallback field moves with it, so a page with nothing behind
     * it is the light field rather than the night one.
     */
    private val day: Boolean = Theme.isDay(context)

    private val src = Rect()
    private val dst = RectF()

    /** The no-capture field: a small bitmap stretched back up, built once per height. */
    private var fieldCache: Bitmap? = null
    private var fieldForH = -1f
    private val edgePx = 1f * resources.displayMetrics.density
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (day) 0x14000000 else 0x14FFFFFF
    }

    /**
     * Nothing to do: this surface does not photograph anything any more. Kept because every page calls
     * it, and a call site that has to know which surface it is standing on is a call site that can get
     * it wrong.
     */
    fun refresh(activity: Activity) {
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        drawField(canvas, w.toFloat(), h.toFloat())
    }

    /** The field a page stands on: the read page's own, on every page. */
    private fun drawField(canvas: Canvas, w: Float, h: Float) {
        val bmp = fieldBitmap(h)
        src.set(0, 0, bmp.width, bmp.height)
        dst.set(0f, 0f, w, h)
        canvas.drawBitmap(bmp, src, dst, paint)
        // The light lands on the top edge, the way it does on every card in the app.
        canvas.drawRect(0f, 0f, w, edgePx, edgePaint)
    }

    private fun fieldBitmap(h: Float): Bitmap {
        fieldCache?.let { if (fieldForH == h) return it }
        val bw = 24
        val bh = 48
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val body = Paint(Paint.ANTI_ALIAS_FLAG)
        body.shader = LinearGradient(
            0f, 0f, 0f, bh.toFloat(),
            if (day) intArrayOf(0xFFFBFCFD.toInt(), 0xFFE9EBEF.toInt())
            else intArrayOf(0xFF262A31.toInt(), 0xFF0D1013.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), body)
        val light = Paint(Paint.ANTI_ALIAS_FLAG)
        light.shader = RadialGradient(
            bw * 0.3f, bh * 0.16f, bh * 0.55f,
            if (day) 0x40FFFFFF else 0x26FFFFFF,
            0x00FFFFFF,
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), light)
        fieldCache = bmp
        fieldForH = h
        return bmp
    }
}
