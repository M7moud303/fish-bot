package com.fishbot.ui

import android.view.View

/**
 * What the pages wear on top of their content, in one place.
 *
 * He chose the window system as the way back: the pages move like windows, and the way out of a page
 * is the window itself - the swipe and the system back. That leaves no visible back control inside
 * the system. He may flip the other way later (drop the windows, keep the button), so it is one flag
 * here and every back control reads it: nothing is welded into a page.
 */
object Chrome {

    /** False: the windows are the way back and no page shows a back control. */
    @JvmField
    var backControl: Boolean = false

    /**
     * The two designs, by the names he gave them. Both are whole looks, not a flag on one look:
     * switching is this constant and a build, and neither is thrown away.
     *
     * Style 1 - smoked stacked glass: the 303 hero he pointed at ("دا حلو وانا عايز اعمل كله زيه").
     *   A low white body tint, one soft light from the upper left, the aqua-to-gold refraction ring
     *   on the inside edge, a 1dp rim, the superellipse corner. The hero keeps its stacked glass
     *   layers and the state colour on its digits.
     * Style 2 - the flat single-material card of build 175 ("بس احفظ النسخه دي لانها حلوه بردو"):
     *   one dark fill, one vertical specular over the top third, one 1dp rim, same corner.
     */
    enum class Style { STYLE_1, STYLE_2 }

    /** What the whole app wears. Style 1 is the one he asked for, so it is the default. */
    @JvmField
    var style: Style = Style.STYLE_1

    /** True while the app is wearing Style 1, the smoked glass. */
    fun glass(): Boolean = style == Style.STYLE_1

    /** Applies the flag to a back control a page has just built. */
    fun back(view: View) {
        view.visibility = if (backControl) View.VISIBLE else View.GONE
    }
}
