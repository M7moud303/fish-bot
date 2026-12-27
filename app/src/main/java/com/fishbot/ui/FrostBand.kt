package com.fishbot.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * A fixed frosted band: real blur of the page under it, a scrim, and a hairline edge.
 *
 * His words, twice: «حط فوق ضباب ... و نزله لتحت و العنوان عليه ... حط تحته طبقه سوده شويه تميزه عن
 * الصفحه» and then for the bottom «و حول الكارت ضباب». The page scrolls under these bands, so the
 * band is not a colour laid over the page - it is the page, captured and blurred, with a little
 * darkness on top so the words in it stay readable over anything.
 *
 * The capture is throttled: a band is redrawn whenever the list under it moves, and photographing
 * the page on every frame of a scroll would cost more than the scroll itself.
 */
class FrostBand(
    context: Context,
    private val scrim: Int,
    private val hairlineAt: Int,
    /** Where in the band the darkness peaks: 0 at its top edge, 1 at its bottom edge. */
    private val peakAt: Float = 0.62f,
    /** Whether the band owns a body of its own, or is only darkness over what is under it. */
    private val body: Boolean = true,
    /** Whether it photographs what passes under it. The bottom strip is only a gradient. */
    private val blurred: Boolean = true,
    /**
     * The last few dp of the band, which dissolve instead of ending on a line.
     *
     * «يكون متدرج»: the surface ends exactly where the chevron does and the darkness fades out
     * under it, so the edge of the bar is a fade and not a border. The blur keeps covering the tail
     * and the body and scrim fade through it.
     */
    private val tailDp: Float = 0f,
    /**
     * One ramp from the top edge to the bottom of the view, with no dense part at all.
     *
     * «آخر التدريج عند اول الزرار» is a gradient that ends there - and a 2dp ramp under a 24dp
     * solid strip is not a gradient, it is a strip with a soft edge. When the whole fog is the
     * gradient, the ramp is the view.
     */
    private val rampOnly: Boolean = false
) : View(context) {

    /**
     * The page's own live node, when the band stands beside the page instead of inside it.
     *
     * BackdropHost.of walks up the tree, and a band on a door is a sibling of the page's host, not a
     * child of it - so it found no host at all and fell back to a photograph, which is the thing
     * «دا رسمه وبتتعمل عليها بلور» names. The shell hands it the node instead.
     */
    var live: BackdropHost? = null

    /** The view the band photographs: the page's own content. */
    var source: View? = null
        set(value) {
            field = value
            // No listener of its own. A band that installs one on the page's scroll view replaces
            // whatever was there, and two bands plus the title meant three listeners on one view and
            // only the last one surviving - so the band that lost the race kept a frozen blur of the
            // first frame while the list moved. The shell installs one listener, through pinTitle,
            // and it tells every band on the page to shoot again.
            liveOffsetDirty = true
            invalidateCapture()
        }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint()
    /** The band's own fill: one shade off the page, so the band is a surface and not a word. */
    private val bodyPaint = Paint().apply { color = BODY_COLOR }
    private val hairline = Paint().apply { color = 0x1AFFFFFF }
    private val src = Rect()
    private val dst = RectF()
    /** The band's own rectangle as a clip for the live blur, hoisted: nothing is built per frame. */
    private val outlineRect = RectF()
    private val bandOutline = android.graphics.Path()
    /** Reused: the band's corner and the page's corner, in window pixels. */
    private val bandAt = IntArray(2)
    private val hostAt = IntArray(2)
    private var captured: Bitmap? = null
    /**
     * The shot one generation behind [captured], freed when the next one lands.
     *
     * A capture is a full-page bitmap and nothing ever freed one, so a fling on a device without the
     * live node allocated a bitmap every 120ms per band and let the collector carry them. Keeping
     * exactly one generation means the bitmap being drawn is never the one being recycled.
     */
    private var stale: Bitmap? = null
    /**
     * Where the page's node sits on this band's canvas, in window pixels.
     *
     * This used to be two getLocationInWindow calls inside onDraw - a tree walk per band per frame
     * for two numbers that only change on layout. They are cached here and refreshed when the band
     * is laid out or the node it photographs changes.
     */
    private var liveOffsetX = 0f
    private var liveOffsetY = 0f
    private var liveOffsetFor: BackdropHost? = null
    private var liveOffsetDirty = true
    private var capturedAt = 0L
    private var lastY = Int.MIN_VALUE
    private var lastRequestAt = 0L
    private var settle: Runnable? = null

    init {
        setWillNotDraw(false)
        // The offset between this band and the node it photographs is a layout fact, not a draw one.
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> liveOffsetDirty = true }
    }

    /**
     * The darkness, as a gradient rather than a fill.
     *
     * «المفروض مش تبقا معتمه كدا ... ولا حاده كدا»: a flat scrim the height of the band read as a
     * black bar with a line under it. This is the same darkness, at its peak only where the title
     * needs it, thinning to nothing at both ends of the band, so the band has no edge of its own -
     * the page shows through and the boundary is the blur fading out.
     */
    /** One sample per dp row, so the ramp has no visible steps. */
    private fun curveSamples(): Int =
        (PageBands.RAMP_DP * resources.displayMetrics.density).toInt().coerceIn(8, 120) + 1

    /**
     * The band's strength at a fraction of its length: «من ٠ل ١٠ دا من ١٠٠%ل٥٠% و من ١٠ل ٢٠ دا من
     * ٥٠% ل ٢٥% و من ٢٠ل ٣٠ دا من ٢٥%ل٠%» - halving every third of the band, then straight to nothing.
     */
    private fun curveAt(f: Float): Float {
        // His three segments as thirds of the band, so the shape follows RAMP_DP instead of fixed
        // tens: 100% at the edge, 50% at a third, 25% at two thirds, nothing at the far end.
        val x = f.coerceIn(0f, 1f) * 3f
        return if (x <= 2f) Math.pow(0.5, x.toDouble()).toFloat() else (0.25f * (3f - x)).coerceAtLeast(0f)
    }

    /**
     * One layer's alpha for a target the two layers together have to reach.
     *
     * The scrim and the body are both drawn, so the page sees 1-(1-a)^2 where each layer carries a.
     * Feeding both the target itself made the fade stronger than his numbers - 65/35 where he asked
     * for 50/25. This is the inverse, so the band as he sees it measures his curve.
     */
    private fun layerAlpha(target: Float): Float =
        (1.0 - Math.sqrt(1.0 - target.coerceIn(0f, 0.999f))).toFloat()

    private fun buildScrim(h: Float) {
        val peak = Color.argb(
            Color.alpha(scrim), Color.red(scrim), Color.green(scrim), Color.blue(scrim)
        )
        val light = Color.argb(
            (Color.alpha(scrim) * 0.45f).toInt(), Color.red(scrim), Color.green(scrim), Color.blue(scrim)
        )
        val clear = Color.argb(0, Color.red(scrim), Color.green(scrim), Color.blue(scrim))
        val stops: FloatArray
        val colors: IntArray
        if (peakAt >= 0.999f) {
            // The bottom band, mirrored from the top: the ramp rises from the page and the dense
            // core is the last few dp at the screen's own edge.
            if (tailDp > 0f) {
                val coreFrom = (1f - (tailDp * resources.displayMetrics.density) / h).coerceIn(0.2f, 0.95f)
                stops = floatArrayOf(0f, coreFrom, 1f)
                colors = intArrayOf(clear, peak, peak)
            } else {
                // Nothing at its top edge, darkest at the screen's own edge - the same four points
                // as the top, turned over: 0%, 25%, 50%, 100%.
                val a = Color.alpha(scrim)
                fun fade(f: Float) = Color.argb(
                    (a * f).toInt(), Color.red(scrim), Color.green(scrim), Color.blue(scrim)
                )
                stops = floatArrayOf(0f, 1f / 3f, 2f / 3f, 1f)
                colors = intArrayOf(fade(0f), fade(0.25f), fade(0.5f), fade(1f))
            }
        } else if (rampOnly) {
            // His curve, sampled at every dp row instead of joined at four points: «ناقصها نعومة
            // لانها كدا متقطعه» - four stops with 8-bit alpha on a near-black page show the slope
            // changes as bands. A(d) halves every 10dp to 20, then falls straight from 25% to nothing
            // at 30; the stops below are that function evaluated row by row.
            val a = Color.alpha(scrim)
            val n = curveSamples()
            stops = FloatArray(n) { i -> i / (n - 1).toFloat() }
            colors = IntArray(n) { i ->
                val t = stops[i]
                val shaped = if (peakAt >= 0.999f) (t / 0.88f).coerceAtMost(1f) else t
                val f = layerAlpha(curveAt(shaped) * PageBands.PEAK)
                Color.argb((a * f).toInt(), Color.red(scrim), Color.green(scrim), Color.blue(scrim))
            }
        } else if (tailDp > 0f) {
            // The top fog: dense from the very edge, then its last few dp ramp to nothing. The ramp's
            // start is worked out from the tail and the view's height, so the shape follows the
            // height instead of a second number that has to be kept in step with it.
            val rampFrom = (1f - (tailDp * resources.displayMetrics.density) / h).coerceIn(0f, 0.98f)
            stops = floatArrayOf(0f, rampFrom, 1f)
            colors = intArrayOf(peak, peak, clear)
        } else {
            stops = floatArrayOf(0f, peakAt, 1f)
            colors = intArrayOf(light, peak, clear)
        }
        scrimPaint.shader = android.graphics.LinearGradient(0f, 0f, 0f, h, colors, stops, android.graphics.Shader.TileMode.CLAMP)
        // The body fades where the band meets the page, and stays solid where it meets the screen:
        // a top band is solid at the top edge and gone just above its bottom one, and a bottom band
        // is the mirror of that - gone at its top edge, solid at the screen's. One construction, and
        // the direction comes from the same number the scrim uses, so the two can never disagree.
        val fade = android.graphics.Color.argb(0, 16, 16, 18)
        // Where the body stops being solid: the bar's own edge, so the tail is a dissolve.
        val solid = if (tailDp > 0f) {
            ((h - tailDp * resources.displayMetrics.density) / h).coerceIn(0.2f, 0.97f)
        } else 0.88f
        bodyPaint.shader = if (rampOnly) {
            // The same sampled curve on the blur layer. Two ramps that are mathematically right but
            // different show a seam where they disagree; one function feeding both cannot.
            val b = android.graphics.Color.alpha(BODY_COLOR)
            val n = curveSamples()
            android.graphics.LinearGradient(
                0f, 0f, 0f, h,
                IntArray(n) { i ->
                    // The bottom reaches nothing a little before its own boundary: the page there is
                    // the empty end of a list, so a ramp that arrives exactly at the edge reads as a
                    // line drawn across the page - 17 of 255 one row inside, 23 one row outside.
                    val t = i / (n - 1).toFloat()
                    val shaped = if (peakAt >= 0.999f) (t / 0.88f).coerceAtMost(1f) else t
                    val f = layerAlpha(curveAt(shaped) * PageBands.PEAK)
                    android.graphics.Color.argb(
                        (b * f).toInt(),
                        android.graphics.Color.red(BODY_COLOR),
                        android.graphics.Color.green(BODY_COLOR),
                        android.graphics.Color.blue(BODY_COLOR)
                    )
                },
                FloatArray(n) { i -> i / (n - 1).toFloat() },
                android.graphics.Shader.TileMode.CLAMP
            )
        } else if (peakAt >= 0.999f) {
            android.graphics.LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(fade, BODY_COLOR, BODY_COLOR),
                floatArrayOf(0f, 0.12f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        } else {
            android.graphics.LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(BODY_COLOR, BODY_COLOR, fade),
                floatArrayOf(0f, solid, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The gradient is built for one height; a rotation or a different page height must rebuild it.
        scrimPaint.shader = null
        bodyPaint.shader = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        if (scrimPaint.shader == null) buildScrim(h.toFloat())
        // The live blur first: the page's own content, blurred by the GPU on this frame. The capture
        // below is only the fallback for a device that cannot blur or a frame that failed to record -
        // it is a photograph of a moment, and «دا رسمه وبتتعمل عليها بلور» is what he called that.
        // The edge fog always draws the same two layers. The live-blur shortcut below paints the
        // scrim alone ("no body under a live blur"), so a band that took it came out lighter than one
        // that did not - which is exactly the difference between the two ends: the top measured
        // 95/40/20 and the bottom 95/50/35 at the same three points. A fog that is two layers at one
        // end and one at the other is not "اللي فوق زي اللي تحت" whatever the curve says.
        val liveHost = if (blurred && !rampOnly) (live ?: BackdropHost.of(this)) else null
        if (liveHost != null && liveHost.real) {
            if (!liveHost.recordingNow) {
                outlineRect.set(0f, 0f, w.toFloat(), h.toFloat())
                bandOutline.reset()
                bandOutline.addRect(outlineRect, android.graphics.Path.Direction.CW)
                // Where the page's origin is on this band's canvas: the node is drawn in the page's
                // coordinates, and the band's canvas starts at the band's own corner. Read once per
                // layout, not once per frame.
                if (liveOffsetDirty || liveOffsetFor !== liveHost) {
                    getLocationInWindow(bandAt)
                    liveHost.getLocationInWindow(hostAt)
                    liveOffsetX = (hostAt[0] - bandAt[0]).toFloat()
                    liveOffsetY = (hostAt[1] - bandAt[1]).toFloat()
                    liveOffsetFor = liveHost
                    liveOffsetDirty = false
                }
                if (liveHost.drawBlurred(canvas, bandOutline, liveOffsetX, liveOffsetY)) {
                    // No body under a live blur: the blur is the body, and an opaque fill here would
                    // be a bar over it. The scrim is the only thing on top, and it is a gradient.
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
                    if (hairlineAt > 0) {
                        canvas.drawRect(0f, hairlineAt.toFloat() - 1f, w.toFloat(), hairlineAt.toFloat(), hairline)
                    }
                    return
                }
            } else {
                // Being recorded into the node itself: the band is part of the page, so it draws its
                // own surface and nothing that reads the node it is being recorded into.
                if (body) canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bodyPaint)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
                if (hairlineAt > 0) {
                    canvas.drawRect(0f, hairlineAt.toFloat() - 1f, w.toFloat(), hairlineAt.toFloat(), hairline)
                }
                return
            }
        }
        val host = if (blurred) source else null
        val now = android.os.SystemClock.uptimeMillis()
        val moved = host != null && host is android.widget.ScrollView && host.scrollY != lastY
        // While a fling is running this is asked for every frame, and there are two bands on a page.
        // A capture is a full-page readback plus a blur, so it is taken at most once per
        // CAPTURE_GAP_MS; between captures the band keeps the last one. It is always taken once when
        // the scroll stops, which is the frame anybody actually looks at.
        val due = now - capturedAt >= CAPTURE_GAP_MS
        val canBlurLive = liveHost != null && liveHost.real
        if (!canBlurLive && host != null && (captured == null || ((moved || now - capturedAt > FRESH_MS) && due))) {
            val shot = CardBlur.captureView(host, this, BLUR)
            // Free the shot two generations back, and only then take its place: the one being drawn
            // now is never the one being recycled. Under the capture lock, which guards every capture
            // and every recycle in this app.
            synchronized(CardBlur.captureLock) { stale?.recycle() }
            stale = captured
            captured = shot
            capturedAt = now
            if (host is android.widget.ScrollView) lastY = host.scrollY
        }
        // The band's own body, first: a surface a shade off the page.
        //
        // Without it the band had nothing of its own on a black page - the blur of black is black
        // and a black scrim on black is black - so the title read as a word dropped on top of the
        // list, with the cells and their labels running through it. One shade off pure black is
        // enough to separate it and still colourless.
        if (body) canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bodyPaint)
        val bmp = captured
        if (bmp != null && !bmp.isRecycled && bmp.width > 1 && bmp.height > 1) {
            // The band's own place in the capture, so it shows the pixels that are actually under it.
            val top = top - (host?.top ?: 0)
            val scaleX = bmp.width.toFloat() / (host?.width ?: w).coerceAtLeast(1)
            val scaleY = bmp.height.toFloat() / (host?.height ?: h).coerceAtLeast(1)
            src.set(
                0,
                (top * scaleY).toInt().coerceIn(0, bmp.height - 1),
                bmp.width,
                ((top + h) * scaleY).toInt().coerceIn(1, bmp.height)
            )
            dst.set(0f, 0f, w.toFloat(), h.toFloat())
            canvas.drawBitmap(bmp, src, dst, paint)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)
        if (hairlineAt > 0) {
            canvas.drawRect(0f, hairlineAt.toFloat() - 1f, w.toFloat(), hairlineAt.toFloat(), hairline)
        }
    }

    /**
     * Called by the shell when the list under the band moves.
     *
     * Throttled on purpose: resetting the capture on every scroll event made a fling run a full
     * page capture and blur per frame per band. The band asks for a new capture at most once per
     * CAPTURE_GAP_MS while it is moving, and once more after it stops.
     */
    fun invalidateCapture() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastRequestAt < CAPTURE_GAP_MS) {
            // Remember that something moved, and shoot once it settles.
            if (settle != null) return
            settle = Runnable {
                settle = null
                capturedAt = 0L
                invalidate()
            }
            postDelayed(settle, CAPTURE_GAP_MS)
            return
        }
        lastRequestAt = now
        capturedAt = 0L
        invalidate()
    }

    private companion object {

        /**
         * The band's body: one step off the page's black, so the band reads as a surface on a page
         * that is pure black instead of as a word dropped on top of the list.
         */
        const val BODY_COLOR = 0xFF101012.toInt()

        const val BLUR = 14
        const val FRESH_MS = 120L

        /** The shortest gap between two captures while the page is moving. */
        const val CAPTURE_GAP_MS = 120L
    }
}

