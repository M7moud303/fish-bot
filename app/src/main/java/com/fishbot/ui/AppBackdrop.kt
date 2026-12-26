package com.fishbot.ui

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.random.Random

/**
 * The app's one field: a calm, muted colour that differs a little from launch to launch, with the
 * 303 wordmark in gold behind everything.
 *
 * The colour is picked once per launch and shared by every page, so a page sliding in never changes
 * the field under it and no page carries its own treatment. The hue moves, the tone does not: every
 * colour it can pick is a dark, low-saturation one, so the white labels, the counters and the gold
 * bar keep the same contrast they were built against.
 *
 * The wordmark is one line of text, measured once per surface size, drawn with a single fill: a
 * background fill and a wordmark, nothing that costs a frame and nothing that touches capture.
 */
class AppBackdrop : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        color = MARK_GOLD
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.06f
    }

    private var builtW = -1
    private var builtH = -1
    private var base: Shader? = null
    private var warm: Shader? = null
    private var cool: Shader? = null
    private var deep: Shader? = null
    private var extraA: Shader? = null
    private var extraB: Shader? = null
    private var extraC: Shader? = null
    private var markBaseline = 0f

    /**
     * Whether the wordmark is drawn. It is decoration on the field, so a page whose own content
     * fills that band turns it off instead of drawing rows over it. The field, its hue and its
     * splatter stay exactly as they are.
     */
    var wordmark: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    override fun draw(canvas: Canvas) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return
        // Render harness only: a bright field behind the page, so a still can show that the page is
        // glass and not a sheet. The app never sets this; home is black by his instruction.
        val forced = forceColor
        if (forced != null) {
            paint.shader = null
            paint.color = forced
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            return
        }
        if (w != builtW || h != builtH) build(w.toFloat(), h.toFloat())

        paint.shader = null
        // The field's base is the app's one background colour, never pure black: a black base left
        // the gutters beside the card and the wedge the list's clip opens reading as a second,
        // darker colour at the screen's edge. Same value as @color/bg and the system bars.
        // The field is the page, so it takes the theme like every other surface: a light ground in
        // daylight, the same two glows over it at the alpha the UI track set for day. Home's cards
        // had already turned while this stayed night, which is a light card on a black page.
        paint.color = when {
            forceBlackBase -> Color.BLACK
            day -> DAY_BASE
            else -> BASE
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        // Daylight has no glows: he asked for white, and a white glow over a white field is the
        // same as no glow. Skipped rather than tinted, so the field cannot pick up a colour the
        // theme did not ask for.
        for (shader in if (day) emptyArray() else arrayOf(warm, cool)) {
            if (shader == null) continue
            paint.shader = shader
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        }
        paint.shader = null
        // No wordmark on the field: he asked for the big 303 behind the content to go.
    }

    private fun build(w: Float, h: Float) {
        builtW = w.toInt()
        builtH = h.toInt()
        // The reference: a deep black field with exactly two very large, very soft glows - emerald
        // in the top corner, warm gold in the bottom one. Nothing else: no small bubbles, no specks,
        // no patches. Two gradients, drawn once per size, cost nothing per frame.
        // His locked values: emerald #1F0F3D2E top-right at 82% of the width, gold #1A3A2C0F
        // bottom-left at 76%. Nothing else on the field.
        warm = RadialGradient(
            w * 0.88f, h * 0.06f, w * 0.41f,
            intArrayOf(0x1F_0F3D2E, 0x00_0F3D2E), null, Shader.TileMode.CLAMP
        )
        cool = RadialGradient(
            w * 0.12f, h * 0.92f, w * 0.38f,
            intArrayOf(0x1A_3A2C0F, 0x00_3A2C0F), null, Shader.TileMode.CLAMP
        )
        deep = null
        extraA = null
        extraB = null
        extraC = null
    }

    /**
     * A colour of the launch's own hue: soft and muted, but a colour he can see on a phone in
     * daylight, not a black field. The saturation is low and the value is held in a narrow band,
     * so every hue it can pick keeps white labels and the gold bar at the same contrast.
     */
    private fun tone(value: Float): Int =
        Color.HSVToColor(floatArrayOf(hue, 0.0f, value))

    /** One of the side-by-side colours: soft, low-saturation, only ever partly opaque. */
    private fun wash(hue: Float, alpha: Int): Int {
        val wrapped = ((hue % 360f) + 360f) % 360f
        val rgb = Color.HSVToColor(floatArrayOf(wrapped, 0.42f, 0.62f))
        return (rgb and 0x00FFFFFF) or (alpha shl 24)
    }

    override fun setAlpha(alpha: Int) {
        // The field is the bottom layer; nothing above it ever fades it.
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // Fixed by design: the field is not a per-page choice.
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    companion object {
        /** Set by the render harness only. Null in the app, which paints its own field. */
        @JvmField
        var forceColor: Int? = null

        /**
         * The app's one background colour. Every full-bleed surface uses it - the field here, the
         * window background and both system bars - so no edge of the screen can show a different
         * colour from the page it sits beside.
         */
        @JvmField
        val BASE: Int = 0xFF14171C.toInt()
        val DAY_BASE: Int = 0xFFF3F4F6.toInt()

        /**
         * Whether the field is on the light ground. Set once from the theme, before the page is
         * built. The two glows are the same two at the same alphas in both themes - nothing scales
         * them - and over the light base they do not register: a day render of home samples a flat
         * #F3F4F6 ground with no blob tint in it. This comment used to claim a 55% day alpha that
         * no code applied; the value was never there, and the frame is why it did not show.
         */
        @Volatile
        var day: Boolean = false

        /**
         * Test-only: paints the base the way it shipped before the one-colour change, so a render
         * pair can put the old edge beside the new one at the same scroll position. Nothing in the
         * app sets this.
         */
        @JvmField
        var forceBlackBase: Boolean = false

        private const val WORDMARK = "303"

        /** Bright gold: the brightest thing on the field, still behind everything on it. */
        private const val MARK_GOLD = 0x8CF2D79E.toInt()

        /**
         * The launch's hue: picked once from the calm range, read by every page, so the field never
         * shifts under a page sliding in over it. The render harness sets it to compare launches.
         */
        /** The one field, and the one set of glows, shared by every page. */
        private var shared: AppBackdrop? = null
        private var sharedBubbles: SoftBubblesView? = null

        /**
         * One fixed value, not a draw from a range. It used to pick a hue per launch, so the same
         * screen was a different colour every time he opened the app - and with the pages now
         * colourless, the field they sit on must not be the thing that colours them. The hue is kept
         * as the parameter every call already passes; the saturation is zero, so it paints grey.
         */
        @JvmField
        var hue: Float = 220f

        /** One blob of the splatter: where it sits (0..1), how wide, which hue, how strong. */
        private class Blob(val x: Float, val y: Float, val radius: Float, val hue: Float, val alpha: Int)

        /**
         * The splatter, drawn once per launch: six blobs of different sizes in irregular places,
         * some overlapping, no grid and no symmetry. Because they are fixed for the launch, every
         * page wears the same field and it never shifts under a page that slides in over it.
         */
        private val blobs: List<Blob> = run {
            val random = Random(hue.toInt() * 7919 + 13)
            val offsets = floatArrayOf(44f, -38f, 96f, -74f, 132f, 18f)
            val alphas = intArrayOf(0x44, 0x3A, 0x30, 0x3E, 0x2C, 0x36)
            val radii = floatArrayOf(0.78f, 0.62f, 0.95f, 0.55f, 0.70f, 0.86f)
            (0 until 6).map { index ->
                Blob(
                    x = 0.10f + random.nextFloat() * 0.80f,
                    y = 0.05f + random.nextFloat() * 0.88f,
                    radius = radii[index],
                    hue = hue + offsets[index],
                    alpha = alphas[index]
                )
            }
        }

        /** One field for the whole app: the same surface behind every page. */
        fun install(activity: Activity): AppBackdrop? {
            val content = activity.findViewById<View>(android.R.id.content) ?: return null
            // One field and one set of glows for the whole app: the same instance is carried from
            // page to page, so the colour and the drift never restart when he moves.
            val backdrop = shared ?: AppBackdrop().also { shared = it }
            content.background = backdrop
            // The two glows are part of the field itself now, so no page adds a glows view on top of
            // it: one less view per page, and nothing that can sit above the content by mistake.
            return backdrop
        }

        /** A plain instance, for a page that paints its own surface. */
        fun field(): AppBackdrop = AppBackdrop()
    }
}
