package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import org.json.JSONArray

/**
 * The small amount of state the events list keeps: the order he arranged, which events he ticked,
 * and whether a run only watches. Stored per game profile id.
 */
object FlowPrefs {

    private const val PREFS = "flow_ui"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(profileId: String, suffix: String) = "$profileId.$suffix"

    fun order(context: Context, profileId: String): List<String> {
        val raw = prefs(context).getString(key(profileId, "order"), null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveOrder(context: Context, profileId: String, ids: List<String>) {
        val array = JSONArray()
        ids.forEach { array.put(it) }
        prefs(context).edit().putString(key(profileId, "order"), array.toString()).apply()
    }

    fun isEnabled(context: Context, profileId: String, eventId: String): Boolean =
        prefs(context).getBoolean(key(profileId, "on.$eventId"), true)

    fun setEnabled(context: Context, profileId: String, eventId: String, on: Boolean) {
        prefs(context).edit().putBoolean(key(profileId, "on.$eventId"), on).apply()
    }

    /** Moves [eventId] one place up or down in the saved order and returns the new order. */
    fun move(context: Context, profileId: String, events: List<FlowEvent>, eventId: String, delta: Int): List<String> {
        val ids = orderedIds(context, profileId, events).toMutableList()
        val from = ids.indexOf(eventId)
        if (from < 0) return ids
        val to = (from + delta).coerceIn(0, ids.size - 1)
        if (to == from) return ids
        ids.removeAt(from)
        ids.add(to, eventId)
        saveOrder(context, profileId, ids)
        return ids
    }

    fun orderedIds(context: Context, profileId: String, events: List<FlowEvent>): List<String> {
        val saved = order(context, profileId)
        val known = events.map { it.id }
        val result = saved.filter { known.contains(it) }.toMutableList()
        for (id in known) if (!result.contains(id)) result.add(id)
        return result
    }

    /** Events in his order, ticked ones only. */
    fun apply(context: Context, profile: GameProfile, flow: Flow): Flow {
        val ids = orderedIds(context, profile.id, flow.events)
        val ordered = ids.mapNotNull { id -> flow.events.firstOrNull { it.id == id } }
        return Flow(ordered.filter { isEnabled(context, profile.id, it.id) })
    }

    /**
     * «مراقبة فقط», stored once for the whole app.
     *
     * It used to be stored per event profile while the cell read and wrote only the current one, so
     * switching it on one profile left the others tapping - and six read sites each passed their own
     * fallback, so what it meant depended on who asked. One key, one writer (the cell), and the value
     * is written on first read so the store is always the record. The default is the safe side: a
     * fresh install watches and does not tap.
     */
    private const val MONITOR_ONLY = "monitor_only_global"

    fun monitorOnly(context: Context): Boolean {
        val p = prefs(context)
        if (!p.contains(MONITOR_ONLY)) {
            // Migration, and it is not optional: before this key existed the value was stored per
            // event profile, and the profile he set is the one he expects after the update. Take it
            // from there first; only a fresh install with no old value gets the safe default, which
            // is monitor-only - a bot that watches and does not tap until he says otherwise.
            val old = key(GameProfiles.current().id, "monitor")
            val value = if (p.contains(old)) p.getBoolean(old, true) else true
            p.edit().putBoolean(MONITOR_ONLY, value).apply()
        }
        return p.getBoolean(MONITOR_ONLY, true)
    }

    fun setMonitorOnly(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(MONITOR_ONLY, on).apply()
    }
}