/**
 * The one band structure every page over home wears: a frosted top band with the page's title in it,
 * a frosted bottom band, and nothing drawn over the list unblurred.
 */
object PageBands {

    /**
     * The top band's height.
     *
     * «ولا كبيره بالشكل دا»: it was 132dp, which is 20% of a phone screen and read as a bar across
     * the top. 96dp holds the title and the air above it and is a tenth of the screen.
     */
    /**
     * The usable bar at each edge: 48dp, measured below the status strip at the top and above the
     * navigation bar at the bottom, so the two edges are the same thin fog.
     *
     * It was 96 at the top, and he has now told us twice that it is too tall. 48 is the number the
     * pages' own fog had before any band existed - «زي اول واحد، قصير على الطرفين».
     */
    /**
     * The top fog's height: 88dp below the strip, one ramp from its top edge to its clear end.
     *
     * It was 2dp - the distance to the back button's top - and a 2dp gradient is not a fog, it is a
     * line. On the frame he circled there was no band to point at - «فين الضباب المتدرج» - so the
     * name had nothing to sit in and the climb into it could not be seen. The fog has to be tall enough to
     * hold a 26sp name and to graduate over that height, and the only rule that can decide its size
     * is that one. 88dp is three name-lines: the name centred in it, and a ramp below the name that
     * is still visible on the way down.
     */
    /**
     * How long the fade is, in dp, at both ends of every page that wears a fog.
     *
     * «عايز التدريج اكبر من كدا حتا لو هتكبر الضباب ٥ او ٦» and «ادي مساحه اكبر للتدريج»: the fade
     * fills the band edge to edge, so this number is the band's height as well as its ramp - 40 is a
     * one-number change and nothing else in the app has to move.
     */
    const val RAMP_DP = 40

