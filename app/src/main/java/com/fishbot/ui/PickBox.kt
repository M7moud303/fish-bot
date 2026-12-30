package com.fishbot.ui

import android.content.Context
import android.graphics.drawable.Drawable

/**
 * The tick that says which events the one run button plays, drawn and written in one place.
 *
 * The selection had four defects in an hour, and every one of them was the same shape: the tick was
 * written here, read there, and drawn somewhere else. The list's box and the event page's pill now ask
 * this object for the same answers, so the fifth cannot come from two pages disagreeing.
 */
object PickBox {

    /** The box itself, in both states. One drawable, so the tick and the empty box cannot drift. */
    fun drawable(context: Context, on: Boolean): Drawable {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        return android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(7).toFloat()
            setColor(if (on) Surface.GOLD else 0x00000000)
            setStroke(dp(1).coerceAtLeast(1), if (on) Surface.GOLD else 0x66FFFFFF)
        }
    }

    /**
     * Flips the tick and answers what it is now.
     *
     * Always allowed, on both pages. The list's box and the event page's pill used to differ: the box
     * toggled whatever the row's state, and the pill refused a benched row or a row with no pictures -
     * so a tick he could see was a tick he could not clear, and the run counted it while skipping the
     * row. Whether a row can play is the run's answer to give, not the tick's.
     */
    fun toggle(context: Context, rowId: String): Boolean {
        com.fishbot.store.RunPick.toggle(context, rowId)
        return com.fishbot.store.RunPick.isOn(context, rowId)
    }

    /** What the event page's pill says the press will do. */
    fun label(context: Context, rowId: String): String =
        if (com.fishbot.store.RunPick.isOn(context, rowId)) "متعلَّم للتشغيل" else "علّم عليه للتشغيل"
}
