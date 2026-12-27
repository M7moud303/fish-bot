package com.fishbot.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

/**
 * The window the two sub-pages are drawn in.
 *
 * One container, one set of numbers. The geometry, the fog and the scrim live here as constants
 * because the last time these numbers were spread over two pages they disagreed with each other and
 * nobody could say which one was right. A page adds its cards to [content]; anything that has to sit
 * above the fog - the title, the section headers - goes in [above].
 *
 * The fog is over the content and under the title on purpose: rows passing under the window's top
 * edge fade into the glass instead of being cut off, and the title is never dimmed by it.
 */
class WindowFrame(context: Context) : FrameLayout(context) {

    /** Every number the window is built from, in dp. */
    object Metrics {
        const val INSET_START = 12
        const val INSET_END = 12
        const val INSET_TOP = 24
        const val INSET_BOTTOM = 34
        const val RADIUS = 34f
        const val CONTENT_PAD = 16

        /** The top band fades from the glass to nothing over this depth: 96dp, home's depth. */
        const val FOG_TOP = 96f

        /** The bottom band is the top's mirror, at the same depth: both edges, one rule. */
        const val FOG_BOTTOM = 96f

        /** How far down the day scrim reaches inside the window. */
        const val SCRIM_DEPTH = 64f

        const val ROW_HEIGHT = 52
        const val ROW_GAP = 8
        const val CHEVRON_AT = 22
        const val SWITCH_AT = 34
        const val CARD_EXTRA_BOTTOM = 8
        const val HEADER_ABOVE = 8
        const val HEADER_BELOW = 12

        /** How far inside the edge the fog samples the glass it fades to. */
        const val FOG_SAMPLE = 3

        /** How deep the refraction ring bites in from the border. */
        const val REFRACTION_DP = 18
    }

    /** The cards and rows. Padded by [Metrics.CONTENT_PAD] from the window's inner edge. */
    val content = FrameLayout(context)

    /** The title and the section headers: drawn over the fog. */
    val above = FrameLayout(context)

    /**
     * The blurred page this window stands on, when something hands it over.
     *
     * On the phone it comes from the page's own glass capture. A render harness has no backdrop to
     * capture, so without this the refraction ring had nothing to bend and a corner frame could not
     * show whether the glass reads - which is the one thing he keeps asking to see.
     */
    var backdrop: android.graphics.Bitmap? = null

    companion object {
        /** What a render harness hands over: the blurred page the window stands on. */
        @JvmField
        var backdropForTest: android.graphics.Bitmap? = null
    }

