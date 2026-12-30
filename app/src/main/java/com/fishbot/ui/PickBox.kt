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
     * One rule on both pages: adding a tick to a row that cannot play is refused with the reason at the
     * press, and taking a tick off is always allowed. The two pages used to differ - the pill refused
     * to add and the list's box did not - so the same press had two answers, and a row that got benched
     * or lost a picture kept a tick he could not clear where he saw it while the run skipped the row.
     * Whether a row can play is the run's answer to give; whether the tick can be drawn is this one's.
     */
    fun toggle(context: Context, rowId: String): Boolean {
        com.fishbot.store.RunPick.toggle(context, rowId)
        val on = com.fishbot.store.RunPick.isOn(context, rowId)
        // One selection at a time, kept here because here is where both doors meet. The run reads a
        // picked row before the ticks, so a tick made beside a pick is drawn and ignored - the list's
        // box cleared the pick after the toggle and the row page's pill did not, so a tick made on the
        // row's own page did nothing until the next start, after the pick had cleared itself.
        if (on) com.fishbot.store.BotConfigLoader.setRunEvent(context, "")
        return on
    }

    /** What the event page's pill says the press will do. */
    fun label(context: Context, rowId: String): String =
        if (com.fishbot.store.RunPick.isOn(context, rowId)) "متعلَّم للتشغيل" else "علّم عليه للتشغيل"
}
