package com.fishbot.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import java.lang.ref.WeakReference

/**
 * Real blur behind the 303 card.
 *
 * The card is glass, and glass with real blur shows what is actually behind it: the rows, the
 * page's own field, the text as it scrolls past. Android will not blur a view's backdrop for us,
 * so the page is drawn once into a small bitmap, that bitmap is blurred in software, and the card
 * shows it under its own gold light.
 *
 * Two rules keep it honest. The capture never includes the card itself, so the card cannot show a
 * picture of its own stale self. And the capture is only taken when the page is at rest: while a
 * scroll is still moving the card keeps the last frame that was true, and if it cannot get a fresh
 * one in [STALE_MS] it drops the blur and shows the flat metal instead of a blur of the wrong
 * content.
 */
object CardBlur {

    /** How many times the page has been captured and blurred, for the cost test. */
    @JvmField
    var captures: Int = 0

    /** The last crop rect and the space it was taken in, for the render harness. */
    @JvmField
    var lastCrop: String = "" 

    /** Off in the render harness, which draws a page without a window to photograph. */
    @JvmField
    var enabled: Boolean = true

    /** How long after the last scroll event the page counts as at rest. */
    private const val SETTLE_MS = 120L

    /** Past this age a capture is no longer the truth, and the card falls back to flat metal. */
    const val STALE_MS = 600L

    /** The capture is drawn at this fraction of the page's size, which is what makes it cheap. */
    private const val SCALE = 0.25f

    /** Two box passes at this radius, upscaled by four, is a heavy, soft blur. */
    private const val BLUR_RADIUS = 6

    /**
     * The card's own capture is finer than the bands': half scale instead of a quarter, because a
     * 6-pixel kernel at a quarter scale is 1.5 pixels of the real page - a smear, not frost. At half
     * scale a radius of 14 is 7 real pixels, and run twice it reads as glass.
     */
    private const val CARD_SCALE = 0.5f
    /**
     * The fallback's blur radius, in the fallback crop's own pixels.
     *
     * This path blurs a quarter-scale page crop, so a radius here is four screen pixels: 14 read as
     * 56 screen pixels against the primary path's 16, which is why the card had two different
     * looks depending on which path ran. For two box passes of width w = 2r + 1 the sigma is
     * sqrt((w^2 - 1) / 6): r = 16 at 1:1 is sigma 13.5 screen px, and 4 at quarter scale is sigma
     * 3.0 in crop pixels, which is 12 screen px - close enough that the two paths match.
     *
     * The rule for the next capture scale: this radius is in screen pixels divided by the capture
     * scale. It is a unit mismatch, and a unit mismatch comes back every time a new scale is added.
     */
    private const val CARD_BLUR = 4

    /**
     * The radius for the card's 1:1 capture: the page's own radius carried up by the same factor the
     * capture was scaled by. A quarter-scale picture blurred by 4 and a full-scale picture blurred
     * by 16 are the same softness - but only the second one still has the row in it, so it reads as
     * a blurred row instead of a smear.
     */
    private const val CARD_BLUR_1TO1 = 16

