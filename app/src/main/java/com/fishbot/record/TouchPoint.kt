package com.fishbot.record

import java.util.Random

/**
 * Where the finger goes inside the thing that was matched.
 *
 * The app already knows where his own finger landed inside each button: [FlowStep.pressX] and
 * [FlowStep.pressY] are written at teach time from the real tap. Until now the run ignored them and
 * pressed `match.centerX`, the geometric centre, so every press of a step was the same pixel to the
 * float on every run, for exactly the same 60ms. Pressing his own spot is more faithful to what he
 * taught, and a press that is never the same twice is the one small thing that stops a run looking
 * like a machine in a single query.
 *
 * What this is not: it does not make an account safe, and nothing in the app may say it does. The
 * ticket guard, the tap gate and the account check are what stand between the bot and his account.
 *
 * The offset is only used when it is really an offset - his press inside the matched box. A step
 * taught before this existed carries zeros, and a stored position that does not fall inside the box
 * is a number from another screen: both fall back to the centre rather than to a guess.
 */
object TouchPoint {

    /** How much of the box a press may not use, on each side: the inner seventy percent is allowed. */
    private const val EDGE = 0.15f

    /** The spread of the press, in capture pixels, before it is brought down for a small box. */
    private const val SIGMA = 4f

    /** A press may not wander further than this from where it was aimed, in capture pixels. */
    private const val SIGMA_MAX = 8f

    /** Nor closer than this, or the press is the same pixel again. */
    private const val SIGMA_MIN = 1f

    /** Below this the box has no inside worth aiming at, and the centre is the honest answer. */
    private const val TINY = 16f

    /**
     * The point to press, in screen pixels, for a [match] found on the current frame.
     *
     * [scale] is the capture-to-screen factor the runner already multiplies every match by, so the
     * caller keeps its units and nothing downstream has to change. [rnd] is injectable so the
     * behaviour can be tested without waiting for luck.
     */
    fun inside(
        match: Match,
        step: FlowStep,
        scale: Float,
        /**
         * The vertical factor. The capture is not always shrunk by the same amount on both axes: its
         * width is rounded down to a multiple of 16 and its height is not, so on a 1080x2400 screen the
         * frame is 528x1200 and one factor for both axes put every press 2.3% of the frame too low -
         * up to 54 pixels at the bottom of the screen. Zero or less means "the same as [scale]", which
         * is what every caller that has one factor means.
         */
        scaleY: Float = scale,
        rnd: Random = Random()
    ): Pair<Float, Float> {
        val s = if (scale > 0f) scale else 1f
        val sy = if (scaleY > 0f) scaleY else s
        val w = match.width.toFloat()
        val h = match.height.toFloat()
        val centreX = match.centerX
        val centreY = match.centerY
        if (w <= 0f || h <= 0f) return (centreX * s) to (centreY * sy)

        // A box too small to have an inside: the centre, with a pixel of slop so it is not the same
        // point every time.
        if (w < TINY || h < TINY) {
            val jx = rnd.nextFloat() * 2f - 1f
            val jy = rnd.nextFloat() * 2f - 1f
            return ((centreX + jx) * s) to ((centreY + jy) * sy)
        }

        // His own spot inside the box. pressX/pressY are capture pixels; matchX/matchY are fractions of the frame
        // the picture was cut from, everywhere else in the app (EventRecorder writes proof centre over frame width,
        // and the runner compares them against match.centerX / screen.width). Reading them here as pixels made every
        // offset look like it did not fit the box, so every press went to the geometric centre - the exact behaviour
        // this class exists to replace - except within one box width of the left and top edges, where the guard
        // passed with a nonsense offset and shoved the aim up to a box width off centre.
        //
        // frameWidth is 0 only for steps taught before it was written, and those keep today's centre.
        var aimX = centreX
        var aimY = centreY
        if (step.pressX != 0f || step.pressY != 0f) {
            val fw = step.frameWidth.toFloat()
            val fh = step.frameHeight.toFloat()
            val ox = if (fw > 0f) step.pressX / s - step.matchX * fw else Float.NaN
            val oy = if (fh > 0f) step.pressY / sy - step.matchY * fh else Float.NaN
            if (!ox.isNaN() && !oy.isNaN() && kotlin.math.abs(ox) <= w && kotlin.math.abs(oy) <= h) {
                aimX = centreX + ox
                aimY = centreY + oy
            }
        }

        // The spread follows the box: a button eight pixels wide cannot take a four pixel wobble.
        val sigma = minOf(SIGMA, minOf(w, h) / 8f).coerceIn(SIGMA_MIN, SIGMA_MAX)
        val noisyX = aimX + (rnd.nextGaussian() * sigma).toFloat()
        val noisyY = aimY + (rnd.nextGaussian() * sigma).toFloat()

        // Never the edge: a press on the rim of a control is a press on whatever is beside it.
        val lowX = match.x + w * EDGE
        val highX = match.x + w * (1f - EDGE)
        val lowY = match.y + h * EDGE
        val highY = match.y + h * (1f - EDGE)
        val x = noisyX.coerceIn(lowX, highX)
        val y = noisyY.coerceIn(lowY, highY)
        return (x * s) to (y * sy)
    }

    /**
     * A point in the capture's own pixels, as screen pixels, one factor per axis.
     *
     * The two factors are the whole point: the capture's width is rounded down to a multiple of 16 and
     * its height is halved and left alone, so a frame 528 wide and 1200 tall stands for a screen 1080
     * wide and 2400 tall - 2.0455 across and 2.0 down. One factor for both is a press that drifts
     * further down the screen the lower it is.
     */
    fun screenPoint(x: Float, y: Float, scaleX: Float, scaleY: Float): Pair<Float, Float> {
        val sx = if (scaleX > 0f) scaleX else 1f
        val sy = if (scaleY > 0f) scaleY else sx
        return (x * sx) to (y * sy)
    }
}
