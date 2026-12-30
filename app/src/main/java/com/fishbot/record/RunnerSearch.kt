package com.fishbot.record

import android.graphics.Bitmap

/**
 * The search the runner makes, in one place, so it can be tested as the runner makes it.
 *
 * This was the body of FlowRunner's `find` lambda: the call that every picture look in a run goes
 * through, with the runner's own choices baked in - the colour floor at [MatchThreshold.CHROMA], the
 * anchor the ambiguity gate decides with, the step's expected size, and whether the guessed sizes are
 * tried at all. A lambda inside a runner constructor cannot be reached by a test that does not build a
 * runner, so the one call that decides whether a twin of the button is pressed was covered only by
 * tests that drove [TemplateMatcher] directly - and those keep passing when the runner stops asking for
 * the gate.
 *
 * Two consequences that matter, both of them the reason this file exists:
 *
 * - The gate lives in [TemplateMatcher.findAtScale], and it is reached from here only because
 *   `colourMin` and the anchor are passed. A test that calls this with a screen holding two of the
 *   same control fails loudly if either the gate or the anchor stops being passed.
 * - There is one copy of the runner's search configuration. A second copy at a call site is how the
 *   runner and its tests end up disagreeing about what a look means.
 */
object RunnerSearch {

    /**
     * One look at the screen for one picture, as a run makes it.
     *
     * [priorFx]/[priorFy] are where the picture is expected, [anchorFx]/[anchorFy] are where it was
     * taught - the second is read only when the screen turns out to hold two of the same thing.
     * [fullSearch] false means the guessed sizes are skipped: a miss becomes cheaper and a step can
     * only be found later, never pressed wrongly.
     */
    fun find(
        screen: TemplateMatcher.Screen,
        template: Bitmap,
        mask: Bitmap?,
        threshold: Double,
        priorFx: Float = 0f,
        priorFy: Float = 0f,
        expectedScale: Float = 0f,
        anchorFx: Float = 0f,
        anchorFy: Float = 0f,
        fullSearch: Boolean = true
    ): Match? = TemplateMatcher.findTolerant(
        screen = screen,
        template = template,
        threshold = threshold,
        mask = mask,
        expectFx = priorFx,
        expectFy = priorFy,
        expectedScale = expectedScale,
        // A winner whose colour is wrong is no winner: the brightness score cannot tell a red item
        // from a green one of the same brightness, and the tap that follows would land on the wrong
        // one. The ticket guard is not on this path, on purpose: its asymmetry is the other way
        // round, and a colour veto must never be able to clear a grey match.
        colourMin = MatchThreshold.CHROMA,
        fullSearch = fullSearch,
        anchorFx = anchorFx,
        anchorFy = anchorFy
    )

    /** Why the last look was refused, in [TemplateMatcher]'s words: "ambiguous", "colour" or "". */
    fun refusal(): String = TemplateMatcher.lastRefusal

    /**
     * True when the last look refused because the screen held two of the same thing.
     *
     * A refusal and an absence are both `null` from [find], and a caller that asks a yes/no question -
     * is this event on the screen, is the row I pressed still there - needs to tell them apart: two
     * twins mean "cannot tell", which is not the same answer as "gone".
     */
    fun refusedAsAmbiguous(): Boolean =
        TemplateMatcher.lastRefusal == TemplateMatcher.AMBIGUITY_REFUSAL ||
            TemplateMatcher.lastRefusal == TemplateMatcher.NO_ANCHOR_REFUSAL
}
