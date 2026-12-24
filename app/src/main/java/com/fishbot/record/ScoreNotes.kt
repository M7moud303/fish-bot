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
        var demoted = false
        // Read, change and write as one step: the row file also holds the steps and the stats, and
        // a copy read a moment ago would put back what a teach had just changed.
        target.file.updateJsonAtomic { json ->
            val array = json.optJSONArray(target.side) ?: return@updateJsonAtomic
            for (i in 0 until array.length()) {
                val step = array.optJSONObject(i) ?: continue
                if (step.optString("id") != stepId) continue
                val ref = step.optString("ref")
                if (ref.isNotBlank()) {
                    // A shared step is one step for every row that uses it, so its score belongs to
                    // the library and a weakening is written once, into each row that references it.
                    demoted = StepLibrary.noteScore(context, ref, score, DROP)
                    return@updateJsonAtomic
                }
                val seen = step.optDouble("seen", -1.0)
                if (seen < 0.0) {
                    step.put("seen", score)
                } else if (score < seen - DROP && !step.optBoolean("fragile", false)) {
                    step.put("fragile", true)
                    step.put(
                        "anchor",
                        "الدرجة نزلت من ${(seen * 100).toInt()}% لـ${(score * 100).toInt()}% — خطوة هشة"
                    )
                    demoted = true
                }
                break
            }
        }
        return demoted
    }

    private data class Target(val file: File, val side: String)

    /** Which file and which side of it the event id belongs to. */
    private fun locate(context: Context, eventId: String): Target? {
        val account = AccountStore.active(context)
        return when {
            eventId.startsWith("rowpath:") -> Target(
                rowFile(context, account, eventId.removePrefix("rowpath:")),
                "path"
            )
            eventId.startsWith("rowplay:") -> Target(
                rowFile(context, account, eventId.removePrefix("rowplay:")),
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

    /**
     * The file a taught row actually lives in: the shared folder first, since that is where a row
     * taught now lands and what the app reads, then the account folder for one not yet moved.
     */
    private fun rowFile(context: Context, account: String, rowId: String): File {
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        return if (shared.isFile) shared else File(AccountStore.dir(context, account), "window/$rowId.json")
    }
}
