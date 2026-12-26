package com.fishbot.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.View

/**
 * Cost switches for the card material. Each one is a layer of the same look, so the bench can draw
 * a page with one layer off and say what that layer costs. Nothing in the app flips them: the
 * defaults are the look.
 */
object DrawCost {
    /** Bake the whole card once into a bitmap and blit it, instead of redrawing its layers. */
    @JvmField var bake: Boolean = true
    /**
     * Off. The halo was a 3dp stroke of 8% white just outside the shape, to separate a card from a
     * black field. With the depth band under every surface and the rim on it, the separation comes
     * from the piece itself, and all the halo did was put a pale glow on the outside of the edge -
     * which on the home rows reads as a white smudge at the bottom-left corner of every card below
     * the fold.
     */
    @JvmField var halo: Boolean = false
    /**
     * Off. The grain was anti-banding cover for a ramp, and on these fills it was the grain itself
     * that showed: the render measured std 9.5 on an 80 fill for the rows and std 0.0 for the card,
     * which carries no grain at all. A fill with a 14% ramp does not band enough to need it, and
     * +/-12% noise is not a dither, it is texture. Kept as a switch so it can be brought back on a
     * ramp that actually bands.
     */
    @JvmField var grain: Boolean = false
    @JvmField var glass: Boolean = true
    /**
     * Off. Whether a row shows the page's capture inside itself.
     *
     * A row sits at the top of the page: at its own position in the capture it finds its own
     * pixels, so its slice is a blurred picture of itself painted back inside itself - the soft blob
     * at the bottom-left of every row below the fold, which no offset fixes because the offset is
     * not the bug. The card above the list is the only surface with something genuinely behind it;
     * the rows have the page's flat colour and nothing else, so they wear the floor, the rim and the
     * depth and no slice. One flag to put it back if he ever wants the rows to sample a page.
     */
    @JvmField var rowSlice: Boolean = false
    /** The piece's thickness under every surface: a few dp of the body's own colour. */
    @JvmField var depth: Boolean = true
    /** The face's fill. A bisection switch, on by default. */
    @JvmField var fill: Boolean = true
    /** The rim hairline. A bisection switch, on by default. */
    @JvmField var rim: Boolean = true
    /**
     * Off. The specular wash - a soft radial anchored at the card's top-left corner, reaching 46% of
     * the width and 42% of the height. On a wide row it is a bright gradient across the left of the
     * card, brightest at the corner, and it is the pale patch he keeps pointing at: it is drawn on
     * every surface that is not glass, which is every home row, and no amount of turning off the
     * glass layers touched it. Nothing soft stays inside the outline - "لا فرق بين اللمعه و البقعه".
     */
    @JvmField var shine: Boolean = false

    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }
    fun clear() = cache.evictAll()
}

/**
 * The card material: one smoked glass, drawn the way the 303 hero draws it.
 *
 * Two looks live here, chosen by [Chrome.cardMaterial]:
 *
 *  - GLASS (his default): the five layers of the hero card - a low white body tint, a soft light
 *    from the upper left, the aqua-to-gold refraction ring on the inside edge and the hairline rim.
 *    The light always comes from the upper left, never mirrored for RTL, and its intensity follows
 *    the element's height so a small row does not blow out while a tall panel does not go flat.
 *  - FLAT (build 175): the dark fill with the vertical specular over the top third.
 *
 * Either way the corner is a plain circular arc at the spec's radius. Everything is built when the
 * bounds change, so drawing allocates nothing.
 */