    /**
     * The opaque base the glass is laid on: the page's own floor colour. The rows are translucent, so
     * without it the capture is translucent too and the page shows through the card sharp.
     */
    /**
     * Draws a page capture at full strength over the floor.
     *
     * The capture is only as opaque as what it photographed, and a row's fill is 0x9E181A1F, so a
     * blurred row arrives at 62% and composites over the floor at 62% - the blur is there and mostly
     * replaced by the floor colour, which is why the card read as a flat block with glass under it.
     * Scaling the alpha back to full keeps the colour the row has and makes it opaque, so what shows
     * through the card is entirely blurred page, at its own strength, with nothing sharp in it: the
     * floor is what stops the sharp page, not a dimmer.
     */
    private val solidPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val cm = android.graphics.ColorMatrix()
        cm.setScale(1f, 1f, 1f, 255f / 0x9E.toFloat())
        colorFilter = android.graphics.ColorMatrixColorFilter(cm)
    }

    private val GLASS_FLOOR: Int = 0xFF14171C.toInt()
    private val DAY_GLASS_FLOOR: Int = 0xFFF3F4F6.toInt()

    /**
     * How dark the dimming sheet inside the card is. Off.
     *
     * The letters he could read inside the card were never the blur: they were the page's own sharp
     * rows bleeding through a capture that is only 62% opaque (a row's fill is 0x9E181A1F) under a
     * body that is 40% opaque. The opaque floor in capture() closed that at the source, so the sheet
     * has nothing left to kill and everything to cost: on the toolchain's numbers it took the card's
     * interior from 20.37 of structure to 11.14 at 60% and 10.22 at 50%, which is a dead block.
     *
     * It stays as a switch rather than being deleted, because the one thing that would bring the
     * letters back is the floor not being opaque, and this is the number to reach for if it does.
     */
    // «لازم يبان بلور»: the sheet was fully off, so nothing behind the card showed and the face
    // read as paint. It is on now, light enough that the rows still read as a shape under the
    // amber rather than as a flat fill: 20% black over the capture.
    private const val SCRIM_ALPHA = 0x33

    /**
     * The blurred body, clipped to the card's own corner in its own draw pass. The card's
     * clipToOutline is not enough on every renderer, and an unclipped rectangle of blur fills the
     * corner the plate's curve cuts away - a dark wedge at each of the four corners.
     */
    private class RoundBlur(context: android.content.Context, private val density: Float) : ImageView(context) {
        private val clipPath = android.graphics.Path()
        private val box = android.graphics.RectF()

        override fun onDraw(canvas: android.graphics.Canvas) {
            val r = Math.min(
                Surface.ROW_RADIUS_DP * density,
                Math.min(width, height) / 2f
            )
            clipPath.reset()
            box.set(0f, 0f, width.toFloat(), height.toFloat())
            clipPath.addRoundRect(box, r, r, android.graphics.Path.Direction.CW)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            super.onDraw(canvas)
            canvas.restoreToCount(save)
        }
    }

    /**
     * The dimming layer: a dark sheet inside the card's own outline, over the blurred backdrop and
     * under the card's gold and its digits.
     *
     * It takes the contrast out of whatever is behind the card without touching the card's own marks.
     * Raising the body alpha could not do that: it flattens the gold along with the rows. The sheet is
     * clipped to the card's own radius, so it cannot show a corner outside the curve.
     */
    private class Scrim(
        context: android.content.Context,
        private val density: Float,
        private val sheetAlpha: Int
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val clipPath = android.graphics.Path()
        private val box = android.graphics.RectF()

        init {
            isClickable = false
            isFocusable = false
            paint.color = Color.argb(sheetAlpha, 0, 0, 0)
        }

        override fun onDraw(canvas: Canvas) {
            val r = Math.min(
                Surface.ROW_RADIUS_DP * density,
                Math.min(width, height) / 2f
            )
            clipPath.reset()
            box.set(0f, 0f, width.toFloat(), height.toFloat())
            clipPath.addRoundRect(box, r, r, android.graphics.Path.Direction.CW)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            canvas.restoreToCount(save)
        }
    }

    private class Holder(
        val card: WeakReference<ViewGroup>,
        val blur: WeakReference<ImageView>,
        val sheen: WeakReference<Sheen>,
        val host: WeakReference<View>
    ) {
        var lastCaptureAt = 0L
        var hasCapture = false
        /** One capture is queued for the next frame, so a fast scroll does not queue a hundred. */
        var framePending = false
        /** Refreshes the capture once the page stops moving. */
        val settle = Runnable { refresh(this) }
    }

    private val holders = ArrayList<Holder>()

    /**
     * Turns [card] into blurred glass with the gold light on top. [scrollHost] is the thing that
     * moves under it, so the capture is refreshed when it stops.
     */
    fun install(activity: Activity, card: FrameLayout, scrollHost: View?, bodyAlpha: Float = 0.5f) {
        if (!enabled) {
            // No capture path: the card is plain metal, which is the same fallback the phone uses.
            card.background = GoldPlate(activity.resources.displayMetrics.density)
            return
        }
        val density = activity.resources.displayMetrics.density
        val radius = Mark303.RADIUS_DP * density

        val blur = RoundBlur(activity, density).apply {
            // The bitmap is already exactly the card's own rectangle, so it maps 1:1. CENTER_CROP
            // here was the defect: it showed the centre of the whole window magnified into the
            // card, which is a different part of the page from the one behind the card.
            scaleType = ImageView.ScaleType.FIT_XY
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val sheen = Sheen(activity, density, bodyAlpha).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val scrim = Scrim(activity, density, SCRIM_ALPHA).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        card.background = null
        // Order is the whole point: the blur at the bottom, the dimming sheet over it, the card's own
        // gold and rim above the sheet so they keep their contrast, and the page's content on top of
        // that. Nothing the sheet covers is the card's own mark.
        card.addView(blur, 0)
        card.addView(scrim, 1)
        card.addView(sheen, 2)
        card.clipToOutline = true
        // The card casts its own shadow. It used to be the fog band's job, and when the fog went the
        // card ended on a hard cut with nothing under it - a card that stops rather than sits. The
        // elevation shadow follows the outline above, which is the card's own radius.
        card.elevation = 6f * density
        card.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                // The outline is what the elevation shadow is cast from. It has to be the same
                // radius the plate itself is drawn at, or the shadow's corners sit outside the
                // card's curve and read as a black wedge at each of the four corners.
                val shorter = Math.min(v.width, v.height).toFloat()
                val r = Math.min(Surface.ROW_RADIUS_DP * density, shorter / 2f)
                outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }

        // No dark halo behind the card: it is a blurred near-black ring, and at the card's four
        // corners it showed outside the card's curve as a black wedge on the one background
        // colour. The card floats on its own elevation shadow, which follows its radius, and the
        // page's haze carries the depth around it.

        val holder = Holder(WeakReference(card), WeakReference(blur), WeakReference(sheen), WeakReference(scrollHost))
        holders.add(holder)
        holders.removeAll { it.card.get() == null }

        // The card's own layout changes: the outline follows its radius, and the backdrop is taken
        // again, because a card that has moved or resized is showing the wrong rectangle of page.
        card.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            card.invalidateOutline()
            refresh(holder)
        }

        // Content changing under the card, without a scroll: a row added, a row's height changing,
        // text appearing. The scroll's child is the column the page is built into, so its layout is
        // the signal. refresh() is throttled to 250ms, so this cannot capture on every frame.
        (scrollHost as? ViewGroup)?.let { scroll ->
            (scroll.getChildAt(0) as? View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                refresh(holder)
            }
        }

        if (scrollHost != null) {
            // One listener for the page, not one per card. setOnScrollChangeListener replaces the
            // previous one, so a rebuild cannot stack them; the tree-observer listener beside it
            // could, and every dead card kept marking itself on every scroll.
            scrollHost.setOnScrollChangeListener { _, _, _, _, _ ->
                holders.forEach { live ->
                    markMoving(live)
                    // The card's glass is a picture of the page, so it has to be re-taken while the
                    // page moves: holding the last capture until the scroll settles is the beat of
                    // lag he sees between the card and the rows under it. One capture per frame,
                    // not one per scroll event.
                    requestFrameCapture(live)
                }
            }
        }
        // First frame: the page is laid out, so the capture is worth taking.
        card.post { capture(holder, force = true) }
        // The first capture can land on a frame the page has not finished painting: the list is laid
        // out but its rows are not drawn yet, and the card would carry that half-drawn frame for as
        // long as nothing else moves. One frame later it is the real page.
        card.postDelayed({ capture(holder, force = true) }, 64L)
    }

    /** Takes a capture now for every card on this activity. For the render harness, not the app. */
    @JvmStatic
    fun forceCapture(activity: Activity) {
        holders.toList().forEach { h ->
            if (h.card.get()?.context === activity) capture(h, force = true)
        }
    }

    /** Re-takes the card's capture on the next frame, at most once per frame. */
    private fun requestFrameCapture(holder: Holder) {
        if (holder.framePending) return
        val card = holder.card.get() ?: return
        holder.framePending = true
        card.postOnAnimation {
            holder.framePending = false
            capture(holder, force = false)
        }
    }

    /** A scroll is under way: the card holds what it has until the page stops. */
    private fun markMoving(holder: Holder) {
        val card = holder.card.get() ?: return
        card.removeCallbacks(holder.settle)
        card.postDelayed(holder.settle, SETTLE_MS)
        // The last capture stays on screen while the page moves. It used to fall back to solid
        // metal once it was older than STALE_MS, which turned the glass off in the middle of a long
        // drag or a fling - the one moment the card is most looked at. A slightly stale blur is
        // better than the material disappearing; the card is only metal when it has never had a
        // capture at all.
        val sheen = holder.sheen.get() ?: return
        sheen.opaque = !holder.hasCapture
    }

    private fun refresh(holder: Holder) {
        // The card is not captured while its page is off screen or hidden: two live pages in one
        // window would otherwise both pay for it on every move.
        val card = holder.card.get() ?: return
        if (!card.isShown) return
        val now = System.currentTimeMillis()
        if (now - holder.lastCaptureAt < 250L) return
        capture(holder, force = false)
    }

    private fun capture(holder: Holder, force: Boolean) {
        val card = holder.card.get() ?: return
        val blur = holder.blur.get() ?: return
        val sheen = holder.sheen.get() ?: return
        if (card.width <= 0 || card.height <= 0) return
        val activity = card.context as? Activity ?: return
        val root = activity.window?.decorView
        val host = holder.host.get()?.takeIf { it.width > 0 && it.height > 0 }
        // A host is enough on its own: the list draws without a window, which is what lets a render
        // show the glass instead of a flat plate.
        if (root == null && host == null) return
        val loc = IntArray(2)
        card.getLocationInWindow(loc)
        if (root != null) {
            val rootLoc = IntArray(2)
            root.getLocationInWindow(rootLoc)
            if (loc[0] - rootLoc[0] < 0 || loc[1] - rootLoc[1] < 0) return
        }

        // The list is what shows through the card, so the list is what gets photographed. The whole
        // window used to be, and everything else in the window came with it: the page's top fog band
        // is drawn over the card's own rectangle, so whatever that band draws lands inside the card's
        // glass - which is a band of light across the card's top that no render reproduces, because
        // the harness has views but no window. The list is also the only thing that can be behind the
        // card, so the card's rectangle of the list is exactly the glass.
        val source: View = host ?: root ?: return
        val sourceLoc = IntArray(2)
        source.getLocationInWindow(sourceLoc)
        val smallW = (source.width * CARD_SCALE).toInt().coerceAtLeast(1)
        val smallH = (source.height * CARD_SCALE).toInt().coerceAtLeast(1)
        // The card's own rectangle, in the source's coordinates. The capture is cropped to it, so the
        // glass shows the pixels that are actually behind the card and nothing else.
        val cardLeft = loc[0] - sourceLoc[0]
        val cardTop = loc[1] - sourceLoc[1]
        // The page's own capture, when this card's page has one: the card is a subscriber like every
        // other surface, so it never draws the page a second time for itself.
        val sharedPage = host?.let { PageGlass.of(it) }?.bitmap
        // The crop is only taken when it lands inside the bitmap. A rect that runs past an edge does
        // not fail, it clamps to the last row of pixels and returns one colour - a perfectly flat
        // interior, unaffected by anything, which is exactly what a wrong coordinate space looks
        // like. Out of bounds falls back to this card's own capture instead.
        val cropOk = sharedPage != null && !sharedPage.isRecycled && run {
            val hl = IntArray(2)
            host!!.getLocationInWindow(hl)
            // draw() on a scrolling view does not apply its own scroll: the offset is applied by
            // the parent when it draws the child, and here the child is drawn directly. So the
            // capture is the whole document, not the visible strip, and the card's place in it is
            // its window position plus how far the page has scrolled.
            // This crop is taken from the page's own bitmap, not from this card's, so it is read
            // with the scale that bitmap was captured at: PageGlass.SCALE. CARD_SCALE belongs to
            // the card's own capture at :376 and nowhere else. The two are both 0.5 today, which
            // is exactly why reading the wrong one went unnoticed: the day one of them changes,
            // the card's rectangle points at a different part of the page and the glass shows the
            // wrong crop - the same failure the page glass had when it was 0.5 against 0.25.
            val shared = com.fishbot.ui.PageGlass.SCALE
            val cx = ((loc[0] - hl[0] + host!!.scrollX) * shared).toInt()
            val cy = ((loc[1] - hl[1] + host!!.scrollY) * shared).toInt()
            val cw = (card.width * shared).toInt()
            val ch = (card.height * shared).toInt()
            lastCrop = "card=${loc[0]},${loc[1]} host=${hl[0]},${hl[1]} " +
                "scroll=${host!!.scrollX},${host!!.scrollY} " +
                "rect=$cx,$cy,${cx + cw},${cy + ch} page=${sharedPage.width}x${sharedPage.height}"
            cx >= 0 && cy >= 0 && cw > 0 && ch > 0 &&
                cx + cw <= sharedPage.width && cy + ch <= sharedPage.height
        }
        val bitmap = if (cropOk) runCatching {
            // 1:1. The card's rectangle of the list is photographed at the screen's own resolution
            // instead of being cut out of the quarter-scale page, then blurred once at the radius
            // that keeps the page's softness at this scale. The crop of the quarter-scale page was
            // one pixel per four screen pixels: a row that slid under the card arrived as a handful
            // of samples and left as a blob. Same glass, four times the detail, and the buffer is
            // the card's own size rather than the page's.
            val hLoc = IntArray(2)
            host!!.getLocationInWindow(hLoc)
            val x = loc[0] - hLoc[0] + host!!.scrollX
            val y = loc[1] - hLoc[1] + host!!.scrollY
            val w = card.width.coerceAtLeast(1)
            val h = card.height.coerceAtLeast(1)
            val sharp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sharpCanvas = Canvas(sharp)
            sharpCanvas.drawColor(if (Surface.day) DAY_GLASS_FLOOR else GLASS_FLOOR)
            // The list draws without its own scroll (the parent applies it), so the card's place in
            // the document is its window position plus how far the page has scrolled.
            sharpCanvas.translate(-x.toFloat(), -y.toFloat())
            val alpha = card.alpha
            card.alpha = 0f
            runCatching { host!!.draw(sharpCanvas) }
            card.alpha = alpha
            boxBlur(sharp, CARD_BLUR_1TO1)
            sharp
        }.getOrNull() else runCatching {
            val page = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(page)
            canvas.scale(CARD_SCALE, CARD_SCALE)
            // The card must not photograph itself: for the length of this draw it is invisible.
            val alpha = card.alpha
            card.alpha = 0f
            runCatching { source.draw(canvas) }
            card.alpha = alpha
            // No scrim: the blur is the whole treatment. A 90-alpha black wash over the capture
            // was there to make the gold light read on a bright page, and it dulled the glass.
            val x = (cardLeft * CARD_SCALE).toInt().coerceIn(0, (smallW - 1).coerceAtLeast(0))
            val y = (cardTop * CARD_SCALE).toInt().coerceIn(0, (smallH - 1).coerceAtLeast(0))
            val w = (card.width * CARD_SCALE).toInt().coerceIn(1, (smallW - x).coerceAtLeast(1))
            val h = (card.height * CARD_SCALE).toInt().coerceIn(1, (smallH - y).coerceAtLeast(1))
            val cropped = Bitmap.createBitmap(page, x, y, w, h)
            if (cropped !== page) synchronized(captureLock) { page.recycle() }
            // The rows are 62% opaque (Surface.ROW_FILL, 0x9E181A1F), so a capture of them carries 62%
            // alpha - and a 62% layer cannot hide the page behind it. The sharp row text he could read
            // inside the card was never the blur: it was the page's own rows bleeding past a
            // translucent blur, under a body that is only 40% opaque. Laying the crop on the page's
            // floor first makes the glass opaque, so the only thing inside the card is the blurred
            // page, and the radius can stay where the rows still read as shapes.
            val glass = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
            val glassCanvas = Canvas(glass)
            glassCanvas.drawColor(if (Surface.day) DAY_GLASS_FLOOR else GLASS_FLOOR)
            glassCanvas.drawBitmap(cropped, 0f, 0f, solidPaint)
            synchronized(captureLock) { cropped.recycle() }
            boxBlur(glass, CARD_BLUR)
            glass
        }.getOrNull() ?: run {
            sheen.opaque = true
            return
        }
        // Instrumentation, always on but harmless: one line of state per capture, so the harness can
        // say which bitmap the card is actually showing instead of dumping the page's and assuming.
        lastCaptureInfo = describe("card", bitmap) + " crop=" + lastCrop
        blur.setImageBitmap(bitmap)
        blur.visibility = View.VISIBLE
        sheen.opaque = false
        holder.lastCaptureAt = System.currentTimeMillis()
        holder.hasCapture = true
        if (force) card.invalidate()
    }

    /**
     * The page drawn small, blurred, ready to be shown through glass. The card and the edge bands
     * both come through here, so there is one capture path in the app, not two.
     */
    /** Captures one view, not the whole window: the page's content, never the band itself. */
    fun captureView(source: View, skip: View, radius: Int = BLUR_RADIUS): Bitmap? = synchronized(captureLock) {
        captureViewLocked(source, skip, radius)
    }

    private fun captureViewLocked(source: View, skip: View, radius: Int): Bitmap? {
        val alpha = skip.alpha
        skip.alpha = 0f
        val bmp = captureSource(source, radius)
        skip.alpha = alpha
        return bmp
    }

    /**
     * One view drawn small and blurred, with nothing skipped. The page glass calls this: the caller
     * has already arranged for every surface on the page to stand aside, so there is no single view
     * to hide.
     */
    /**
     * One lock around every capture and every recycle. A capture allocates a full-screen bitmap,
     * draws into it and hands it to a shader; a recycle frees one that a Canvas may still be drawing.
     * Those two must never overlap, and they were not mutually exclusive.
     */
    @JvmField
    val captureLock = Any()

    /** The last capture the card took: size and structure, for the render harness. */
    @JvmField
    var lastCaptureInfo: String = "none"

    /** Size and standard deviation of a bitmap's luminance, sampled on a grid. */
    fun describe(tag: String, b: Bitmap?): String {
        if (b == null) return tag + "=null"
        if (b.isRecycled) return tag + "=recycled"
        var sum = 0.0
        var sum2 = 0.0
        var n = 0
        val stepX = (b.width / 24).coerceAtLeast(1)
        val stepY = (b.height / 24).coerceAtLeast(1)
        // One read per sampled row instead of one read per sampled pixel. getPixels hands back the
        // same ARGB values for the same coordinates, so the numbers below cannot move, but this is
        // at most 25 JNI calls instead of 625 - and it runs on the main thread, inside a layout
        // callback, on every capture.
        val row = IntArray(b.width)
        var y = 0
        while (y < b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            var x = 0
            while (x < b.width) {
                val p = row[x]
                val l = (android.graphics.Color.red(p) * 0.299 +
                    android.graphics.Color.green(p) * 0.587 +
                    android.graphics.Color.blue(p) * 0.114)
                sum += l
                sum2 += l * l
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) return tag + "=empty"
        val mean = sum / n
        val sd = Math.sqrt((sum2 / n - mean * mean).coerceAtLeast(0.0))
        return String.format("%s=%dx%d mean=%.1f std=%.2f", tag, b.width, b.height, mean, sd)
    }

    fun captureSource(
        source: View,
        radius: Int = BLUR_RADIUS,
        /**
         * The scale the capture is taken at, in page pixels per bitmap pixel. It has to be the same
         * number the readers use when they map a view's rectangle into this bitmap: a capture taken
         * at a quarter and read as a half draws a different part of the page, stretched, and where
         * the misplaced rectangle runs past the edge the surface gives up and falls back to a plain
         * fill. That is why this is a parameter and not this class's own constant.
         */
        scale: Float = SCALE
    ): Bitmap? = runCatching {
        captures++
        val smallW = (source.width * scale).toInt().coerceAtLeast(1)
        val smallH = (source.height * scale).toInt().coerceAtLeast(1)
        if (smallW <= 1 || smallH <= 1) return null
        val bmp = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        // The field is not part of the page. AppBackdrop is the content view's background, so any
        // path that draws an ancestor of it photographs the field along with the content - and a
        // blurred gold radial inside the glass is a smudge, not glass. It comes out for the draw
        // and goes straight back; the field on screen is never touched.
        val field = (source.rootView?.findViewById<View>(android.R.id.content))?.background
        val keep = (field as? android.graphics.drawable.Drawable)?.alpha ?: 255
        (field as? android.graphics.drawable.Drawable)?.alpha = 0
        runCatching { source.draw(canvas) }
        (field as? android.graphics.drawable.Drawable)?.alpha = keep
        boxBlur(bmp, radius)
        bmp
    }.getOrNull()

    fun capturePage(activity: Activity, skip: View): Bitmap? = runCatching {
        captures++
        val root = activity.window?.decorView ?: return null
        val smallW = (root.width * SCALE).toInt().coerceAtLeast(1)
        val smallH = (root.height * SCALE).toInt().coerceAtLeast(1)
        if (smallW <= 1 || smallH <= 1) return null
        val bmp = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(SCALE, SCALE)
        val alpha = skip.alpha
        skip.alpha = 0f
        runCatching { root.draw(canvas) }
        skip.alpha = alpha
        boxBlur(bmp, BLUR_RADIUS)
        bmp
    }.getOrNull()

    /** The capture scale, so a caller can map screen pixels onto the small bitmap. */
    const val CAPTURE_SCALE = SCALE

    /** A separable box blur, run twice: cheap, and at a quarter scale it reads as real glass. */
    private fun boxBlur(src: Bitmap, radius: Int) {
        val w = src.width
        val h = src.height
        if (radius < 1 || w < 2 || h < 2) return
        // The two arrays the passes need, kept between captures. A card is blurred at the card's own
        // size four times a second while the page moves, and the page glass at the page's size beside
        // it - and every one of those allocated a fresh w*h pair: on a 1:1 card that is two megabytes
        // each, so a page with three cards was handing the collector nearly fifty megabytes a second on
        // the main thread, which is a collection pause in the middle of the scroll the glass exists to
        // keep smooth. The pair grows and is never shrunk, and the passes only touch the first w*h
        // entries - the row index is y*w and the column index is x - so a pair bigger than this capture
        // is still the right pair, and a smaller one is replaced rather than read past its end.
        //
        // Under the same lock as every other capture and recycle: the card's blur runs on the main
        // thread and the page's runs under captureLock already, so this is reentrant where it is already
        // held and a no-op where it is not contended.
        synchronized(captureLock) {
            val need = w * h
            val pix = blurPixels?.takeIf { it.size >= need } ?: IntArray(need).also { blurPixels = it }
            val tmp = blurTmp?.takeIf { it.size >= need } ?: IntArray(need).also { blurTmp = it }
            src.getPixels(pix, 0, w, 0, 0, w, h)
            repeat(2) {
                blurPass(pix, tmp, w, h, radius, true)
                blurPass(tmp, pix, w, h, radius, false)
            }
            src.setPixels(pix, 0, w, 0, 0, w, h)
        }
    }

    /** The blur's two working arrays, kept across captures. See [boxBlur]. */
    private var blurPixels: IntArray? = null
    private var blurTmp: IntArray? = null

    private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val span = r * 2 + 1
        if (horizontal) {
            for (y in 0 until h) {
                var a = 0; var rr = 0; var gg = 0; var bb = 0
                val row = y * w
                for (i in -r..r) {
                    val c = src[row + i.coerceIn(0, w - 1)]
                    a += c ushr 24; rr += (c shr 16) and 0xFF; gg += (c shr 8) and 0xFF; bb += c and 0xFF
                }
                for (x in 0 until w) {
                    dst[row + x] = ((a / span) shl 24) or ((rr / span) shl 16) or ((gg / span) shl 8) or (bb / span)
                    val out = src[row + (x - r).coerceIn(0, w - 1)]
                    val inn = src[row + (x + r + 1).coerceIn(0, w - 1)]
                    a += (inn ushr 24) - (out ushr 24)
                    rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                    gg += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                    bb += (inn and 0xFF) - (out and 0xFF)
                }
            }
        } else {
            for (x in 0 until w) {
                var a = 0; var rr = 0; var gg = 0; var bb = 0
                for (i in -r..r) {
                    val c = src[i.coerceIn(0, h - 1) * w + x]
                    a += c ushr 24; rr += (c shr 16) and 0xFF; gg += (c shr 8) and 0xFF; bb += c and 0xFF
                }
                for (y in 0 until h) {
                    dst[y * w + x] = ((a / span) shl 24) or ((rr / span) shl 16) or ((gg / span) shl 8) or (bb / span)
                    val out = src[(y - r).coerceIn(0, h - 1) * w + x]
                    val inn = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                    a += (inn ushr 24) - (out ushr 24)
                    rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                    gg += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                    bb += (inn and 0xFF) - (out and 0xFF)
                }
            }
        }
    }

    /** The gold light, drawn over the blurred glass instead of over a flat fill. */
    private class Sheen(context: android.content.Context, density: Float, bodyAlpha: Float) : View(context) {
        // PROBE, throwaway: does this plate draw at all, and are its bounds real?
        private val d = density
        private val probe = Paint(Paint.ANTI_ALIAS_FLAG)
        private val probeEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.GREEN
            strokeWidth = 2f * d
        }
        private val probePath = android.graphics.Path()
        private val probeBox = android.graphics.RectF()

        /**
         * The page's own colour, the same floor the rows lay under their glass - and it has to
         * follow the theme. This was the dark band around the 303 card: the floor was #14171C in
         * both themes, the plate over it is translucent, so in daylight the metal's dark end read
         * as a black band above and below the face and as a near-black line under the card.
         * A getter, because the stage is built once and the theme is set after it.
         */
        private val FLOOR: Int get() = if (Surface.day) 0xFFF3F4F6.toInt() else 0xFF14171C.toInt()
        private val plate = GoldPlate(density, bodyAlpha)

        /** True when there is no honest blur to show: the card is plain metal. */
        var opaque: Boolean = true
            set(value) {
                if (field != value) {
                    field = value
                    invalidate()
                }
            }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            // setBounds(left, top, right, bottom), never bounds.set(...): mutating the rect in place
            // does not fire onBoundsChange, which is how the plate's own rect stayed empty.
            plate.setBounds(0, 0, w, h)
            // Assigning bounds only marks the shape stale; rebuild it here or the card draws an
            // empty face and shows the page's floor instead of its gold.
            plate.refresh()
        }

        /** The card's own floor, under the gold: the page's colour, opaque. */
        private val floor = Paint().apply { color = FLOOR }
        private val floorPath = android.graphics.Path()
        private val floorBox = android.graphics.RectF()

        override fun onDraw(canvas: Canvas) {
            // One plate, always. `solid` was the opaque body drawn when there was no capture, and it
            // is why the card could be two different objects: a brass slab with nothing behind it
            // and a glass with gold in it over the page. He asked for gold, not for the banner to
            // become a block, so the face is always the translucent plate and the gold is always a
            // tint over what is behind it - the same card in the harness as on the phone.
            //
            // But the plate is translucent, and the only other opaque thing in the card is the
            // capture. With no capture - the first frames after a scroll, or any frame where
            // capture() returned early - the sharp page showed straight through the face. So when
            // there is no blurred picture to sit on, the card lays its own floor first: the page's
            // colour, opaque, so the card is never a window and never sharp.
            if (opaque) {
                // Clipped to the plate's own corner: the floor is a square rect, so unclipped it
                // showed a dark 90-degree wedge outside the gold's arc at all four corners - the
                // defect he kept circling. The floor is under the card, so it has to be the card's
                // shape, not the view's.
                val r = Math.min(Surface.ROW_RADIUS_DP * d, Math.min(width, height) / 2f)
                floorPath.reset()
                floorBox.set(0f, 0f, width.toFloat(), height.toFloat())
                floorPath.addRoundRect(floorBox, r, r, android.graphics.Path.Direction.CW)
                val save = canvas.save()
                canvas.clipPath(floorPath)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), floor)
                canvas.restoreToCount(save)
            }
            // The magenta probe served its purpose: the plate draws, at the right bounds, with
            // nothing over it. The stage probe is inside GoldPlate.draw now.
            plate.draw(canvas)
        }
    }
}
