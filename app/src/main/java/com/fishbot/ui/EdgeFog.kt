package com.fishbot.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.view.View

/**
 * Fog at the screen's own edge: the content under the band is blurred, and the blur dissolves into
 * the page instead of stopping at a line.
 *
 * The band does not invent a picture. It takes the same capture the 303 card takes - the page drawn
 * at a quarter of its size and blurred - and shows the slice that sits under it, masked by a
 * gradient so the edge is mist and the inner end is the page again. It refreshes when the page
 * stops scrolling, and it holds the last true frame while it moves.
 */
class EdgeFogView(private val act: Activity, private val topEdge: Boolean) : View(act) {

    private val capture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    /**
     * The page's own content, which is what this band captures. Never the decor: the band lives in
     * the decor, so drawing the decor would draw the band into its own capture and recurse.
     */
    var contentSource: View? = null

    /**
     * How heavy this band's blur is. 1 is the band as it is; higher is the heavier variant, kept
     * for comparison until he picks which reads as fog.
     */
    var radiusScale: Int = defaultRadiusScale

    /**
     * How strong the band's haze is, and how tall it is, as multipliers on the shipped values.
     * 1 is what ships; the comparison raises them so he is choosing between two things he can
     * actually see. Alpha is the lever that works: the radius only re-blurs a capture that is
     * already blurred, which is why the radius pair came out as the same picture.
     */
    var alphaScale: Float = defaultAlphaScale
    var heightScale: Float = defaultHeightScale

    /**
     * The radius the band's own corners are cut at, in pixels. The band starts at the card's bottom
     * edge, and the card's corner is round: a square band corner against a round card corner leaves
     * exactly the step he circled. Set it to the card's radius and the two curves meet.
     */
    var cornerRadiusPx: Float = 0f
    private val clipPath = android.graphics.Path()