class RowDrawable(
    private val fill: Int,
    /** The fill at the bottom edge: a gradient reads as depth, one flat fill reads as grey. */
    private val fillBottom: Int = fill,
    /** Corner radius in pixels, or a negative value for a full round (a disc). */
    private val radiusPx: Float,
    private val rimTop: Int,
    private val rimBottom: Int,
    private val strokePx: Float,
    /** The flat look's specular: #14FFFFFF at the top edge fading to nothing by 35% of the height. */
    private val specular: Int = 0,
    /** True for the smoked glass, false for the flat card of 175. */
    private val glass: Boolean = false,
    /** The screen density, so the light can be scaled by the element's real height. */
    private val density: Float = 1f,
    /** The body tint: the hero's is 24. */
    private val tintAlpha: Int = 24,
    /**
     * One rounding language: a corner is this fraction of the surface's shorter side, like the 303
     * badge. [maxRadiusPx] keeps a big panel from turning into a lozenge.
     */
    private val radiusFraction: Float = 0f,
    private val maxRadiusPx: Float = Float.MAX_VALUE,
    /** A floor for the proportion, when a caller wants one. */
    private val minRadiusPx: Float = 0f,
    /**
     * The opaque floor under the material, or 0 to follow the theme. A caller that must not move
     * with the page theme - the floating bubble, which is dark over any game - passes its own.
     */
    private val floor: Int = 0
) : Drawable() {

    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    /**
     * The live blurred backdrop. One capture is shared by every surface on the page, and this
     * surface draws its own rectangle of it under the material, so the fill lets it through. It
     * never captures anything itself: that is what keeps twenty rows from being twenty page draws.
     */
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassFloor = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassMatrix = android.graphics.Matrix()
    private var glassShader: android.graphics.BitmapShader? = null
    private var glassShaderFor: Bitmap? = null
    private var glassResolved = false
    private var glassPage: PageGlass.Glass? = null

    /** The card's own thickness: how far the face sits above the piece's bottom edge. */
    // Thickness, not a line: his file shows ~6px of side face, which is a photograph of a flat
    // card. 4dp at any density reads as a body.
    private val depthPx = 4f * density
    /** The line the piece stands on: one device pixel, never a hairline thinner than the screen. */
    private val hairlinePx = if (density > 1f) density else 1f
    private val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The light the top edge catches, measured off his references. See drawLayers. */
    private val topLight = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The inner shadow along the bottom edge in daylight. See drawLayers. */
    private val innerShadow = Paint(Paint.ANTI_ALIAS_FLAG)

    private var rim: LinearGradient? = null
    private var body: LinearGradient? = null
    private var shine: android.graphics.Shader? = null
    private var tint: LinearGradient? = null
    private var light: RadialGradient? = null
    private var bend: LinearGradient? = null

    private var grain: android.graphics.Bitmap? = null
    private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var alphaValue = 255
    private var cacheKey: String? = null
    private var shapedW = -1f
    private var shapedH = -1f
    private var shapedR = -1f

    /** The hero's light: the bright 303 gold and the aqua the refraction runs through. */
    private val aqua = 0xFF7DD3FC.toInt()
    private val lightGold = 0xFFF2D79E.toInt()

    private companion object {
        /** The page's own floor: the opaque base under the glass, the same one the 303 card uses. */
        const val GLASS_FLOOR = 0xFF14171C.toInt()
        /** The floor in daylight. A night value never told the theme made every day card grey. */
        const val DAY_GLASS_FLOOR = 0xFFF3F4F6.toInt()
        /** Unused: the halo is off in both themes and its branch is gone. Kept for the record only. */
    const val HALO = 0x14FFFFFF
        /** Barely visible at 100%, and never a pattern: 64px of static noise, tiled. */
        const val GRAIN_ALPHA = 10
    }

    override fun onBoundsChange(bounds: Rect) {
        val half = strokePx / 2f
        rect.set(
            bounds.left + half,
            bounds.top + half,
            bounds.right - half,
            bounds.bottom - half
        )
        strokePaint.strokeWidth = strokePx
        // Everything the baked card depends on, and nothing about where it sits.
        cacheKey = "${bounds.width()}x${bounds.height()}:$fill:$fillBottom:$radiusPx:$rimTop:$rimBottom:" +
            "$strokePx:$specular:$glass:$tintAlpha:$radiusFraction:$maxRadiusPx:$minRadiusPx" 
        bendPaint.strokeWidth = 2.4f
        val h = rect.height()
        val w = rect.width()
        body = if (h > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                fill, fillBottom, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        shine = if (specular != 0 && h > 0f) {
            // His correction: the light is not full width. It is a soft wash that starts at the
            // top-left corner and has died out before the middle of the card - no visible edge, no
            // spot sitting on the corner. Anchored at the corner and reaching a little under half
            // the width, so it covers roughly the left third to 40%.
            val reachX = w * 0.46f
            val reachY = h * 0.42f
            RadialGradient(
                rect.left, rect.top, reachX,
                specular, specular and 0x00FFFFFF, Shader.TileMode.CLAMP
            ).apply {
                // An ellipse, not a circle: 40% of the width across and 35% of the height down, so
                // the wash dies before the middle of the card in both directions.
                setLocalMatrix(android.graphics.Matrix().apply {
                    setScale(1f, reachY / reachX, rect.left, rect.top)
                })
            }
        } else {
            null
        }
        rim = if (h > 0f) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                rimTop, rimBottom, Shader.TileMode.CLAMP
            )
        } else {
            null
        }
        if (glass && w > 0f && h > 0f) {
            // The body: the hero's own three-stop white tint, top to bottom.
            tint = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(
                    Color.argb((tintAlpha + 16).coerceAtMost(90), 255, 255, 255),
                    Color.argb((tintAlpha / 2 + 4).coerceAtMost(60), 255, 255, 255),
                    Color.argb((tintAlpha + 8).coerceAtMost(80), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            // The light: always from the upper left. Its strength follows the element's height, so a
            // 56dp row gets a third of the hero's and a tall panel is not a white sheet.
            // The light dies by 45% of the card's shorter side, so it sits in the corner of a small
            // card instead of filling it, and it is capped so a row's peak never runs past the
            // hero's own light. Without both, a small card is entirely inside the highlight and
            // reads as a grey slab.
            val heightDp = h / density
            // Bigger card, softer light: the peak stays near the corner and the average never
            // climbs far above the hero's own.
            val strength = (64f / heightDp).coerceIn(0.45f, 1f)
            // It dies by 45% of the shorter side. At half the shorter side on a wide row the disc
            // covered the whole left third of the card, which is the pale patch that read as a
            // highlight at the card's left end on pure black.
            val radius = minOf(w, h) * 0.45f
            val peak = (86f * strength).toInt()
            // The centre hugs the top-left corner, measured in the card's own height, so a wide row
            // gets a corner glow rather than a bright disc floating in the middle of it.
            light = RadialGradient(
                // The corner, not the left half: 28% across and 14% down, where his light belongs.
                rect.left + w * 0.28f,
                rect.top + h * 0.14f,
                radius,
                Color.argb(peak, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            bend = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                // Achromatic: the edge bends white to white. The aqua-to-gold bend was a colour the
                // glass does not have - it is the rim's light, not a hue.
                intArrayOf(
                    Color.argb(110, 255, 255, 255),
                    Color.argb(16, 255, 255, 255),
                    Color.argb(104, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val grainBitmap = grain ?: makeGrain().also { grain = it }
        grainPaint.shader = android.graphics.BitmapShader(
            grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT
        )
        grainPaint.alpha = GRAIN_ALPHA
        shapedW = -1f
    }

    /** One 64px grain tile for the whole app: static, tiled, never regenerated per frame. */
    private fun makeGrain(): android.graphics.Bitmap {
        val size = 64
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val px = IntArray(size * size)
        val rnd = java.util.Random(303L)
        for (i in px.indices) {
            val v = rnd.nextInt(255)
            px[i] = android.graphics.Color.argb(255, v, v, v)
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        return bmp
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)

    private fun corner(): Float {
        if (radiusPx < 0f) return minOf(rect.width(), rect.height()) / 2f
        if (radiusFraction > 0f) {
            val shorter = minOf(rect.width(), rect.height())
            return maxOf(minRadiusPx, minOf(shorter * radiusFraction, maxRadiusPx))
        }
        return radiusPx
    }

    /**
     * The outline. A disc stays a disc; everything else is a superellipse corner of the spec's
     * curvature, sampled only when the size or the radius changed.
     */
    /**
     * This surface's own rectangle of the page's one capture, under the material.
     *
     * The page is photographed at [PageGlass.SCALE], so a bitmap pixel is 1/SCALE of a page pixel;
     * the shader is mapped from the bitmap onto this drawable by that scale and by where the view
     * sits inside the page. Nothing is allocated per frame except the matrix write.
     */
    private fun drawGlass(canvas: Canvas) {
        // During the page capture the surface draws as a plain plate: no slice, no shader, and no
        // floor either. His diagnosis - a row samples its own pixels out of the capture, blurred,
        // and paints them back inside itself, which is the soft blob at the bottom-left of every row
        // below the fold. The floor went in before this early return in 45a4615 and was being baked
        // into the capture; it comes out of it here.
        if (PageGlass.capturing) return
        // The floor, always and before anything else can return: a glass surface is opaque to the
        // field.
        // It used to be drawn after the capture had been found, so during a capture - and on every
        // frame before the first one - the card had no floor and its translucent fill let the page's
        // own warm radial through. That is the pale bottom-left corner: the field, seen through the
        // card, not painted by it. Now no state of the capture can make a card a window.
        glassFloor.color = when {
            floor != 0 -> floor
            Surface.day -> DAY_GLASS_FLOOR
            else -> GLASS_FLOOR
        }
        canvas.drawPath(shape(), glassFloor)
        if (!DrawCost.rowSlice) return
        val page = glassPage ?: resolveGlass() ?: return
        val bmp = page.bitmap ?: return
        if (bmp.isRecycled) return
        val host = page.host ?: return
        val view = callback as? View ?: return
        val vLoc = IntArray(2)
        val hLoc = IntArray(2)
        view.getLocationInWindow(vLoc)
        host.getLocationInWindow(hLoc)
        val shader = glassShaderFor?.let { if (it === bmp) glassShader else null }
            ?: android.graphics.BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .also {
                    glassShader = it
                    glassShaderFor = bmp
                }
        val scale = 1f / PageGlass.SCALE
        glassMatrix.reset()
        glassMatrix.setScale(scale, scale)
        // The capture is the whole document, because draw() on a scrolling view does not apply its
        // own scroll - the parent does that when it draws the child. So the offset is the difference
        // in window positions plus how far the page has scrolled.
        // Same sign rule as the strip: the matrix maps bitmap -> canvas, so the translate is
        // hLoc - vLoc - scroll. This path is off (DrawCost.rowSlice is false, a row has nothing
        // behind it), but it carries the same error it used to and would come back with it.
        glassMatrix.postTranslate(
            (hLoc[0] - vLoc[0] - host.scrollX).toFloat(),
            (hLoc[1] - vLoc[1] - host.scrollY).toFloat()
        )
        shader.setLocalMatrix(glassMatrix)
        glassPaint.shader = shader
        canvas.drawPath(shape(), glassPaint)
        glassPaint.shader = null
    }

    private fun resolveGlass(): PageGlass.Glass? {
        glassPage?.let { return it }
        val view = callback as? View ?: return null
        // PageGlass returns null while a capture is running. Caching that answer left the card plain
        // for good - one row frosted and its neighbour not - so only a real page is kept.
        val page = PageGlass.hostFor(view) ?: return null
        glassPage = page
        glassResolved = true
        return page
    }

    /** The same colour, darker, for the piece's side face. */
    private fun darkenedFor(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun shape(): Path {
        val w = rect.width()
        val h = rect.height()
        val r = minOf(corner(), minOf(w, h) / 2f)
        if (w == shapedW && h == shapedH && r == shapedR) return path
        shapedW = w
        shapedH = h
        shapedR = r
        path.reset()
        if (w <= 0f || h <= 0f) return path
        if (radiusPx < 0f) {
            path.addOval(rect, Path.Direction.CW)
            return path
        }
        if (r <= 0f) {
            path.addRect(rect, Path.Direction.CW)
            return path
        }
        // Plain circular arcs. The superellipse sampled here drew a corner that only read as about a
        // third of its radius (18dp measured as 5.7dp on a KPI card), because a curvature of 4.6
        // pulls the curve into the straight edge almost at once. A circle segment is what a radius
        // is supposed to look like, and now the drawn span equals the radius.
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        return path

    }

    override fun draw(canvas: Canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return
        drawGlass(canvas)
        if (DrawCost.bake) {
            // One blit per card per frame. The layers below are drawn once into a bitmap that every
            // card of the same size and colour shares, so a scrolling list tessellates nothing.
            val bitmap = baked() ?: return
            blitPaint.alpha = alphaValue
            canvas.drawBitmap(bitmap, bounds.left.toFloat(), bounds.top.toFloat(), blitPaint)
            return
        }
        drawLayers(canvas)
    }

    /**
     * The card as a bitmap, built on first draw for its size and colour and then shared. The halo,
     * the body tint, the corner light, the refraction ring, the rim and the grain all land here
     * once; nothing in it depends on the card's position, so two rows of the same height are one
     * bitmap.
     */
    private fun baked(): Bitmap? {
        val key = cacheKey ?: return null
        DrawCost.cached(key)?.let { return it }
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return null
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
        drawLayers(canvas)
        DrawCost.put(key, bitmap)
        return bitmap
    }

    private fun drawLayers(canvas: Canvas) {
        val outline = shape()
        // Floating, not printed on the field: a soft halo just outside the edge, so the surface
        // separates from the black instead of sitting in it. A dark drop shadow is invisible on a
        // #000000 field - this is what reads as depth there, and it is drawn from this one place.
        // A fill is drawn first when the surface carries a colour of its own (the gold card, the
        // pressed state, a dot). The glass then sits on top of it.
        if (fill != 0 && DrawCost.fill) {
            val gradient = body
            if (gradient != null) fillPaint.shader = gradient else fillPaint.color = fill
            canvas.drawPath(outline, fillPaint)
            fillPaint.shader = null
        }
        if (glass && DrawCost.glass) {
            // Nothing soft inside the outline. His words: "لا فرق بين اللمعه و البقعه" - there is no
            // difference between the glow and the stain - and "شيل اي بقع ف الكروت". So the body
            // tint, the corner light and the aqua refraction are all off: each of them laid a soft
            // wash across the face, and on a wide row the light's disc covered the left third and
            // read as a pale patch on pure black. What is left inside a card is the flat floor and
            // the blurred page, and the rim and the depth strip at the edges. The shaders are still
            // built above and kept: they are the material, and a future pass can put them back with
            // one line each rather than re-deriving them.
        } else if (DrawCost.shine) {
            shine?.let {
                shinePaint.shader = it
                canvas.drawPath(outline, shinePaint)
                shinePaint.shader = null
            }
        }
        // The top edge catching light, measured off his five references: the rim pixel reads
        // (121,122,126) against a (35,38,45) fill - about +110 levels - and the light fades into
        // the fill over roughly 12px, not as a stroke. Night only: in day the ceiling is 255.
        if (!Surface.day) {
            val h = rect.height()
            if (h > 0f) {
                topLight.shader = android.graphics.LinearGradient(
                    0f, rect.top, 0f, rect.top + 14f * density,
                    // Brighter than his measured +110: he asked for these to be MORE dimensional
                    // than the reference, so the edge is 55% white against his ~40%, and the light
                    // reaches further into the face.
                    intArrayOf(0x8CFFFFFF.toInt(), 0x1FFFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.4f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                val save = canvas.save()
                canvas.clipPath(outline)
                canvas.drawRect(rect, topLight)
                canvas.restoreToCount(save)
                topLight.shader = null
            }
        }
        if (DrawCost.rim) rim?.let {
            strokePaint.shader = it
            canvas.drawPath(outline, strokePaint)
            strokePaint.shader = null
        }
        // The grain, and only inside the shape: a surface, not a painted rectangle.
        if (!glass && DrawCost.grain && grain != null) {
            canvas.drawPath(outline, grainPaint)
        }
        // The thickness, last and inside the card's own bounds.
        drawDepth(canvas, outline)
    }

    /**
     * The body: a strip of the piece's own colour along the bottom edge, the side face in shadow,
     * with a darker line where the piece meets the page.
     *
     * It used to be drawn as the whole shape translated down by [depthPx], and [baked] makes a
     * bitmap exactly the bounds' height - so every pixel of the band landed below the bitmap's last
     * row and was cut, and the face covered the rest. That is why no card had a body however the
     * numbers were tuned. Drawn last and clipped to the shape, it cannot be covered, and it cannot
     * fall outside the card.
     */
    private fun drawDepth(canvas: Canvas, outline: Path) {
        // No thickness in daylight: the band is a dark side face, and a white card with a grey
        // strip under it is exactly the thing he called out. Day separates by the rim alone.
        if (Surface.day) return
        if (!DrawCost.depth || fill == 0 || Color.alpha(fill) < 0x40) return
        val band = rect.bottom - depthPx
        if (band <= rect.top) return
        // The side face, measured: the last ~6px of an event row in his reference read
        // (25,28,33) against the (35,38,45) face - the fill at 72%, not at 55%.
        val side = darkenedFor(fill, 0.62f)
        canvas.save()
        canvas.clipPath(outline)
        // Solid, not translucent: this is the body seen edge-on, and a body is not a window.
        sidePaint.color = Color.argb(255, Color.red(side), Color.green(side), Color.blue(side))
        canvas.drawRect(rect.left, band, rect.right, rect.bottom, sidePaint)
        val line = darkenedFor(fill, 0.34f)
        sidePaint.color = Color.argb(255, Color.red(line), Color.green(line), Color.blue(line))
        canvas.drawRect(rect.left, rect.bottom - hairlinePx, rect.right, rect.bottom, sidePaint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        glassPaint.alpha = alpha
        fillPaint.alpha = alpha
        tintPaint.alpha = alpha
        lightPaint.alpha = alpha
        bendPaint.alpha = alpha
        strokePaint.alpha = alpha
        shinePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        tintPaint.colorFilter = colorFilter
        lightPaint.colorFilter = colorFilter
        bendPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        shinePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
