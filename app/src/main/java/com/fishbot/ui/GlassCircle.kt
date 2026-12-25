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

    /**
     * The theme, read once when the view is built.
     *
     * Not a getter: Theme.isDay loads and parses the config file, and onDraw reads this at three
     * places, so a getter would read the disk every frame. One read per view is the right lifetime
     * because a theme change recreates the activity, and the recreation rebuilds this view.
     *
     * The rim and the fill below are what actually stayed white in daylight: their colours were
     * literals with no day branch. They read this now.
     */
    private val day: Boolean = Theme.isDay(context)

    private var bitmap: Bitmap? = null
    private var lastCaptureAt = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1f
        // A white ring on a white page is nothing: in day the rim is ink.
        color = if (day) 0x33000000 else 0x33FFFFFF
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (day) 0x14000000 else 0x1FFFFFFF
    }
    private val clip = Path()
    private val src = Rect()
    private val dst = RectF()

    /** How strong the blur behind the circle is. */
    var blurRadius: Int = 4

    /**
     * The box is bigger than the circle so the cast shadow has somewhere to fall: without this the
     * canvas is clipped at the circle's own edge and the shadow is a smudge in the corners.
     */
    private val inset: Float get() = resources.displayMetrics.density * 12f

    // Allocated once. They used to be built inside onDraw, which is every scroll frame.
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val litArc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val darkArc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var shadersFor = -1

    /**
     * Whether this circle is on the light ground.
     *
     * The cast shadow is what makes the circle read at night - a hard black disc under a lit rim.
     * On a white page that same shadow is a black smudge with a white ring round it, which is the
     * "dark circle on a white page" the day render showed. In day the shadow is soft and weak and
     * the bottom arc is a hairline instead of a black edge.
     */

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
            // The box is the circle plus a margin all round for the shadow to fall into.
            val box = ((SIZE_DP + 24) * d).toInt()
            page.addView(circle, android.widget.FrameLayout.LayoutParams(box, box).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.END
                topMargin = ((topDp - 12) * d).toInt()
                marginEnd = ((SIDE_DP - 12) * d).toInt()
            })
            circle.post { circle.refresh(activity) }
            // The page under it moves, but the glass only has to catch up when the finger stops:
            // refreshing on every scroll event made this a fifth full-page capture per gesture.
            val settle = Runnable { circle.refresh(activity) }
            source.viewTreeObserver.addOnScrollChangedListener {
                circle.removeCallbacks(settle)
                circle.postDelayed(settle, 180L)
            }
            source.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> circle.refresh(activity) }
            return circle
        }
    }

    /**
     * Only the circle is the control. The box is bigger than it so the shadow has room, and that
     * margin is page, not button: a tap out there must not leave the page.
     */
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        val r = minOf(width, height) / 2f - inset
        val dx = event.x - width / 2f
        val dy = event.y - height / 2f
        if (r > 0f && dx * dx + dy * dy > r * r) return false
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = minOf(w, h) / 2f - inset
        if (r <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        // The cast shadow, offset down and spread wide, drawn in the margin the inset leaves.
        if (shadersFor != height) {
            shadowPaint.color = if (day) 0x2E000000 else 0xB3000000.toInt()
            shadowPaint.maskFilter =
                android.graphics.BlurMaskFilter(r * 0.5f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            shadersFor = height
        }
        canvas.drawCircle(cx, cy + r * 0.22f, r * 0.92f, shadowPaint)
        clip.reset()
        clip.addCircle(cx, cy, r, Path.Direction.CW)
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
        litArc.strokeWidth = rim.strokeWidth * 1.6f
        litArc.shader = LinearGradient(
            cx, cy - r, cx, cy + r,
            if (day) 0x33FFFFFF else 0x99FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r - litArc.strokeWidth / 2f, litArc)
        darkArc.strokeWidth = rim.strokeWidth * 1.6f
        darkArc.shader = LinearGradient(
            cx, cy - r * 0.1f, cx, cy + r,
            0x00000000, if (day) 0x33000000 else 0xCC000000.toInt(), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r - darkArc.strokeWidth / 2f, darkArc)
        canvas.drawCircle(cx, cy, r - rim.strokeWidth / 2f, rim)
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
