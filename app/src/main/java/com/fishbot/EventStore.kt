package com.fishbot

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

    private fun file(context: Context, eventId: String): File =
        File(AccountStore.eventsDir(context), "$eventId.json")

    private fun read(context: Context, eventId: String): JSONObject? = try {
        val f = file(context, eventId)
        if (f.isFile) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    private fun write(context: Context, eventId: String, json: JSONObject) {
        try {
            file(context, eventId).writeText(json.toString(2))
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
        json.put("stats", stats)
        write(context, eventId, json)
    }

    /** A run that failed: counted, and the event goes under review rather than being trusted. */
    fun noteFailure(context: Context, eventId: String, reason: String) {
        val json = read(context, eventId) ?: return
        val stats = json.optJSONObject("stats") ?: JSONObject()
        stats.put("runs", stats.optInt("runs") + 1)
        stats.put("failed", stats.optInt("failed") + 1)
        json.put("stats", stats)
        json.put("state", REVIEW)
        json.put("reviewReason", reason)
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
