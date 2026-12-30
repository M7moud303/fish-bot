package com.fishbot.record

/**
 * Whether a step's picture holds one of this app's own windows.
 *
 * The bubble, the panel and the dim are windows of ours drawn over the game, and a capture of the screen
 * is a capture of the screen: they are in the frame. A press beside the bubble is a press on the game -
 * the tap gate already refuses one that lands inside the window - but the picture cut around a press is
 * 220 screen pixels wide, so a bubble parked at that edge sits inside the picture. On a run the bubble
 * has moved and the panel is shut, so a picture of our own control is a picture that can never match,
 * while the page calls the step taught.
 *
 * The rects arrive in the crop's own pixels, from CropMap.rectInCrop, as the windows were at the press.
 * Null means "no such window", never "unknown": an unknown window must not refuse a picture, because
 * refusing on a guess costs him a step he taught.
 */
object StepPicture {

    /** The collapsed floating bubble was in the picture. */
    const val OWN_BUBBLE = "own-bubble"

    /** The open panel was in the picture. */
    const val OWN_PANEL = "own-panel"

    /**
     * Which of our windows the crop holds, or null when it holds none.
     *
     * Any overlap counts, and the rects are the windows themselves rather than grown ones, so a bubble
     * that merely sits beside the crop does not refuse it. Half a bubble at the edge is still the
     * bubble: the matcher looks for the whole template, and a template holding our disc finds our disc.
     */
    fun ownControlsIn(cropW: Int, cropH: Int, bubble: IntArray?, panel: IntArray?): String? {
        if (overlaps(cropW, cropH, bubble)) return OWN_BUBBLE
        if (overlaps(cropW, cropH, panel)) return OWN_PANEL
        return null
    }

    /** True when [rect] shares any pixel with a [w] by [h] crop whose origin is 0,0. */
    fun overlaps(w: Int, h: Int, rect: IntArray?): Boolean {
        if (rect == null || rect.size < 4 || w <= 0 || h <= 0) return false
        return rect[0] < w && rect[2] > 0 && rect[1] < h && rect[3] > 0
    }
}
