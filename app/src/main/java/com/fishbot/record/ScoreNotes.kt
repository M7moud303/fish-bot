package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What a step scored the first time it was found on a real screen, and what happens when it scores
 * less later. A step whose score drops is marked fragile, so he hears about a weakening step after
 * one run instead of after a silent miss.
 */
object ScoreNotes {

    /** Below this drop from the taught score, a step is called fragile. */
    private const val DROP = 0.05

    /**
     * Records one match. Returns true when the step was just marked fragile, which is worth saying
     * out loud. The first sighting only stores the score.
     */
    fun note(context: Context, eventId: String, stepId: String, score: Double): Boolean {
        val target = locate(context, eventId) ?: return false
        val json = try {
            JSONObject(target.file.readText())
        } catch (e: Exception) {
            return false
        }
        val array = json.optJSONArray(target.side) ?: return false
        var changed = false
        var demoted = false
        for (i in 0 until array.length()) {
            val step = array.optJSONObject(i) ?: continue
            if (step.optString("id") != stepId) continue
            val seen = step.optDouble("seen", -1.0)
            if (seen < 0.0) {
                step.put("seen", score)
                changed = true
            } else if (score < seen - DROP && !step.optBoolean("fragile", false)) {
                step.put("fragile", true)
                step.put(
                    "anchor",
                    "الدرجة نزلت من ${(seen * 100).toInt()}% لـ${(score * 100).toInt()}% — خطوة هشة"
                )
                changed = true
                demoted = true
            }
            break
        }
        if (!changed) return false
        return try {
            target.file.writeJsonAtomic(json.toString(2))
            demoted
        } catch (e: Exception) {
            false
        }
    }

    private data class Target(val file: File, val side: String)

    /** Which file and which side of it the event id belongs to. */
    private fun locate(context: Context, eventId: String): Target? {
        val account = AccountStore.active(context)
        return when {
            eventId.startsWith("rowpath:") -> Target(
                File(AccountStore.dir(context, account), "window/${eventId.removePrefix("rowpath:")}.json"),
                "path"
            )
            eventId.startsWith("rowplay:") -> Target(
                File(AccountStore.dir(context, account), "window/${eventId.removePrefix("rowplay:")}.json"),
                "play"
            )
            eventId.startsWith("path-") -> Target(
                File(AccountStore.dir(context, account), "modes/${eventId.removePrefix("path-")}.json"),
                "path"
            )
            eventId.startsWith("play-") -> Target(
                File(AccountStore.dir(context, account), "modes/${eventId.removePrefix("play-")}.json"),
                "play"
            )
            else -> null
        }
    }
}
