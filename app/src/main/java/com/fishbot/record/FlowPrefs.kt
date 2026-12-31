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

    /**
     * The hour the app's day starts, 0-23, local time.
     *
     * The game's day starts at its own server reset, not at local midnight, and the two are hours apart: between them
     * every row that was «تم» flipped back to «لسه», the nightly run replayed the same content for nothing, and the cap
     * was spent on a game day that had not begun. 0 is local midnight, which is what every build before this did, so
     * a phone that never sets it behaves exactly as it did.
     */
    fun dayStartHour(context: Context): Int = prefs(context).getInt("dayStartHour", 0).coerceIn(0, 23)

    fun setDayStartHour(context: Context, hour: Int) {
        prefs(context).edit().putInt("dayStartHour", hour.coerceIn(0, 23)).apply()
    }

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

    /** Written beside the value the first time he touches the switch. See [monitorOnly]. */
    private const val MONITOR_CHOSEN = "monitor_only_global.chosen"

    fun monitorOnly(context: Context): Boolean {
        val p = prefs(context)
        if (p.contains(MONITOR_ONLY)) return p.getBoolean(MONITOR_ONLY, true)
        // A read does not write. It used to store the default here, which made the store the record of
        // a value he never chose: a write lost before it reached the disk, or a restore from a backup
        // taken before this key existed, came back as monitor-only ON - the bot watching and not
        // pressing, with nothing on the screen saying why. The migration is still read: before this key
        // existed the value lived per event profile, and the profile he set is the one he expects after
        // the update. Only a device with neither gets the safe default, and it gets it without writing.
        // Chosen before, value gone: the bot does not go back to watching-only behind him.
        if (p.getBoolean(MONITOR_CHOSEN, false)) return false
        val old = key(GameProfiles.current().id, "monitor")
        return if (p.contains(old)) p.getBoolean(old, true) else true
    }

    fun setMonitorOnly(context: Context, on: Boolean) {
        // commit: this is a switch he set, and the value it falls back to is the one that stops the bot
        // pressing. A write the system can lose is a switch that came back on by itself.
        prefs(context).edit()
            .putBoolean(MONITOR_ONLY, on)
            .putBoolean(MONITOR_CHOSEN, true)
            .commit()
    }
}