    /**
     * The strongest the fog gets, at the edge it sits on, as a fraction of full darkness.
     *
     * «الضباب غامق عالطرف»: 100% was his own number and he has seen it and rejected it. His
     * progression scales under this - 70 at the edge, 35 at a third, 17.5 at two thirds, 0 at
     * RAMP_DP - so this is the only number that moves when he says "still dark".
     */
    const val PEAK = 0.70f

    const val TOP_CORE_DP = 0
    const val TOP_RAMP_DP = RAMP_DP

    /** How far the fog reaches below the strip: the whole of it is the ramp. */
    const val TOP_DP = TOP_CORE_DP + TOP_RAMP_DP

    /**
     * Where a page's first line starts, measured from the top of the band, in dp.
     *
     * It used to be [TOP_DP], and that worked only while the band was tall enough to reach past the
     * name: the name is not positioned by the band - it sits at a fixed place under the status strip -
     * so an 8dp band left the name on plain background with the content's own top spacer at 8dp, and
     * the subtitle landed on the name's last line. The name's own bottom is 46.3dp on his screen, so
     * this clears it by 8dp and the band stays whatever height he asks for.
     */
    const val CONTENT_CLEAR_DP = 54

    /**
     * The bottom fog's own darkness, which is not the top's.
     *
     * The top's 30% sits over a blur - light, detailed page content - and reads. The bottom sits
     * over rows that are already near-black, so the same 30% was invisible: he has asked for the
     * bottom fog twice and got nothing on screen either time. The shape stays the top's, mirrored;
     * only the alpha is heavier, because black over black needs more than black over glass.
     */
    const val BOTTOM_SCRIM = 0x8C000000.toInt()

