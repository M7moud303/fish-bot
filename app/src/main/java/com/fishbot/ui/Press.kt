package com.fishbot.ui

import android.view.View

/**
 * The press every button answers.
 *
 * A button in this app is a view wearing the button material, and the material is one drawable
 * (Surface.button). That drawable already knows the view it is drawn on - it reads the page behind
 * its own rectangle through it - so this hangs the press there, on the first draw, and every button
 * gets it without a page remembering to ask.
 *
 * The pages used to call IosMotion.applyPressEffect themselves, one call per button, and the ones
 * that forgot stayed dead under a finger. This is the same effect, once, from the material.
 */
object Press {

    /** One entry per view that has it, so a redraw does not stack a second listener on the first. */
    private val applied = java.util.WeakHashMap<View, Boolean>()

    /**
     * Gives [view] the sink-and-spring-back press, once.
     *
     * No haptic: a button's own click already answers the finger, and a second buzz under the same
     * finger reads as a fault rather than as feedback.
     */
    fun attach(view: View) {
        if (applied.put(view, true) != null) return
        com.iosfeel.IosMotion.applyPressEffect(view, pressedScale = 0.97f, enableHaptic = false)
    }
}
