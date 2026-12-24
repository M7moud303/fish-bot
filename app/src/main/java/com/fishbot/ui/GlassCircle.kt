package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.View

/**
 * A round control that floats over a page with a real blur of what is under it.
 *
 * Not a translucent fill: the page underneath is captured, blurred and drawn inside the circle, so
 * a row passing beneath it reads as soft shapes rather than as itself. The arrow sits on top.
 */
class GlassCircle(context: Context) : View(context) {

    /** The view the circle photographs. Its own pixels are left out of the capture. */
    var contentSource: View? = null

    private var bitmap: Bitmap? = null
    private var lastCaptureAt = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1f
        color = 0x33FFFFFF
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1FFFFFFF }
    private val clip = Path()
    private val src = Rect()
    private val dst = RectF()

    /** How strong the blur behind the circle is. */
    var blurRadius: Int = 4

    /** Takes a fresh capture. Called when the page settles, not on every frame. */
    fun refresh(activity: Activity) {
        val source = contentSource ?: return
        if (!isShown) return
        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < 120L) return
        lastCaptureAt = now
        val fresh = CardBlur.captureView(source, this, blurRadius)
        if (fresh != null) {
            bitmap?.recycle()
            bitmap = fresh
        }
        invalidate()
    }

    companion object {
        /** The control's own size, and how far it floats from the edges. */
        const val SIZE_DP = 48
        const val TOP_DP = 24
        const val SIDE_DP = 16

        /**
         * Puts the one back control on a page. Every sub-page uses this, so the shape, the blur,
         * the arrow and its place are the same everywhere and there is a single copy of the code.
         */
        fun install(
            page: android.widget.FrameLayout,
            source: View,
            activity: Activity,
            topDp: Int = TOP_DP,
            action: () -> Unit
        ): GlassCircle {
            val d = page.resources.displayMetrics.density
            val circle = GlassCircle(page.context).apply {
                contentSource = source
                isClickable = true
                isFocusable = true
                contentDescription = page.context.getString(com.fishbot.R.string.back_home)
                setOnClickListener { action() }
            }
            page.addView(circle, android.widget.FrameLayout.LayoutParams(
                (SIZE_DP * d).toInt(), (SIZE_DP * d).toInt()
            ).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.END
                topMargin = (topDp * d).toInt()
                marginEnd = (SIDE_DP * d).toInt()
            })
            circle.post { circle.refresh(activity) }
            // The page under it moves; the glass has to show what is there now.
            source.viewTreeObserver.addOnScrollChangedListener { circle.refresh(activity) }
            source.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> circle.refresh(activity) }
            return circle
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = minOf(w, h) / 2f
        // The cast shadow, offset down and spread wide: a floating control has to sit on the page.
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB3000000.toInt()
            maskFilter = android.graphics.BlurMaskFilter(r * 0.55f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawCircle(w / 2f, h / 2f + r * 0.22f, r * 0.98f, shadow)
        clip.reset()
        clip.addCircle(w / 2f, h / 2f, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        val bmp = bitmap
        val source = contentSource
        if (bmp != null && source != null && bmp.width > 1 && bmp.height > 1) {
            val here = IntArray(2)
            getLocationInWindow(here)
            val there = IntArray(2)
            source.getLocationInWindow(there)
            val scale = CardBlur.CAPTURE_SCALE
            val left = ((here[0] - there[0]) * scale).toInt().coerceIn(0, (bmp.width - 2).coerceAtLeast(0))
            val top = ((here[1] - there[1]) * scale).toInt().coerceIn(0, (bmp.height - 2).coerceAtLeast(0))
            val right = (left + (w * scale).toInt()).coerceIn(left + 1, bmp.width)
            val bottom = (top + (h * scale).toInt()).coerceIn(top + 1, bmp.height)
            src.set(left, top, right, bottom)
            dst.set(0f, 0f, w, h)
            canvas.drawBitmap(bmp, src, dst, paint)
        } else {
            canvas.drawRect(0f, 0f, w, h, fill)
        }
        canvas.restore()
        // Thickness: a lit arc on top, a dark arc at the bottom, then a cast shadow under it.
        val litArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = rim.strokeWidth * 1.6f
            shader = LinearGradient(0f, 0f, 0f, h, 0x99FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(w / 2f, h / 2f, r - litArc.strokeWidth / 2f, litArc)
        val darkArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = rim.strokeWidth * 1.6f
            shader = LinearGradient(0f, h * 0.45f, 0f, h, 0x00000000, 0xCC000000.toInt(), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(w / 2f, h / 2f, r - darkArc.strokeWidth / 2f, darkArc)
        canvas.drawCircle(w / 2f, h / 2f, r - rim.strokeWidth / 2f, rim)
        val arrow = context.getDrawable(dev.glasskit.R.drawable.ic_chevron)
        if (arrow != null) {
            val size = (16 * resources.displayMetrics.density).toInt()
            val cx = (w / 2f).toInt()
            val cy = (h / 2f).toInt()
            arrow.setBounds(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
            arrow.setTint(context.getColor(dev.glasskit.R.color.label))
            arrow.draw(canvas)
        }
    }
}
