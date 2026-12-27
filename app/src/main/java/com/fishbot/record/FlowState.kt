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

    /**
     * When the app last handed this event to a run today, wall clock, 0 when it has not.
     *
     * Kept here rather than on the event file because it is a fact about this bot's behaviour and
     * not about the event: the row's own record says how a run went, this says when the app last
     * walked into it, which is what a cooldown is for.
     */
    fun playedAt(eventId: String): Long = prefs.getLong("${today()}/at/$eventId", 0L)

    fun notePlayed(eventId: String, at: Long) {
        prefs.edit().putLong("${today()}/at/$eventId", at).apply()
    }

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
