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
        rnd: Random = Random()
    ): Pair<Float, Float> {
        val s = if (scale > 0f) scale else 1f
        val w = match.width.toFloat()
        val h = match.height.toFloat()
        val centreX = match.centerX
        val centreY = match.centerY
        if (w <= 0f || h <= 0f) return (centreX * s) to (centreY * s)

        // A box too small to have an inside: the centre, with a pixel of slop so it is not the same
        // point every time.
        if (w < TINY || h < TINY) {
            val jx = rnd.nextFloat() * 2f - 1f
            val jy = rnd.nextFloat() * 2f - 1f
            return ((centreX + jx) * s) to ((centreY + jy) * s)
        }

        // His own spot inside the box, in the capture's pixels: both stored values are in the screen's
        // pixels at teach time, and the runner divides the press by the scale in the same way when it
        // hands a failed step over. An offset that does not fit inside the box is not an offset.
        var aimX = centreX
        var aimY = centreY
        if (step.pressX != 0f || step.pressY != 0f) {
            val ox = step.pressX / s - step.matchX
            val oy = step.pressY / s - step.matchY
            if (kotlin.math.abs(ox) <= w && kotlin.math.abs(oy) <= h) {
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
        return (x * s) to (y * s)
    }
}
