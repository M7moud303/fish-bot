package com.fishbot.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ScrollView

/**
 * A card's face as glass, at one blur for the whole page.
 *
 * He wants every card to read the same way the 303 card does: frosted, with its edge lit and its
 * face standing off the page. The expensive way to do that is a blur per card, and a page of twenty
 * cards would be twenty captures - the exact stutter he already told me about («شكل البلور
 * بيتأخر»). So a card does not photograph anything: the page is photographed once, blurred once, by
 * [PageGlass], and every card draws its own rectangle of that one bitmap under its own material.
 *
 * The material itself is unchanged and still comes from [Surface] - this only puts the frost
 * underneath it. That is deliberate: the body, the lit top rim and the specular are what he said he
 * likes, and they are not being redrawn here.
 */
class FrostCard(
    private val body: Drawable,
    private val radiusPx: Float
) : Drawable() {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()
    private val clip = Path()

    /** Reused: where the page's origin is on the surface's canvas. */
    private val offsetHere = IntArray(2)
    private val offsetHost = IntArray(2)

    /**
     * The page's own origin, in this surface's canvas coordinates.
     *
     * The node holds the page, and a card draws it clipped to itself - so the node has to be placed
     * where the page actually is, not where the card is. Hoisted: a pair of IntArrays per draw is
     * the allocation a low-memory phone refuses while a blur is running.
     */
    private fun surfaceOffset(view: View, host: View): IntArray {
        view.getLocationInWindow(offsetHere)
        host.getLocationInWindow(offsetHost)
        offsetHere[0] = offsetHost[0] - offsetHere[0]
        offsetHere[1] = offsetHost[1] - offsetHere[1]
        return offsetHere
    }

    /** How much of the blurred page shows through the card's own fill. */
    // Measured: laid on as a normal layer, the capture under a card is darker than the page's own
    // field, so the card came out 8 to 13 points darker than the row fill instead of fuller. Screened
    // instead, the frost can only add light, which is what glass over a dark page actually does.
    private val frostAlpha = 140

    /** Reused every frame: the clip the frost is drawn in. */
    private val outlinePath = android.graphics.Path()
    private val outlineRect = android.graphics.RectF()

    /** One write for a card that throws every frame, not one per frame. */
    private val drawFailureLogged = java.util.concurrent.atomic.AtomicBoolean(false)


    override fun draw(canvas: Canvas) {
        // Nothing in a draw may end the process: it is the one pass with no caller to catch it. If
        // this body throws, the card draws as nothing this frame and the log names what tripped.
        try {
            drawFrost(canvas)
        } catch (t: Throwable) {
            // Once per process, like noteFallback below: a card that throws on every frame would
            // otherwise append sixty lines a second and rotate away the very line that says why.
            if (drawFailureLogged.compareAndSet(false, true)) {
                (callback as? android.view.View)?.context?.let { ctx ->
                    com.fishbot.safety.SafetyLog.write(
                        ctx, "draw: FrostCard: " + t.javaClass.simpleName + ": " + t.message
                    )
                }
            }
        }
    }

    /** The body's own shape, so a view that lifts can cast a shadow of it. */
    override fun getOutline(outline: android.graphics.Outline) {
        body.getOutline(outline)
    }

    private fun drawFrost(canvas: Canvas) {
        val view = callback as? View
        // The live blur first. A page on API 31 and up has one RenderNode of its own content, blurred
        // by the GPU on the frame the content changes; a surface draws it clipped to itself, so the
        // frost is what is actually behind it now, not a photograph taken when the page settled.
        // Only when the page has no host, or the device has no system blur, does the capture run.
        if (view != null) {
            val host = BackdropHost.of(view)
            // The host is recording this page into the node right now, which means this very draw is
            // going into the blur that will be laid under the surface a moment later. Drawing the
            // software capture here would bake a stale photograph of the page INTO the node - the
            // frost would then be a blur of a blur of an old frame, which is exactly what «دا رسمه
            // وبتتعمل عليها بلور» describes. The node holds the page's own content and nothing else;
            // the surface adds its material, and the live blur is laid under it on the screen pass.
            if (host != null && host.recordingNow) {
                body.draw(canvas)
                return
            }
            if (host != null && bounds.width() > 0 && bounds.height() > 0) {
                // Hoisted: a Path and a RectF built on every draw is the allocation a low-memory
                // phone refuses while the blur is running, and a refused allocation inside a draw
                // takes the process down.
                outlinePath.reset()
                outlineRect.set(bounds)
                outlinePath.addRoundRect(
                    outlineRect, radiusPx, radiusPx, android.graphics.Path.Direction.CW
                )
                val outline = outlinePath
                val at = surfaceOffset(view, host)
                if (host.drawBlurred(canvas, outline, at[0].toFloat(), at[1].toFloat())) {
                    body.draw(canvas)
                    return
                }
                // On a phone that can blur for real, taking the capture is a defect, and a defect with
                // no name is the one that costs another day of guessing: the first time it happens the
                // reason goes to the log, once per process.
                if (host.real) noteFallback(view, host.lastRefusal)
            }
        }
        val bmp = if (view != null) captureFor(view) else null
        val b = bounds
        if (bmp == null || b.width() <= 0 || b.height() <= 0) {
            body.draw(canvas)
            return
        }
        val host = hostOf(view)
        view!!.getLocationInWindow(offsetHere)
        (host ?: view).getLocationInWindow(offsetHost)
        val scrollY = (host as? ScrollView)?.scrollY ?: 0
        val scrollX = (host as? ScrollView)?.scrollX ?: 0
        val scale = PageGlass.SCALE
        val left = ((offsetHere[0] - offsetHost[0] + scrollX) * scale).toInt()
        val top = ((offsetHere[1] - offsetHost[1] + scrollY) * scale).toInt()
        src.set(
            left.coerceIn(0, (bmp.width - 1).coerceAtLeast(0)),
            top.coerceIn(0, (bmp.height - 1).coerceAtLeast(0)),
            (left + (b.width() * scale).toInt()).coerceIn(1, bmp.width),
            (top + (b.height() * scale).toInt()).coerceIn(1, bmp.height)
        )
        dst.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        // The frost is the card's own shape, not a rectangle: the same radius the material draws.
        val r = radiusPx.coerceAtMost(b.height() / 2f)
        clip.reset()
        clip.addRoundRect(dst, r, r, Path.Direction.CW)
        val layer = canvas.save()
        canvas.clipPath(clip)
        paint.alpha = frostAlpha
        canvas.drawBitmap(bmp, src, dst, paint)
        canvas.restoreToCount(layer)
        // The material goes on top, unchanged: fill, lit rim, specular.
        body.draw(canvas)
    }

    /**
     * One line, once per process, when a surface takes the capture on a device that can blur.
     *
     * The reason comes from the host: no-node, no-size, software-canvas, inside-record,
     * record:<Class>, draw:<Class>, or no-frame when the surface asked before the page had drawn. It
     * is the difference between «the blur is not real» as a complaint and as a diagnosis.
     */
    private fun noteFallback(view: View, reason: String) {
        if (!notedFallback.compareAndSet(false, true)) return
        runCatching {
            com.fishbot.safety.SafetyLog.write(
                view.context,
                "blur: a surface took the capture while the host is real - " +
                    reason.ifBlank { "no-reason" } + " (sdk " + android.os.Build.VERSION.SDK_INT + ")"
            )
        }
    }

    private companion object {
        /** Set once, so a page of twenty cards writes one line and not twenty a frame. */
        val notedFallback = java.util.concurrent.atomic.AtomicBoolean(false)
    }

    /** The page's capture, if this card has one above it. Nothing is captured here. */
    private fun captureFor(view: View): Bitmap? {        if (PageGlass.capturing) return null
        val host = hostOf(view) ?: return null
        val bmp = PageGlass.of(host)?.bitmap ?: return null
        return if (bmp.isRecycled) null else bmp
    }

    private fun hostOf(view: View?): View? {
        var v: View? = view
        var depth = 0
        while (v != null && depth < 24) {
            if (PageGlass.of(v) != null) return v
            v = v.parent as? View
            depth++
        }
        return null
    }

    override fun setAlpha(alpha: Int) {
        body.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        body.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun onBoundsChange(bounds: Rect) {
        body.bounds = bounds
    }
}
