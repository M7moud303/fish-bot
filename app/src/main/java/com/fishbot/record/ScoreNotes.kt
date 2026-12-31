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
 * less later: the step is marked fragile, with a note saying what the score fell from and to.
 *
 * Called from the runner's first-hit path - the one place a run knows both the step and the score it
 * matched at - so "he hears about a weakening step after one run instead of after a silent miss" is a
 * promise the app keeps. The first sighting only stores the score; a later drop marks the step once,
 * and the return value is what the runner says out loud.
 *
 * A shared step is one step for every row that uses it, so its score belongs to the library and the
 * weakening is written once, into every row that references it, by StepLibrary.
 *
 * Nothing is written when nothing changed: see updateJsonAtomicIfChanged. This is called on a press,
 * and a step that scored the same again has nothing to say.
 */
object ScoreNotes {

    /** Below this drop from the taught score, a step is called fragile. */

    /**
     * Records one match. Returns true when the step was just marked fragile, which is worth saying
     * out loud. The first sighting only stores the score.
     */
    fun note(
        context: Context,
        eventId: String,
        stepId: String,
        score: Double,
        /**
         * True when this score came from a run whose events the sweep found.
         *
         * The bar the note judges against has to be the bar the run judged at, and since the entry
         * exemption only holds for a run with no sweep behind it, that fact has to travel with the
         * score. Defaults to false - the shape every caller had before - because a run that names its
         * event is the case the exemption protects.
         */
        swept: Boolean = false
    ): Boolean {
        val target = locate(context, eventId) ?: return false
        var demoted = false
        // Read, change and write as one step: the row file also holds the steps and the stats, and
        // a copy read a moment ago would put back what a teach had just changed. The write only
        // happens when this call changed something: a press that scored what the step already scored
        // has nothing to say, and rewriting the whole row to say it is the cost this avoids.
        target.file.updateJsonAtomicIfChanged { json ->
            val array = json.optJSONArray(target.side) ?: return@updateJsonAtomicIfChanged false
            // The entry is the first step with a picture, not index 0 - the same rule the runner judges
            // by (EntryAbsence.entryIndex). Read as index 0, this gave the exemption to a picture-less
            // draft that never plays, and lowered the bar on the picture the whole row is recognised by,
            // so a weakening entry could go unsaid.
            val entryAt = EntryAbsence.entryIndexOfImages(
                (0 until array.length()).map { array.optJSONObject(it)?.optString("image").orEmpty() }
            )
            for (i in 0 until array.length()) {
                val step = array.optJSONObject(i) ?: continue
                if (step.optString("id") != stepId) continue
                val ref = step.optString("ref")
                if (ref.isNotBlank()) {
                    // A shared step is one step for every row that uses it, so its score belongs to
                    // the library and a weakening is written once, into each row that references it.
                    // This row file is not touched at all. The bar is the one this run judged it at,
                    // read the same way the runner reads it: the library owns the number, this row's
                    // history can lower it, and the path's first step is never lowered.
                    val sharedBar = StepLibrary.resolve(context, ref)?.threshold
                        ?: step.optDouble("threshold", MatchThreshold.STEP)
                    val configuredShared = MatchThreshold.taught(sharedBar)
                    val bar = AdaptiveThreshold.barFor(
                        configuredShared,
                        EventRows.recordFrom(step),
                        isPathEntry = target.side == "path" && i == entryAt,
                        recognisedBySweep = swept
                    )
                    demoted = StepLibrary.noteScore(context, ref, score, bar)
                    return@updateJsonAtomicIfChanged false
                }
                // The rule is Fragility's, against the bar this step PLAYS at - not the one it was taught
                // with, and not the first score it ever got. The runner judges a step at
                // AdaptiveThreshold.effective(configured, record) - the history can lower the bar - and
                // reading the configured number here called a step fragile for scoring 0.82 while it was
                // running at 0.80. The entry step is never lowered, the same exception the runner makes.
                val configured = MatchThreshold.taught(step.optDouble("threshold", MatchThreshold.STEP))
                // The bar comes from the one rule the runner uses too: the path's first step is the
                // picture the row is recognised by and is never lowered, everything else follows its
                // own history.
                val threshold = AdaptiveThreshold.barFor(
                    configured,
                    EventRows.recordFrom(step),
                    isPathEntry = target.side == "path" && i == entryAt,
                    recognisedBySweep = swept
                )
                val fragileNow = step.optBoolean("fragile", false)
                val after = Fragility.after(
                    seen = step.optDouble("seen", -1.0),
                    fragile = fragileNow,
                    anchor = step.optString("anchor"),
                    score = score,
                    threshold = threshold
                ) ?: return@updateJsonAtomicIfChanged false
                if (after.seen >= 0.0) step.put("seen", after.seen)
                step.put("fragile", after.fragile)
                if (after.anchor.isBlank()) step.remove("anchor") else step.put("anchor", after.anchor)
                demoted = after.fragile && !fragileNow
                return@updateJsonAtomicIfChanged true
            }
            false
        }
        return demoted
    }

    private data class Target(val file: File, val side: String)

    /** Which file and which side of it the event id belongs to. */
    private fun locate(context: Context, eventId: String): Target? {
        val account = AccountStore.active(context)
        return when {
            eventId.startsWith("rowpath:") -> rowFile(context, account, eventId.removePrefix("rowpath:"))
                ?.let { Target(it, "path") }
            eventId.startsWith("rowplay:") -> rowFile(context, account, eventId.removePrefix("rowplay:"))
                ?.let { Target(it, "play") }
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
     * The file a taught row actually lives in, resolved the way the store resolves it.
     *
     * The two window folders were not enough: a catalogue row - one another account taught, which the list unions in
     * and the run plays like any other - resolved to a file that does not exist, so its steps were never scored,
     * never marked fragile and never demoted, and nothing was logged to say so. [RowHome] is the one order.
     */
    private fun rowFile(context: Context, account: String, rowId: String): File? = RowHome.of(
        shared = File(SharedStore.windowDir(context), "$rowId.json"),
        own = File(AccountStore.dir(context, account), "window/$rowId.json"),
        catalogue = File(GlobalEvents.dir(context), "$rowId.json")
    )
}