    /**
     * The top fog's own darkness.
     *
     * 30% over a near-black page is a ramp nobody can see - «لا تدريج» - because the difference
     * between 30% black and the page's own black is a few points at most. The fog now has height,
     * and it needs a start strong enough to be pointed at: 70% at the very edge, nothing at 88dp.
     * What is under the ramp is the page - the rows run up into it - so the graduation is read off
     * the rows darkening, not off the scrim's own colour.
     */
    const val TOP_SCRIM = 0xB3000000.toInt()

    /** The ramp is the whole fog: there is no dense part and no tail. */
    const val TOP_TAIL_DP = TOP_RAMP_DP

    /**
     * The bottom fog is the top one turned over: «و حط ضباب تحت زي فوق».
     *
     * Same two numbers, reflected - 16dp of dense fog at the bottom edge and a 40dp ramp rising from
     * it into the page - so the two edges are one object and can be tuned together. It stays a
     * gradient with no body and no blur: what he asked for is the shape and the proportion, not a
     * second glass surface at the bottom.
     */
    const val BOTTOM_CORE_DP = 0
    const val BOTTOM_RAMP_DP = 2
    const val BOTTOM_DP = BOTTOM_CORE_DP + BOTTOM_RAMP_DP

    /**
     * The fog a page's own control stands in: the top fog's mirror, at the bottom of the page.
     *
     * Built by the page and added under the control, not by the door. The door adds its bands after
     * the page, so a band there paints over the pill - the control would stand UNDER the fog instead
     * of in it, which is the opposite of «و حواليه ضباب». Same shape as the top one and the same
     * height, so the two edges are one object; heavier at the edge, for the reason the bottom band
     * has always been: this darkness sits over rows that are already near-black.
     */
    const val FOOT_DP = 88

