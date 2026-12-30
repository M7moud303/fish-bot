package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.content.Context
import android.widget.Toast as Toast

/**
 * One place for a short sentence on screen, so every failure can be said the same way.
 *
 * «الاشعارات» governs this. Off means the app stops talking to him unprompted: no toast, no line.
 * The mandatory foreground-service notification is not this and cannot be suppressed - it is the
 * only thing that survives the switch, which is what the cell's own subtitle says.
 */
object Say {

    private fun prefs(context: Context) =
        context.getSharedPreferences(BubbleService.PREFS, Context.MODE_PRIVATE)

    /** Written beside the value the first time he touches the switch. See [enabled]. */
    private const val KEY_SAY_CHOSEN = "say_on.chosen"

    /** The saved choice. On unless he turned it off. */
    fun enabled(context: Context): Boolean {
        val p = prefs(context)
        if (p.contains(BubbleService.KEY_SAY_ON)) return p.getBoolean(BubbleService.KEY_SAY_ON, true)
        // Chosen before and the value is gone: his silence does not come back as the default on.
        if (p.getBoolean(KEY_SAY_CHOSEN, false)) return false
        return true
    }

    fun set(context: Context, on: Boolean) {
        // commit: a switch he set, and the value it falls back to is ON - a lost write would turn his
        // silence back into speech.
        prefs(context).edit()
            .putBoolean(BubbleService.KEY_SAY_ON, on)
            .putBoolean(KEY_SAY_CHOSEN, true)
            .commit()
    }

    fun show(context: Context, text: String) {
        if (text.isBlank()) return
        if (!enabled(context)) return
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    /**
     * A line that explains why something did not happen.
     *
     * «الاشعارات» is the app's own chatter and he may turn it off. It is not allowed to silence a
     * refusal: with the switch off, a press that does nothing and says nothing is the worst state
     * the app can be in, so anything that explains a failure ignores the switch.
     */
    fun refuse(context: Context, text: String) {
        if (text.isBlank()) return
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    /**
     * A line he has to read to act on, whatever the chatter switch says.
     *
     * «الإشعارات» is the app talking to him unprompted, and he may turn that off. An instruction is
     * not that: «علّم» produces no change on this screen at all, and the sentence about what to do in
     * the game is the entire result of the press - silencing it leaves a button that looks dead. The
     * same is true of the line that arms a delete, where the second press is what removes an event.
     */
    fun instruction(context: Context, text: String) {
        if (text.isBlank()) return
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