    /**
     * The card's bottom edge, in pixels from this band's own top. Above zero the band is the card's
     * whole region: the haze is full from the page's top edge down to this line, so the card sits
     * inside it rather than above a strip of it, and it fades out below. Zero keeps the band as a
     * strip under the card.
     */
    var cardBottomPx: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                builtForH = -1
                invalidate()
            }
        }

    /** Takes a capture now, ignoring the throttle. For the comparison renders, not for the app. */
    fun forceRefresh(activity: Activity) {
        lastCaptureAt = 0L
        refresh(activity)
    }

    /** True when there is a capture to draw. The harness asserts this rather than eyeballing it. */
    val hasCapture: Boolean get() = bitmap != null

    private var bitmap: Bitmap? = null
    /** The bitmap one generation behind, kept until the next refresh so nothing in flight is freed. */
    private var retired: Bitmap? = null

    /**
     * The capture that was showing when the new one arrived. It is drawn over the new one for a
     * short fade, so a capture lands as a dissolve instead of a jump - the pop he can see now.
     */
    private var previous: Bitmap? = null
    private var fadeStart = 0L
    private var builtForH = -1
    private val src = Rect()
    private val dst = Rect()

    init {
        isClickable = false
        isFocusable = false
        isEnabled = false
    }

    private var pending: Runnable? = null
    private val retry = Runnable { refresh(act) }
    private var pendingCapture = false
    private var lastCaptureAt = 0L

    /**
     * Takes a fresh capture, but never more than a few times a second and never while the view is
     * off screen: a capture is the whole page drawn small and blurred, and doing that on every
     * layout change is what made the app heavier exactly when it was moving.
     */
    fun refresh(activity: Activity) {
        if (!isShown) return
        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < MIN_GAP_MS) {
            pending?.let { removeCallbacks(it) }
            val again = Runnable { refresh(activity) }
            pending = again
            postDelayed(again, MIN_GAP_MS - (now - lastCaptureAt))
            return
        }
        lastCaptureAt = now
        val source = contentSource
        // The card's region carries a heavier frost than a strip: the job there is to take the
        // detail out of a row going under the card, so its letterforms stay as shapes and stop
        // being a word.
        val heavy = if (topEdge && cardBottomPx > 0f) 3 else 1
        // A page that has a glass has already photographed itself once. The band is a subscriber like
        // every surface, so it reads that one capture instead of drawing the page again for a strip.
        val shared = source?.let { PageGlass.of(it)?.bitmap }
        val fresh = shared ?: if (source != null)
            CardBlur.captureView(source, this, BASE_BLUR * radiusScale * heavy)
        else CardBlur.capturePage(activity, this)
        // Retire by a generation rather than recycling on the spot. The bitmap that was current two
        // refreshes ago may still be inside a Canvas on the frame that is being drawn right now -
        // "Canvas: trying to use a recycled bitmap" is exactly that, and it is a crash on a phone,
        // not a failed test. One generation of delay is enough for any in-flight draw to finish and
        // still keeps at most two full-screen bitmaps alive.
        recycleIfOurs(retired)
        retired = previous
        previous = bitmap
        bitmap = fresh
        if (fresh == null) {
            // The page had no size yet: try again shortly rather than staying blank.
            postDelayed({ refresh(act) }, MIN_GAP_MS)
        }
        fadeStart = System.currentTimeMillis()
        invalidate()
    }

    companion object {
        /** Every band's radius multiplier. 1 is the band as shipped; the comparison sets it higher. */
        @JvmStatic
        var defaultRadiusScale: Int = 1

        /** The band's haze strength and height as shipped. The comparison raises them. */
        @JvmStatic
        var defaultAlphaScale: Float = 1.3f
        /**
         * The band's height as a multiplier on the shipped 96dp. He said the fog was too big: the
         * band now hugs the card's bottom edge over half that height and is gone before it reads
         * as a panel.
         */
        @JvmStatic
        var defaultHeightScale: Float = 0.5f

        /** The height every band asks the page for, already scaled. */
        @JvmStatic
        fun bandHeightPx(density: Float): Int = (96 * defaultHeightScale * density).toInt()

        /**
         * The height of the card's whole region: the page down to the card's top, the card, and a
         * short tail below it. The haze surrounds the card, and below its bottom edge the fade is
         * a tight band of a few millimetres rather than a long run down the page.
         */
        /**
         * How far the fade runs below the card's bottom edge, in dp. 1dp is 1/160 inch, so
         * 31.5dp is 5mm and 44.1dp is 7mm on any screen whose density is honest.
         */
        @JvmStatic
        var regionTailDp: Float = 48f

        /**
         * How far the frost reaches below the card, in dp. Separate from the visible haze tail: the
         * haze below the card is 5mm, but the frost has to reach far enough to make the text of a
         * row going under the card unreadable, and it fades out rather than ending on a line.
         */
        @JvmStatic
        var regionFrostDp: Float = 44f

        @JvmStatic
        fun regionHeightPx(density: Float, cardTopPx: Int, cardHeightPx: Int): Int =
            cardTopPx + cardHeightPx + (regionTailDp * density).toInt()

        /** Four captures a second at most, however often the page asks. */
        private const val MIN_GAP_MS = 250L

        /** Short enough to feel instant, long enough that the change is a dissolve. */
        private const val FADE_MS = 140f

        /** The band's own blur radius, in the capture's pixels. */
        private const val BASE_BLUR = 6
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // The window has a size now: this is the moment a capture is worth taking, and it is the
        // one that used to be missed because the page pinned its card before the first layout.
        if (w > 0 && h > 0) {
            removeCallbacks(retry)
            post(retry)
        }
        if (h != builtForH) {
            builtForH = h
            // Full at the edge, gone before the inner end, and eased on the way: two stops left a
            // visible place where the blur ran out and the page began again, which is the seam he
            // circled. Four stops fade in a curve instead of a ramp, so there is no line to see.
            val full = (0xB3 * alphaScale).toInt().coerceIn(0, 0xFF)
            val half = (0x5C * alphaScale).toInt().coerceIn(0, 0xFF)
            val faint = (0x1A * alphaScale).toInt().coerceIn(0, 0xFF)
            mask.shader = if (topEdge && cardBottomPx > 0f) {
                // The card's region: haze from the top of the page, through the card, and gone
                // below it. No stop where the card's bottom edge is, so the card has no band under
                // it and no line anywhere across the page.
                val t = (cardBottomPx / h.toFloat()).coerceIn(0.15f, 0.9f)
                LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(
                        Color.TRANSPARENT, Color.argb(full, 0, 0, 0), Color.argb(full, 0, 0, 0),
                        Color.argb(half, 0, 0, 0), Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.10f, t, t + (1f - t) * 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                if (topEdge) intArrayOf(
                    Color.TRANSPARENT, Color.argb(full, 0, 0, 0),
                    Color.argb(half, 0, 0, 0), Color.argb(faint, 0, 0, 0), Color.TRANSPARENT
                ) else intArrayOf(
                    // The screen's bottom edge: strongest at the edge itself, gone at the inner
                    // end. A band that faded out at the edge left the content cut sharp exactly
                    // where it runs off the screen, which is the hard edge he asked to remove.
                    Color.TRANSPARENT, Color.argb(faint, 0, 0, 0), Color.argb(half, 0, 0, 0),
                    Color.argb(full, 0, 0, 0), Color.argb(full, 0, 0, 0)
                ),
                // Never full at the band's own edge: a band whose first pixel is already at full
                // strength draws a straight line across the page, which is the seam he circled.
                // It rises within the first tenth and is gone at the far end, so the fog sits under
                // the card and dissolves into the content below it.
                if (topEdge) floatArrayOf(0f, 0.1f, 0.45f, 0.75f, 1f)
                else floatArrayOf(0f, 0.2f, 0.55f, 0.85f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    /** Frees a capture this band took itself. A page's shared capture is not ours to recycle. */
    private fun recycleIfOurs(b: Bitmap?) {
        if (b == null || b.isRecycled) return
        // Never free the two generations still on screen: the current one is being drawn and the
        // previous one is still dissolving over it. A bitmap freed while a Canvas holds it is
        // "Canvas: trying to use a recycled bitmap", which is a crash on a phone and not a warning.
        if (b === bitmap || b === previous) return
        val shared = contentSource?.let { PageGlass.of(it)?.bitmap }
        if (b === shared) return
        b.recycle()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        // Below the card: a soft black veil at 30%, carried by a gradient that fades out until it
        // is gone. Nothing here is blurred - the blur lives inside the card, which is the frosted
        // glass.
        if (topEdge && cardBottomPx > 0f) {
            val t = (cardBottomPx / h.toFloat()).coerceIn(0.15f, 0.9f)
            val scrim = Paint(Paint.ANTI_ALIAS_FLAG)
            scrim.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                // One continuous gradient: nothing at the top of the page, the full 35% at the
                // card's bottom edge, and gone again by the end of the tail. No flat stretch
                // anywhere in it.
                // The layer starts below the card and fades to nothing: nothing at the page's top,
                // nothing at the card's own bottom edge, its full strength just under the card,
                // then a gradient down to zero.
                // A soft black veil at 30% - light, not a fill. One gradient, so there is no
                // stretch at full strength and no line where it ends.
                // A cast shadow, not a haze. The darkest point is the card's own bottom edge, so the
                // card looks like it is sitting on the page and pressing into it, and the shadow
                // eases away below. Before this the darkest point was a fifth of the way down the
                // tail and there was nothing at the edge itself, which is why the card read as cut
                // out of the page rather than resting on it.
                intArrayOf(
                    0x00000000,
                    // A real cast shadow in night: deeper than before, and it falls further from
                    // the card before it goes.
                    (0x8C shl 24) or if (Surface.day) 0xFFFFFF else 0x000000,
                    (0x4D shl 24) or if (Surface.day) 0xFFFFFF else 0x000000,
                    0x00000000
                ),
                floatArrayOf(0f, t, t + (1f - t) * 0.30f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrim)
            return
        }
        // The screen's bottom edge: the same colour treatment as the layer under the card - the
        // page's own colour with a little black - full at the very bottom of the screen and gone
        // over a short band above it, so content running off the bottom dissolves instead of being
        // cut.
        if (!topEdge) {
            val veil = Paint(Paint.ANTI_ALIAS_FLAG)
            veil.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    0x00000000, 0x00000000,
                    (0xFF shl 24) or if (Surface.day) 0xFFFFFF else 0x000000
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), veil)
            return
        }
        val bmp = bitmap ?: return
        // A capture freed between the refresh and this draw is skipped rather than drawn: one frame
        // without the band is invisible, and drawing a freed bitmap is a crash.
        if (bmp.isRecycled) return
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val originLoc = IntArray(2)
        contentSource?.getLocationInWindow(originLoc)
        val originY = if (contentSource != null) originLoc[1] else loc[1]
        val originX = if (contentSource != null) originLoc[0] else loc[0]
        // The capture is the whole document: draw() on a scrolling view does not apply its own
        // scroll, the parent does. Without this the band showed the page's top on every scrolled
        // frame - the same 720px error the card had, invisible only because a band at rest sits
        // where scrollY is zero.
        val scrolled = contentSource
        val scrollY = (scrolled as? android.widget.ScrollView)?.scrollY ?: 0
        val scrollX = (scrolled as? android.widget.ScrollView)?.scrollX ?: 0
        val scale = CardBlur.CAPTURE_SCALE
        val topInBitmap = ((loc[1] - originY + scrollY) * scale).toInt()
            .coerceIn(0, (bmp.height - 1).coerceAtLeast(0))
        val bottomInBitmap = ((loc[1] - originY + h) * scale).toInt()
            .coerceIn(topInBitmap + 1, bmp.height)
        src.set(((loc[0] - originX + scrollX) * scale).toInt().coerceIn(0, bmp.width - 1),
            topInBitmap, bmp.width, bottomInBitmap)
        dst.set(0, 0, w, h)
        val layer = canvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        // Cut the band's top corners at the card's radius before anything is drawn, so the blur, the
        // lift and the mask are all shaped by the same curve and no square corner can show.
        // Clipped in BOTH cases. The rounded clip used to run only when the band did not know the
        // card's bottom - which is home - so the one page that does tell it, settings, was the one
        // page whose band kept its square corners and showed them a few pixels outside the gold card.
        if (topEdge && cornerRadiusPx > 0f) {
            val r = cornerRadiusPx.coerceAtMost(h / 2f)
            clipPath.reset()
            clipPath.addRoundRect(
                0f, 0f, w.toFloat(), h.toFloat() + r,
                floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f),
                android.graphics.Path.Direction.CW
            )
            canvas.clipPath(clipPath)
        }
        canvas.drawBitmap(bmp, src, dst, capture)
        // The outgoing capture dissolves over the new one, so the change is a fade and not a jump.
        val old = previous
        if (old != null && !old.isRecycled) {
            val t = ((System.currentTimeMillis() - fadeStart).toFloat() / FADE_MS).coerceIn(0f, 1f)
            if (t < 1f) {
                val oldTop = topInBitmap.coerceIn(0, (old.height - 1).coerceAtLeast(0))
                val oldBottom = bottomInBitmap.coerceIn(oldTop + 1, old.height)
                src.set(0, oldTop, old.width, oldBottom)
                capture.alpha = ((1f - t) * 255).toInt().coerceIn(0, 255)
                canvas.drawBitmap(old, src, dst, capture)
                capture.alpha = 255
                postInvalidateOnAnimation()
            } else {
                previous = null
                recycleIfOurs(old)
            }
            // Restore the slice for the next draw.
            src.set(0, topInBitmap, bmp.width, bottomInBitmap)
        }
        // No lift. The band used to add a faint white gradient on top of the blur because a
        // blurred copy of a pure-black page is black too, and the haze would not read. That lift
        // was a rectangle of light: on the one background colour it is what turned the band into a
        // grey slab across the top of the page. With nothing added, the band is only the blurred
        // page - invisible where the page under it is empty, and haze where rows are moving under
        // the card, which is what fog is. The mask still shapes it, so it fades out with no edge.
        // The card's region carries a little light of its own, so the haze is visible where the
        // page under it is empty: strongest around the card, gone by the bottom of the region and
        // never full at the very top, so no edge shows at the page's own top.
        if (topEdge && cardBottomPx > 0f) {
            val t = (cardBottomPx / h.toFloat()).coerceIn(0.15f, 0.9f)
            val peak = (0x12 * alphaScale).toInt().coerceIn(0, 0xFF)
            val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            liftPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    0x00FFFFFF, (peak shl 24) or 0xFFFFFF, (peak shl 24) or 0xFFFFFF, 0x00FFFFFF
                ),
                floatArrayOf(0f, 0.10f, t, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), liftPaint)
        }
        // A strip band carries a little light of its own too, so the haze reads on the one
        // background colour: on the bottom edge it is strongest at the screen's edge.
        if (!(topEdge && cardBottomPx > 0f)) {
            val peak = (0x12 * alphaScale).toInt().coerceIn(0, 0xFF)
            val stripLift = Paint(Paint.ANTI_ALIAS_FLAG)
            stripLift.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                if (topEdge) intArrayOf(
                    0x00FFFFFF, (peak shl 24) or 0xFFFFFF, (peak shl 24) or 0xFFFFFF, 0x00FFFFFF
                ) else intArrayOf(
                    0x00FFFFFF, (peak shl 24) or 0xFFFFFF, (peak shl 24) or 0xFFFFFF,
                    (peak shl 24) or 0xFFFFFF
                ),
                if (topEdge) floatArrayOf(0f, 0.12f, 0.55f, 1f) else floatArrayOf(0f, 0.3f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), stripLift)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mask)
        canvas.restoreToCount(layer)
    }
}
