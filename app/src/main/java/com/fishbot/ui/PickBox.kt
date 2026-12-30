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
        // And the picked mode, which is the third direction of the same rule. The start takes a stored
        // mode when no row is picked, and a mode run walks the tree and never reads ticks - so a tick
        // made after he changed his mind about a mode left the mode armed and the ticks gold, and the
        // start played the mode he picked minutes ago. Unticking clears nothing: taking a tick off is
        // allowed and changes nothing else.
        // The one writer of this rule. Both doors - the list's box and the row page's pill - call this
        // and neither clears anything of its own: the two call sites that did were a second write of the
        // same clear inside the same press, and a rule answered in three places is the shape that lets a
        // fourth door answer differently.
        if (on) {
            com.fishbot.store.BotConfigLoader.setRunEvent(context, "")
            com.fishbot.store.BotConfigLoader.setRunMode(context, "")
        }
        return on
    }

    /** What the event page's pill says the press will do. */
    fun label(context: Context, rowId: String): String =
        if (com.fishbot.store.RunPick.isOn(context, rowId)) "متعلَّم للتشغيل" else "علّم عليه للتشغيل"
}
