package com.fishbot.ui

/**
 * One motion, driven by one number.
 *
 * The drag and the animation both feed a progress value from 0 (at rest) to 1 (fully arrived), and
 * everything else is read from it: how far the page has travelled, how much it has scaled, how dark
 * the scrim behind it is, and how round its leading corners are. Because there is one source, the
 * page cannot move one way under the finger and another way when the animation takes over.
 *
 * The shape is the reference he sent: the page arrives from the right at full width, its leading
 * corners rounded while it travels, over a scrim that darkens as it comes.
 */
object PageMotion {

    /** How far the page underneath gives ground, as a fraction of the width. */
    const val BEHIND_TRAVEL = 0.30f

    /** How much it shrinks. A few percent, not a lot. */
    const val BEHIND_SCALE = 0.06f

    /** The scrim at its darkest, at progress 1. */
    const val SCRIM_ALPHA = 0.45f

    /** The leading corner radius while the page is travelling, in dp. */
    const val LEADING_RADIUS_DP = 22f

    /** Where the incoming page sits: full width away at 0, in place at 1. */
    fun incomingTranslation(progress: Float, widthPx: Float): Float =
        widthPx * (1f - progress.coerceIn(0f, 1f))

    /** The page underneath: 0 at rest, BEHIND_TRAVEL of the width when the new page has arrived. */
    fun behindTranslation(progress: Float, widthPx: Float): Float =
        -widthPx * BEHIND_TRAVEL * progress.coerceIn(0f, 1f)

    fun behindScale(progress: Float): Float =
        1f - BEHIND_SCALE * progress.coerceIn(0f, 1f)

    fun scrimAlpha(progress: Float): Float = SCRIM_ALPHA * progress.coerceIn(0f, 1f)

    /**
     * The leading corners are round while the page travels and square once it is at rest, so a
     * settled page has no radius it did not earn.
     */
    fun leadingRadius(progress: Float, density: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return LEADING_RADIUS_DP * density * (1f - p)
    }
}
