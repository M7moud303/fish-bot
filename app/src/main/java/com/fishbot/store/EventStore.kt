package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * What the bot has learned about one event beyond its steps: how many times it ran, how many times
 * it worked, and whether it is under review. One file per event per account.
 */
object EventStore {

    const val OK = "ok"
    const val REVIEW = "review"

    /** Three failures in a row and the event stops being offered on its own. */
    const val FAILS_TO_BENCH = 3

    /**
     * The file one event's stats belong in.
     *
     * A row of the events window is its own file, and a run records its failures under the row's
     * "rowpath:" id while the bench check asks for the bare id. With the two looked up in the same
     * folder, neither found the other's file: nothing was ever counted, a failing row was offered
     * again on every run, and the card had no reason to show. One key space - the row's own file -
     * makes the run's record and the list's question the same question.
     */
    private fun file(context: Context, eventId: String): File {
        val rowId = eventId.removePrefix("rowpath:").removePrefix("rowplay:")
        val sharedRow = File(SharedStore.windowDir(context), "$rowId.json")
        if (sharedRow.isFile) return sharedRow
        val ownRow = File(AccountStore.dir(context), "window/$rowId.json")
        if (ownRow.isFile) return ownRow
        return File(AccountStore.eventsDir(context), "$eventId.json")
    }

    private fun read(context: Context, eventId: String): JSONObject? = try {
        val f = file(context, eventId)
        if (f.isFile) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    private fun write(context: Context, eventId: String, json: JSONObject) {
        try {
            file(context, eventId).writeJsonAtomic(json.toString(2))
        } catch (e: Exception) {
            // Losing a stat is never worth crashing a run.
        }
    }

    /** True when this event needs his eyes: it failed, or it was created without being confirmed. */
    fun isUnderReview(context: Context, eventId: String): Boolean =
        (read(context, eventId)?.optString("state") ?: OK) == REVIEW

    fun markReview(context: Context, eventId: String, reason: String) {
        val json = read(context, eventId) ?: return
        json.put("state", REVIEW)
        json.put("reviewReason", reason)
        json.put("reviewedAt", System.currentTimeMillis())
        write(context, eventId, json)
    }

    fun markOk(context: Context, eventId: String) {
        val json = read(context, eventId) ?: return
        json.put("state", OK)
        json.remove("reviewReason")
        write(context, eventId, json)
    }

    /** A run that worked: the event earns trust and keeps the score of how often it does. */
    fun noteSuccess(context: Context, eventId: String) {
        val json = read(context, eventId) ?: return
        val stats = json.optJSONObject("stats") ?: JSONObject()
        stats.put("runs", stats.optInt("runs") + 1)
        stats.put("ok", stats.optInt("ok") + 1)
        // A run that worked breaks the streak, so one bad evening does not bench a good event.
        stats.put("streak", 0)
        json.put("stats", stats)
        // And it clears the last stop, so an old reason never sits under a row that just worked.
        json.put("state", OK)
        json.remove("reviewReason")
        json.remove("reviewAtStep")
        json.remove("reviewOfSteps")
        write(context, eventId, json)
    }

    /**
     * A run that failed: counted, and the event goes under review rather than being trusted. Where
     * it stopped is kept too, so the card can say it afterwards instead of going quiet.
     */
    fun noteFailure(context: Context, eventId: String, reason: String, step: Int = 0, steps: Int = 0) {
        val json = read(context, eventId) ?: return
        val stats = json.optJSONObject("stats") ?: JSONObject()
        stats.put("runs", stats.optInt("runs") + 1)
        stats.put("failed", stats.optInt("failed") + 1)
        stats.put("streak", stats.optInt("streak") + 1)
        json.put("stats", stats)
        json.put("state", REVIEW)
        json.put("reviewReason", reason)
        if (step > 0) json.put("reviewAtStep", step)
        if (steps > 0) json.put("reviewOfSteps", steps)
        json.put("reviewedAt", System.currentTimeMillis())
        write(context, eventId, json)
    }

    /** How many runs in a row have failed; a success puts it back to zero. */
    fun consecutiveFailures(context: Context, eventId: String): Int =
        read(context, eventId)?.optJSONObject("stats")?.optInt("streak", 0) ?: 0

    /**
     * True once an event has failed [FAILS_TO_BENCH] runs in a row. It stays out of automatic runs
     * until he teaches it again: burning every run on a path that no longer matches is worse than
     * saying plainly that it needs him.
     */
    fun isBenched(context: Context, eventId: String): Boolean =
        consecutiveFailures(context, eventId) >= FAILS_TO_BENCH

    /** A fresh teach clears the bench and the streak, so the next run starts from zero. */
    fun clearBench(context: Context, eventId: String) {
        val json = read(context, eventId) ?: return
        val stats = json.optJSONObject("stats") ?: JSONObject()
        stats.put("streak", 0)
        json.put("stats", stats)
        json.put("state", OK)
        json.remove("reviewReason")
        write(context, eventId, json)
    }

    /** Remembers where a step's control was last found, so a later run can look there first. */
    fun noteAnchor(context: Context, eventId: String, stepId: String, x: Float, y: Float) {
        val json = read(context, eventId) ?: return
        val anchors = json.optJSONObject("anchors") ?: JSONObject()
        anchors.put(stepId, JSONObject().put("x", x.toDouble()).put("y", y.toDouble()))
        json.put("anchors", anchors)
        write(context, eventId, json)
    }
}
