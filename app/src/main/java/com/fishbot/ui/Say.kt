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

    /** The saved choice. On unless he turned it off. */
    fun enabled(context: Context): Boolean =
        prefs(context).getBoolean(BubbleService.KEY_SAY_ON, true)

    fun set(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(BubbleService.KEY_SAY_ON, on).apply()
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
}
