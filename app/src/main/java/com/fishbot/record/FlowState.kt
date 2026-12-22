package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Remembers which events are done, per day. A crash, a stop or a new run resumes where the bot left
 * off; the next day starts clean because the events change daily.
 */
class FlowState(context: Context) {

    private val prefs = context.getSharedPreferences(
        "flow_state_${AccountStore.active(context)}",
        Context.MODE_PRIVATE
    )
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun today(): String = dayFormat.format(Date())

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