    /** Which face the window wears. Read once from the theme when the page is built. */
    var day: Boolean = false
        set(value) {
            field = value
            fog.invalidate()
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private fun dp(v: Number): Float = v.toFloat() * density

    /** Whether this window draws its rim. Pages over home do not: he asked for no edges on them. */
    var showRim = true

    /**
     * How deep the fog reaches in from each edge, in dp.
     *
     * Home is 96; the four sub-pages were cut to half of it on his word, and browse is its own
     * Activity with no door to tell it, so the depth is a property rather than a constant.
     */
    var fogDp: Float = Metrics.FOG_TOP

    /**
     * Whether the fog is black at the edge instead of the glass colour.
     *
     * «لونه اسود»: on the four sub-pages the fog is black at the screen's edge - darker than the page
     * - and it opens up to the page's field by the end of the ramp. That is a shadow, not a haze, and
     * it reads the opposite way: the pixels climb from black to the field instead of falling.
     */
    var fogBlack = false

    /**
     * Whether this window draws its own two fog bands.
     *
     * A page opened from home already has the door's fog over it, and a second band inside its own
     * window lifted the pixels back up at the window's top edge - measured, the frame read 13 at the
     * screen edge, then 44 at the window's edge, then down: a bump in the middle of a ramp. The
     * door owns the fog for those pages; a page that is its own Activity (browse) keeps this one.
     */
    var showFog = true

    /**
     * Whether the window paints its own face at all.
     *
     * «الغي الخلفيه خالص و ارجع حطها زجاج بلور»: a page over home is glass, so what is behind it
     * shows through blurred. The 45% night tint was a sheet of its own laid over the glass, which is
     * the dark panel he kept seeing behind the grid. Off for every page over home; the window still
     * has its glass, its refraction and its shadow.
     */
    var showFace = true

    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fog = FogBand(context)

    init {
        setWillNotDraw(false)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(Metrics.RADIUS))
            }
        }
        content.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        // No padding here on purpose. The pages already pad their own column by 16dp, and adding
        // the window's 16dp on top of it put every card 16dp further in than the numbers say. The
        // window owns the insets and the corner; the page owns the gutter. One owner each.
        content.setPadding(0, 0, 0, 0)
        // The fog over the page, the chrome over the fog. It was tried the other way round - fog
        // first, page over it - and the page's own content covered the top band completely: measured
        // on the merged page, the top edge read 20 flat while the bottom ramped 0 to 20, because
        // whatever the page draws at its top sat over the fog. The controls this page floats - the
        // read pill, the way back - are mid-page and in [above], so neither is under a band.
        addView(content)
        addView(fog, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(above, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        // The face. Night is a dark glass; day is the same glass with the light behind it, and it
        // never goes below 0.70 white - below that the text on it stops being readable.
        // «الخلفيه مش كويسه»: an opaque face reads as a separate screen, not as a window standing on
        // home, so the face is a tint over the glass the shell already put behind the page. 45% at
        // night over a blurred home, by his words «الزجاج يكون الخلفية»; at the 62% this comment used
        // to carry, the page read as a slate panel with home nowhere in it. Day is 74% white, the
        // lightest the face goes, because below that the text on it stops being readable.
        face.color = if (day) Color.argb(0xBD, 0xF3, 0xF4, 0xF6) else Color.argb(0x73, 0x2C, 0x31, 0x3A)
        // The glass first: the page's own capture, held back, over the whole face. It used to be in
        // the refraction ring only, so the window's face was a flat tint with a live band inside its
        // border - the one surface in the app that was neither glass nor a card.
        val pageGlass = backdrop ?: backdropForTest ?: com.fishbot.ui.PageGlass.hostFor(this)?.bitmap
        if (pageGlass != null && !pageGlass.isRecycled && pageGlass.width > 2 && pageGlass.height > 2) {
            val save = canvas.save()
            canvas.clipPath(android.graphics.Path().apply {
                addRoundRect(
                    android.graphics.RectF(0f, 0f, w, h),
                    dp(Metrics.RADIUS), dp(Metrics.RADIUS), android.graphics.Path.Direction.CW
                )
            })
            canvas.drawBitmap(
                pageGlass, null, android.graphics.RectF(0f, 0f, w, h),
                Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = if (day) 120 else 150
                }
            )
            canvas.restoreToCount(save)
        }
        if (showFace) canvas.drawRoundRect(0f, 0f, w, h, dp(Metrics.RADIUS), dp(Metrics.RADIUS), face)

        // The emboss: a lit edge inside the top, a darker one inside the bottom, a sheen over the
        // first 26dp. A flat plate with a stroke around it is the thing he kept calling out.
        val lit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2.6)
            shader = LinearGradient(
                0f, 0f, 0f, dp(40),
                Color.argb(if (day) 140 else 92, 255, 255, 255),
                Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            dp(1.3), dp(1.3), w - dp(1.3), h - dp(1.3),
            dp(Metrics.RADIUS), dp(Metrics.RADIUS), lit
        )
        // «الخلفية زجاج بحواف وانكسارات»: the border bends what is behind it. A magnified copy of the
        // page's own blurred capture, clipped to a ring inside the edge, so the content visibly
        // shifts as it crosses the border instead of stopping dead at a tinted panel.
        val glass = backdrop ?: backdropForTest ?: com.fishbot.ui.PageGlass.hostFor(this)?.bitmap
        if (glass != null && !glass.isRecycled && glass.width > 2 && glass.height > 2) {
            val ring = dp(Metrics.REFRACTION_DP)
            val clip = android.graphics.Path().apply {
                addRoundRect(
                    android.graphics.RectF(0f, 0f, w, h),
                    dp(Metrics.RADIUS), dp(Metrics.RADIUS), android.graphics.Path.Direction.CW
                )
                addRoundRect(
                    android.graphics.RectF(ring, ring, w - ring, h - ring),
                    dp(Metrics.RADIUS - Metrics.REFRACTION_DP / 2f),
                    dp(Metrics.RADIUS - Metrics.REFRACTION_DP / 2f),
                    android.graphics.Path.Direction.CCW
                )
            }
            canvas.save()
            canvas.clipPath(clip)
            // 6% bigger than the window, centred: the bend is the difference between the two, and it
            // is strongest where the ring meets the corner.
            val grow = 1.06f
            val dst = android.graphics.RectF(
                -w * (grow - 1f) / 2f, -h * (grow - 1f) / 2f,
                w + w * (grow - 1f) / 2f, h + h * (grow - 1f) / 2f
            )
            canvas.drawBitmap(
                glass, null, dst,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = if (day) 150 else 170 }
            )
            canvas.restore()
        }

        // The rim: one hairline, brighter at the top and fading down, so the edge catches light the
        // way a real pane does. The old 2.6dp stroke read as a drawn border, not as glass.
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = if (showRim) 255 else 0
            style = Paint.Style.STROKE
            strokeWidth = dp(1.0)
            shader = LinearGradient(
                0f, 0f, 0f, h,
                Color.argb(if (day) 200 else 150, 255, 255, 255),
                Color.argb(if (day) 30 else 18, 255, 255, 255), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            dp(0.5), dp(0.5), w - dp(0.5), h - dp(0.5),
            dp(Metrics.RADIUS), dp(Metrics.RADIUS), rim
        )
        // A soft inner highlight under the top edge: thickness, not a line. Low alpha, and it dies
        // out well before the middle so it never sits behind text.
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = if (showRim) 255 else 0
            style = Paint.Style.STROKE
            strokeWidth = dp(6)
            shader = LinearGradient(
                0f, 0f, 0f, dp(48),
                Color.argb(if (day) 46 else 34, 255, 255, 255),
                Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            dp(3.5), dp(3.5), w - dp(3.5), h - dp(3.5),
            dp(Metrics.RADIUS), dp(Metrics.RADIUS), inner
        )

        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = if (showRim) 255 else 0
            style = Paint.Style.STROKE
            strokeWidth = dp(2.2)
            shader = LinearGradient(
                0f, h - dp(40), 0f, h,
                Color.argb(0, 0, 0, 0),
                Color.argb(if (day) 36 else 77, 0, 0, 0), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            dp(1.1), dp(1.1), w - dp(1.1), h - dp(1.1),
            dp(Metrics.RADIUS), dp(Metrics.RADIUS), dark
        )

        // Day carries the hairline that separates it from the page behind it.
        if (day) {
            edge.color = Color.argb(28, 0, 0, 0)
            edge.strokeWidth = dp(1)
            canvas.drawRoundRect(
                dp(0.5), dp(0.5), w - dp(0.5), h - dp(0.5),
                dp(Metrics.RADIUS), dp(Metrics.RADIUS), edge
            )
        }
    }

    /**
     * The two fog bands and the day scrim, over the content and under [above].
     *
     * The bands fade to the glass colour sampled just inside the window's edge, not to the page
     * background: a band that fades to the page's own colour leaves a visible seam where the window
     * ends.
     */
    private inner class FogBand(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            isClickable = false
            isFocusable = false
        }

        override fun onDraw(canvas: Canvas) {
            if (!showFog) return
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val glass = if (day) Color.rgb(0xF3, 0xF4, 0xF6) else Color.rgb(0x2C, 0x31, 0x3A)
            // Black at the edge on the sub-pages; the glass colour on a window that keeps the haze.
            val edgeCol = if (fogBlack) Color.BLACK else glass

            // Top: alpha 1 at the edge to 0 at FOG_TOP, curved so it lets go late rather than
            // washing the first rows grey.
            val topDepth = dp(fogDp)
            paint.shader = LinearGradient(
                0f, 0f, 0f, topDepth,
                intArrayOf(edgeCol, Color.argb(0, Color.red(edgeCol), Color.green(edgeCol), Color.blue(edgeCol))),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, topDepth, paint)

            val bottomDepth = dp(fogDp)
            paint.shader = LinearGradient(
                0f, h - bottomDepth, 0f, h,
                intArrayOf(Color.argb(0, Color.red(edgeCol), Color.green(edgeCol), Color.blue(edgeCol)), edgeCol),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, h - bottomDepth, w, h, paint)

            // The day scrim: the top of the window in daylight is washed so the title stays legible
            // against whatever scrolls under it. Night has none.
            if (day) {
                val depth = dp(Metrics.SCRIM_DEPTH)
                paint.shader = LinearGradient(
                    0f, 0f, 0f, depth,
                    Color.argb(158, 0xE9, 0xED, 0xF3),
                    Color.argb(0, 0xE9, 0xED, 0xF3), Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, depth, paint)
            }
            paint.shader = null
        }
    }
}
