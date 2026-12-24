package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context

/**
 * Remembers which events are done, per day. A crash, a stop or a new run resumes where the bot left
 * off; the next day starts clean because the events change daily.
 *
 * The day itself comes from [TodaySource], the app's one reading of it, and not from a formatter of
 * its own: what was done belongs to the day the game is having, which is not the same thing as the
 * day this process happened to start on.
 */
class FlowState(context: Context) {

    private val app = context.applicationContext

    private val prefs = app.getSharedPreferences(
        "flow_state_${AccountStore.active(app)}",
        Context.MODE_PRIVATE
    )

    fun today(): String = TodaySource.dayKey(app)

    /** pending, done or skipped for [eventId] today. */
    fun status(eventId: String): String = prefs.getString("${today()}/$eventId", PENDING) ?: PENDING

    fun mark(eventId: String, value: String) {
        prefs.edit().putString("${today()}/$eventId", value).apply()
    }

    fun isDoneToday(eventId: String): Boolean = status(eventId) == DONE

    fun resetToday() {
        val prefix = "${today()}/"
        val edit = prefs.edit()
        for (key in prefs.all.keys) if (key.startsWith(prefix)) edit.remove(key)
        edit.apply()
    }

    companion object {
        const val PENDING = "pending"
        const val DONE = "done"
        const val SKIPPED = "skipped"
    }
}
