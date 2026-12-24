package com.fishbot.learn

/**
 * The picture a step should have had, cut from his own screen when the taught one stopped matching.
 *
 * A step is a small picture looked for on every frame. When the game is reskinned, or the same
 * screen is drawn a little differently on his phone, that picture scores lower and lower and then
 * one day the step times out and the run stops - and the only fix the app offers is for him to teach
 * the whole event again. The frame where it failed is exactly the picture the step needs, and it is
 * already in the app's hand at the moment it gives up.
 *
 * So it is cut, scored, and offered. Offered, not taken: the crop comes from the place the control
 * was taught at, and if the screen had scrolled or changed under it the crop is of the wrong thing.
 * He is the one who can see that in a glance, and one tap either accepts the picture or leaves the
 * step as it was. What the app must never do is act on the new picture before he has seen it - that
 * would be the app deciding what the screen means.
 *
 * What this must never grow into, written here so it does not come back as a resilience improvement
 * in three months: tapping the region that only half looks like the control, the way bot-coc does,
 * and only remaking the picture if the expected screen opens. That is the one part of that design
 * this app cannot copy. Its whole doctrine is that no tap lands where a taught picture did not match,
 * and his gold-ticket rule rests on exactly that - a guard can only judge a press it can recognise,
 * so a press on a half-recognised region is a press no rule covers. Recapture yes, tap on a guess no.
 *
 * The band the crop has to land in is what makes the offer worth making. Under [RECOGNISABLE] the
 * region is not the control at all and the picture would be worse than none; at or over the step's
 * own threshold the step would have matched and none of this would be happening. Between the two,
 * the region still looks enough like the control to be the same control drawn differently.
 */
object Recut {

    /**
     * The lowest score at which a crop is worth showing him.
     *
     * Measured, not chosen: a shipped template after a reskin scored 0.53 to 0.59 against the new
     * art. That is the range where a crop is still recognisably the same control, so a fifth under
     * it is where recognition stops.
     */
    const val RECOGNISABLE = 0.45

    /** A crop with no contrast cannot be found on any screen, so it is not a picture of anything. */
    const val MIN_CONTRAST = 6.0

    /** A rectangle on the frame, in the frame's own pixels. */
    data class Box(val x: Int, val y: Int, val width: Int, val height: Int) {
        val empty: Boolean get() = width <= 0 || height <= 0

        /** True when this point is on the box. A press on the edge counts as on it. */
        fun holds(x: Float, y: Float): Boolean =
            x >= this.x && x < this.x + width && y >= this.y && y < this.y + height

        /** The same box on a frame drawn at another scale - the capture is smaller than the screen. */
        fun scaled(factor: Float): Box = Box(
            (x * factor).toInt(),
            (y * factor).toInt(),
            (width * factor).toInt().coerceAtLeast(1),
            (height * factor).toInt().coerceAtLeast(1)
        )
    }

    /** The crop itself, the score that says it is the control, and why it was or was not offered. */
    class Candidate(
        val box: Box,
        val pixels: IntArray,
        /** The crop's score against the step's old picture: low, since that is why the step failed. */
        val look: Double,
        val because: String
    )

    /**
     * The crop of [taught] out of [screen], or null when the box is not wholly on the frame.
     *
     * A box that hangs off the edge is a box from another screen: cutting the part that is there
     * would make a picture that can never be found whole.
     */
    fun crop(screen: IntArray, width: Int, height: Int, box: Box): IntArray? {
        if (box.empty) return null
        if (box.x < 0 || box.y < 0) return null
        if (box.x + box.width > width || box.y + box.height > height) return null
        if (screen.size < width * height) return null
        val out = IntArray(box.width * box.height)
        for (row in 0 until box.height) {
            val from = (box.y + row) * width + box.x
            System.arraycopy(screen, from, out, row * box.width, box.width)
        }
        return out
    }

    /**
     * How much a crop varies, as brightness. A flat patch has no shape to match, and a template cut
     * from one would score the same everywhere on a screen - the matcher already refuses those, and
     * offering one would only waste his tap.
     */
    fun contrast(pixels: IntArray): Double {
        if (pixels.isEmpty()) return 0.0
        var sum = 0.0
        for (p in pixels) sum += brightness(p)
        val mean = sum / pixels.size
        var energy = 0.0
        for (p in pixels) {
            val d = brightness(p) - mean
            energy += d * d
        }
        return kotlin.math.sqrt(energy / pixels.size)
    }

    private fun brightness(p: Int): Double {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return ((r * 77 + g * 151 + b * 28) shr 8).toDouble()
    }

    /**
     * The crop to offer him for one failed step, or null when there is nothing honest to offer.
     *
     * [look] is the crop scored against the step's old picture, by the same normalised correlation
     * the matcher uses - passed in rather than computed here so this stays a decision about numbers
     * and can be proved without a bitmap.
     */
    fun candidate(
        screen: IntArray,
        width: Int,
        height: Int,
        taught: Box,
        pressX: Float,
        pressY: Float,
        threshold: Double,
        look: Double
    ): Candidate? {
        if (!taught.holds(pressX, pressY)) {
            return null
        }
        val pixels = crop(screen, width, height, taught) ?: return null
        if (look < RECOGNISABLE) {
            return null
        }
        if (look >= threshold) {
            // The step would have matched. A crop offered here would be offered on a step that is
            // not broken, and accepting it would replace a picture that works.
            return null
        }
        if (contrast(pixels) < MIN_CONTRAST) {
            return null
        }
        return Candidate(
            box = taught,
            pixels = pixels,
            look = look,
            because = "الصورة القديمة جابت ${(look * 100).toInt()}% — دي صورة المنطقة اللي كانت فيها"
        )
    }
}