    /**
     * The foot fog's height as an edge rather than a slab: the navigation inset plus 24dp.
     *
     * «الحافه السفليه انت حرفيا واكل نص الشاشه»: 88dp of fog over a scrolling list is a band the last
     * row can never be brought out from under. An edge is a short fade over the bar and nothing more.
     */
    fun footEdgePx(context: android.content.Context, navInsetPx: Int = 0): Int =
        navInsetPx + (24 * context.resources.displayMetrics.density).toInt()
    const val FOOT_SCRIM = 0xCC000000.toInt()

    fun footFog(context: Context): View = View(context).apply {
        background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x00000000, FOOT_SCRIM)
        )
        isClickable = false
        isFocusable = false
    }

    /**
     * The name's own line, in dp: the box the name is drawn in.
     *
     * 18sp of DEFAULT_BOLD sets about 21dp tall with the font's padding off; 22dp is that line with
     * the descender's air, so the box is the words and nothing above them.
     */
    const val TITLE_LINE_DP = 22

    /**
     * Where a page's first row starts, under the strip.
     *
     * It used to start below the band, which is why no fog was ever visible: a band over nothing is
     * a band over black. The rows now run up under the fog, so the ramp has the page to darken and
     * the fog can be seen - and the name sits over the rows, inside it, the way he drew it.
     */
    const val CONTENT_TOP_DP = 8

    /** The band's darkness at its peak, when the page has not asked for none. */
    const val SCRIM = 0x4D000000

    /**
     * The band's darkness: 30% at its peak, 13% at its top edge, nothing at its bottom edge.
     *
     * It used to be a flat 55% fill with a 1dp hairline under it, which is the black bar he rejected.
     * There is no hairline now: the band ends where its blur and its gradient have faded out.
     */
    /**
     * One edge fog, used at both ends of the page.
     *
     * «انا عايز الي فوق زي الي تحت» and «و حط تحت تدريج بردو»: the same material, the same 24dp of
     * fade, the same one-ramp shape, mirrored by which edge it sits on. This is one construction with
     * a direction, not two that happen to look alike - the top was a scrim with its own density and
     * its own number, which is why the two ends never matched however the number was tuned.
     *
     * [atTop] is the only difference: dense at the screen's own edge and clear at the far end of the
     * ramp, whichever edge that is.
     */
    fun edge(context: Context, atTop: Boolean, scrim: Int = FOOT_SCRIM): FrostBand = FrostBand(
        context,
        scrim = scrim,
        hairlineAt = 0,
        // The first branch of the scrim: dense at the edge it sits on, clear at the other end.
        peakAt = if (atTop) 0f else 1f,
        // No tail: with one ramp the whole view is the fall-off, and a tail here is what turns the
        // ramp back into a bar with a soft edge.
        tailDp = 0f,
        // The page's own live blur under it, both ends: this is a fog, not a scrim.
        body = true,
        blurred = true,
        // A two-stop ramp from the edge to nothing, in the direction [atTop] picks. The view is
        // exactly RAMP_DP tall at both ends, so the fade is the whole band with no flat margin.
        rampOnly = true
    )

    /** The top of a page: the same fog as [footBand], turned over. */
    fun top(context: Context, scrim: Int = FOOT_SCRIM): FrostBand = edge(context, atTop = true, scrim = scrim)

    /**
     * The bottom strip: short, the page's own blur under a body, solid at the screen's edge.
     *
     * It was a tall frosted zone, then a bare gradient - no body, no blur of what passes under it.
     * He asked for the fog at both ends, so this is the top band's construction mirrored: the same
     * body, the same live blur of the page, the same 30% scrim, fading up into the page instead of
     * down. Short at 56dp, because what passes under it is a pill's foot and the last row.
     */
    fun bottom(context: Context, scrim: Int = BOTTOM_SCRIM): FrostBand = FrostBand(
        context,
        scrim = scrim,
        hairlineAt = 0,
        peakAt = 1f,
        // The same ramp as the top, mirrored: it tells the scrim where the dense core begins.
        tailDp = BOTTOM_RAMP_DP.toFloat(),
        // A short fog at the edge, not a surface: he asked for the fog of the first version back,
        // and a 48dp band with a body over the last row is a bar, not a fog.
        body = false,
        blurred = false
    )

    /**
     * The bottom fog as the events page wears it, as a band: [top] turned over.
     *
     * «حط التعديلات دي على الأربع قوائم»: the other lists wore [bottom], which is a 2dp gradient, in a
     * slot 2dp tall - so their bottom edge had no fog at all, only a line. Stretched to the events
     * page's 88dp it read as a hard cut across a row, because a 2dp ramp stretched is 86dp of flat
     * scrim and then an edge. This is the same construction as [top] mirrored: one ramp, no solid
     * core, the page's own live blur under it, clear where it meets the page and solid at the
     * screen's edge.
     */
    fun footBand(context: Context, scrim: Int = FOOT_SCRIM): FrostBand = edge(context, atTop = false, scrim = scrim)

    /**
     * Nothing at all: the blur, no darkness.
     *
     * A page that paints its own opaque pure black layer has nothing left for the scrim to darken -
     * it darkens black and does nothing. The blur is what still earns its place there: the tiles
     * scroll under the title, and the blur is what keeps them from cutting through it.
     */
    const val NO_SCRIM = 0

    /**
     * The title, sitting low in the band. It is drawn by the shell, not by the page, because a title
     * the page draws scrolls with the page - which is exactly what he circled.
     */
    /** The band's title carries this tag, so a page or a frame can find it on the band. */
    const val TITLE_TAG = "page_band_title"

    /**
     * The name's size, in both states.
     *
     * «حليها صغيره سواء سحب او غيره»: small whether he scrolls or not. The name is pinned at the top
     * edge - no travel, no shrink - so there is one size, 18sp, and it is 2dp under the strip.
     */
    const val SIZE_SP = 18f

    /**
     * Where the title sits: directly under the top edge, 2dp below the strip.
     *
     * «انا عايزه يكون تحت حافه الشاشه العلويه مباشره»: no gap above the name. It has been in the
     * middle of the fog and then a third of the way down, and both were too low.
     */
    fun restTopPx(context: Context): Int {
        val d = context.resources.displayMetrics.density
        return FloatingBack.statusBarInset(context) + (2 * d).toInt()
    }

    /**
     * Where the name ends up: the same place it starts. There is no second position any more.
     *
     * «بص ثبتها فوق»: it is pinned, so this is the pair to [restTopPx] and not a destination.
     */
    fun pinnedTopPx(context: Context): Int = restTopPx(context)

    /**
     * Puts the name where it belongs: pinned at the top edge, whatever the scroll is.
     *
     * «بص ثبتها فوق»: no travel, no shrink, nothing changes when the list moves - the list is the
     * only thing that moves on this page. This stays a call rather than a layout attribute so a
     * renderer that cannot scroll draws the same state the phone shows, and it writes the state
     * every time so a translation left over from an older build cannot survive.
     */
    fun placeTitle(title: TextView, scrollY: Int) {
        title.translationY = 0f
        title.scaleX = 1f
        title.scaleY = 1f
    }

    /**
     * One scroll listener for the whole page, and every band it names shoots again from it.
     *
     * setOnScrollChangeListener replaces whatever was installed before, so a band cannot own its own
     * listener while another band and the title want the same scroll: the last one wins and the
     * others keep a frozen blur. This is the single installation point.
     */
    fun pinTitle(title: TextView, scroll: View?, vararg bands: FrostBand?) {
        placeTitle(title, 0)
        scroll?.setOnScrollChangeListener { _, _, _, _, _ -> bands.forEach { it?.invalidateCapture() } }
    }

    fun title(context: Context, text: String, sizeSp: Float = SIZE_SP): TextView = TextView(context).apply {
        tag = TITLE_TAG
        this.text = text
        setTextColor(Color.WHITE)
        textSize = sizeSp
        // The box the name is drawn in: one line at 18sp, so the words sit right under the strip.
        minHeight = (TITLE_LINE_DP * context.resources.displayMetrics.density).toInt()
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        // Centred on the screen's own axis, and hugging its glyphs: the font's own padding would
        // push the words a few dp off the edge he asked them to reach, and it would also make the
        // text look off-centre in the line at 18sp.
        gravity = android.view.Gravity.CENTER
        includeFontPadding = false
        // A halo, because there is no capsule behind the words any more: it is what holds white
        // against whatever the page puts under the name, at both sizes and at the edge.
        setShadowLayer(24f, 0f, 2f, 0xF0000000.toInt())
        // The name can never reach the way back: the chevron is a 44dp circle at the top right, and
        // a long name centred on the line would run under it once it has climbed.
        setPadding((76 * context.resources.displayMetrics.density).toInt(), 0,
            (76 * context.resources.displayMetrics.density).toInt(), 0)
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        // No capsule, no plate, no background: «خليها بدون أي كبسولة». The words and their shadow,
        // over whatever is behind them.
        background = null
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.TOP
            topMargin = restTopPx(context)
        }
    }
}
