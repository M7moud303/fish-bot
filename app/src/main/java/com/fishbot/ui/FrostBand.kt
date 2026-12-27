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
            // The band photographs the page under it; without this it kept the first frame and the
            // blur froze while the list scrolled past. Anything scrollable tells it to shoot again.
            (value as? android.widget.ScrollView)?.setOnScrollChangeListener { _, _, _, _, _ ->
                invalidateCapture()
            }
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
    private var capturedAt = 0L
    private var lastY = Int.MIN_VALUE
    private var lastRequestAt = 0L
    private var settle: Runnable? = null

    init {
        setWillNotDraw(false)
    }

    /**
     * The darkness, as a gradient rather than a fill.
     *
     * «المفروض مش تبقا معتمه كدا ... ولا حاده كدا»: a flat scrim the height of the band read as a
     * black bar with a line under it. This is the same darkness, at its peak only where the title
     * needs it, thinning to nothing at both ends of the band, so the band has no edge of its own -
     * the page shows through and the boundary is the blur fading out.
     */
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
                // Nothing at its top edge, darkest at the screen's own edge.
                stops = floatArrayOf(0f, 1f)
                colors = intArrayOf(clear, peak)
            }
        } else if (rampOnly) {
            // Dense at the very top edge, nothing at the bottom of the view: one ramp, all of it.
            stops = floatArrayOf(0f, 1f)
            colors = intArrayOf(peak, clear)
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
        bodyPaint.shader = if (peakAt >= 0.999f) {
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
        val liveHost = if (blurred) (live ?: BackdropHost.of(this)) else null
        if (liveHost != null && liveHost.real) {
            if (!liveHost.recordingNow) {
                outlineRect.set(0f, 0f, w.toFloat(), h.toFloat())
                bandOutline.reset()
                bandOutline.addRect(outlineRect, android.graphics.Path.Direction.CW)
                // Where the page's origin is on this band's canvas: the node is drawn in the page's
                // coordinates, and the band's canvas starts at the band's own corner.
                getLocationInWindow(bandAt)
                liveHost.getLocationInWindow(hostAt)
                if (liveHost.drawBlurred(
                        canvas, bandOutline,
                        (hostAt[0] - bandAt[0]).toFloat(),
                        (hostAt[1] - bandAt[1]).toFloat()
                    )
                ) {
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
            captured = CardBlur.captureView(host, this, BLUR)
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
    const val TOP_CORE_DP = 0
    const val TOP_RAMP_DP = 88

    /** How far the fog reaches below the strip: the whole of it is the ramp. */
    const val TOP_DP = TOP_CORE_DP + TOP_RAMP_DP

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
     * The name's own line, in dp: what the fog is measured against to centre the name in it.
     *
     * 26sp of DEFAULT_BOLD sets about 30dp tall with the font's padding off; 34dp is that line with
     * a little air, and it is the box the name is drawn in, so its centre is the fog's centre.
     */
    const val TITLE_LINE_DP = 34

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
    fun top(context: Context, scrim: Int = TOP_SCRIM): FrostBand = FrostBand(
        context,
        scrim = scrim,
        hairlineAt = 0,
        // One ramp, from the screen's top edge to the button's: the fog has no solid part left.
        peakAt = 0f,
        tailDp = TOP_TAIL_DP.toFloat(),
        rampOnly = true
    )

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
    /** The band's title carries this tag, so a page can find it to shrink it as the list scrolls. */
    const val TITLE_TAG = "page_band_title"

    /**
     * Where the title sits at rest: below the band, in the page.
     *
     * A 48dp bar has no room for a 26sp name, and that is the good part of a short band - the name
     * starts in the page and climbs onto the bar as the list moves, which is what he described. It
     * sits 8dp under the band's edge at rest.
     */
    fun restTopPx(context: Context): Int {
        val d = context.resources.displayMetrics.density
        // «انا عايزه يكون تحت حافه الشاشه العلويه مباشره»: no gap above the name. It has been in the
        // middle of the fog, then a third of the way down, and both were still too low - the name
        // belongs at the top of the fog, which is where it goes when the list moves, so at rest and
        // scrolled are now nearly the same place. That is what he asked for; the fog is what moved,
        // not the name.
        return FloatingBack.statusBarInset(context) + (2 * d).toInt()
    }

    /**
     * Where it sits once the list has moved: at the top of the usable bar.
     *
     * «يصغر ويطلع فوق أول الضباب»: the end of the travel is the bar's own line, level with the way
     * back. The chevron is a 44dp circle 2dp below the strip in a 48dp bar - 2 above, 44, 2 below,
     * and that centring is deliberate, not an oversight to be "fixed" to 24 later - so its centre is
     * 24dp down and the 18sp name is centred on it at 13dp.
     */
    fun pinnedTopPx(context: Context): Int = FloatingBack.statusBarInset(context)

    /**
     * The title that collapses into the bar.
     *
     * «لما انزل بالصفحه العنوان يصغر ويطلع يقف على البار»: at rest it is 26sp low in the band; over
     * the first 56dp of scroll it shrinks to 18sp and rises to the bar's line, and it stays there for
     * the rest of the list. It runs off the scroll the page already reports - one small TextView
     * measure per scroll event, no animator, nothing allocated per frame.
     */
    fun pinTitle(title: TextView, scroll: View?, band: FrostBand?) {
        val restTop = restTopPx(title.context)
        val pinnedTop = pinnedTopPx(title.context)
        val travel = (56 * title.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        // The title is laid out once, at its resting place, and moved by translation and scale from
        // there. It used to be re-placed by setting textSize and topMargin on every scroll event,
        // and both of those requestLayout: from the first pixel of every scroll the whole door was
        // measured and laid out per frame, and the software layer the title carries allocated a new
        // offscreen bitmap at every height step. Scale and translation are draw-time properties -
        // they move the same pixels and ask for no layout.
        val restSize = 26f
        var lastScale = -1f
        var lastShift = Float.MIN_VALUE
        (title.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            if (lp.topMargin != restTop) {
                lp.topMargin = restTop
                title.layoutParams = lp
            }
        }
        title.textSize = restSize
        title.pivotY = 0f
        fun place(y: Int) {
            val t = (y.toFloat() / travel).coerceIn(0f, 1f)
            val scale = (restSize - 8f * t) / restSize
            // Always a rise, never a sink: whatever the two constants are, the climb can only take
            // the name up. Written this way round because the other form produced a title that
            // moved down 15px when pinnedTop sat below restTop.
            val rise = (restTop - pinnedTop).coerceAtLeast(0).toFloat()
            val shift = -(rise * t)
            if (scale != lastScale) {
                lastScale = scale
                title.scaleX = scale
                title.scaleY = scale
            }
            if (shift != lastShift) {
                lastShift = shift
                title.translationY = shift
                // The pivot is the top centre of the title's own box, so it shrinks upward around
                // the same point instead of drifting sideways as it narrows.
                title.pivotX = title.width / 2f
            }
        }
        place(scroll?.scrollY ?: 0)
        // The same scroll the band photographs: one listener, so the title collapsing and the band
        // shooting again cannot get out of step, and setting this one cannot take the band's away.
        scroll?.setOnScrollChangeListener { _, _, y, _, _ ->
            band?.invalidateCapture()
            place(y)
        }
    }

    fun title(context: Context, text: String): TextView = TextView(context).apply {
        tag = TITLE_TAG
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 26f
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
        // a long name centred on the bar would run under it once it has climbed. The view is sized
        // to its text now - the plate below has to be the words and nothing else - so the clearance
        // is a max width rather than side padding.
        val d = context.resources.displayMetrics.density
        val clear = (76 * d).toInt()
        maxWidth = (context.resources.displayMetrics.widthPixels - clear * 2).coerceAtLeast((120 * d).toInt())
        setPadding((18 * d).toInt(), (4 * d).toInt(), (18 * d).toInt(), (4 * d).toInt())
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        // No capsule: he asked for the box gone and a halo instead, and the halo is the shadow
        // layer above. The plate was a box around a name that needed none once the fog got short.
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
            topMargin = restTopPx(context)
        }
    }

    /**
     * The plate's own darkness, and it is not a new number.
     *
     * It is the fog's 30% scrim, the same value the bands are built from: a surface that carries
     * white words over a moving list is the problem the scrim already solves, and a second answer to
     * it would be a second material.
     */
    private const val PLATE = SCRIM
}
