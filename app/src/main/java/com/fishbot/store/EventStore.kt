package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import com.fishbot.record.RunLedger
import org.json.JSONObject
import java.io.File

/**
 * What the bot has learned about one event beyond its steps: how many times it ran, how many times
 * it worked, and whether it is under review. One file per event per account.
 */
object EventStore {

    const val OK = "ok"
    const val REVIEW = "review"

    /**
     * How many failed runs in a row take a row out of automatic runs.
     *
     * Six, not three, and the number is not a preference: AdaptiveThreshold will not move a step's bar
     * until the record holds five scores, and a near miss at the taught position adds exactly one. At
     * three the row was benched with three of the five it needed and its bar still at the taught
     * value - five visits would have set the bar lower and the sixth would have worked. That is the
     * exact outcome AdaptiveThreshold's own header names as the thing it exists to prevent, and the
     * mechanism was simply unreachable.
     *
     * The cost is honest: a genuinely broken row now costs six failed events instead of three. Each is
     * one event that stops at its first bad step, not six full runs.
     */
    const val FAILS_TO_BENCH = 6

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
        // An event that lives in the shared catalogue - an event taught on another account, or one
        // moved there by the catalogue migration - has its file in events/, not in a window folder.
        // Without this the stats of every run of one went nowhere: updateJsonAtomic needs a file
        // that exists, so nothing was written, the event was never benched however often it failed,
        // and its row could not say how its last run went. The window copies are still preferred
        // above, because they are the row's live file.
        val catalogue = File(GlobalEvents.dir(context), "$rowId.json")
        if (catalogue.isFile) return catalogue
        return File(AccountStore.eventsDir(context), "$eventId.json")
    }

    private fun read(context: Context, eventId: String): JSONObject? = try {
        val f = file(context, eventId)
        if (f.isFile) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    /**
     * Applies a change to the event's file as it is at this moment, under the file's own lock.
     *
     * It used to read the document, change it and write the whole thing back. Since a row's steps
     * and its stats now live in the same file, a run aborting while a teach was landing wrote back
     * the steps it had read a moment earlier and undid the teach, the one loss he would feel.
     */
    /**
     * Writes one step's threshold into the file this event actually lives in.
     *
     * [file] is the one answer to "where is this event": the shared row first, then the account's own
     * row, then the catalogue, then the event's own file. Writing a step's number into the window copy
     * alone left the page that shows it reading the other file: the review proposed the same number
     * again after the press, the button under the sentence came back, and for an event that has no
     * window copy at all the press refused with «الخطوة مش في الحدث» about a step that was in the
     * event he was looking at. A row keeps its two sides under `path` and `play`; an event file keeps
     * one list under `steps`. All three are read through this same resolution, so all three are
     * written here, and the number is bounded by the policy's own floor and ceiling because a bar
     * outside them is either one nothing can reach or one that matches anything.
     */
    fun setThreshold(context: Context, eventId: String, stepId: String, threshold: Double): Boolean {
        if (eventId.isBlank() || stepId.isBlank()) return false
        val value = threshold.coerceIn(
            com.fishbot.learn.ThresholdPolicy.FLOOR,
            com.fishbot.learn.ThresholdPolicy.CEILING
        )
        var hit = false
        val wrote = file(context, eventId).updateJsonAtomic { json ->
            for (key in arrayOf("steps", "path", "play")) {
                val array = json.optJSONArray(key) ?: continue
                for (i in 0 until array.length()) {
                    val step = array.optJSONObject(i) ?: continue
                    if (step.optString("id") != stepId) continue
                    step.put("threshold", value)
                    hit = true
                }
            }
        }
        return wrote && hit
    }

    private fun update(context: Context, eventId: String, change: (JSONObject) -> Unit) {
        try {
            file(context, eventId).updateJsonAtomic(change)
        } catch (e: Exception) {
            // Losing a stat is never worth crashing a run.
        }
    }

    /**
     * What one run of this event did, kept on the event's own file.
     *
     * Until this, a run left nothing behind but a count and a stop reason: how long it took, how far
     * it got, how many touches it needed and how many steps were found on the first try were all
     * computed and thrown away, so a row could only say "it failed" and never "it took 4 minutes and
     * stopped at step 6 of 9". The runner fills it; this file only keeps it.
     */
    data class LastRun(
        /** When the run ended, wall clock. */
        val at: Long,
        /** How long it took, in milliseconds. */
        val ms: Long,
        /**
         * How much of [ms] the world was away for: calls, other apps, the screen off.
         *
         * 0 means it was not measured - a record written before this existed, or a run with no pause -
         * and it prints nothing rather than «0:00». The two numbers answer different questions: ms is
         * how long the run took, and this is how much of that was not the app working.
         */
        val away: Long = 0L,
        /**
         * How much of [ms] a teach held the screen for.
         *
         * A separate number from [away] because they are separate facts: the game was in front the
         * whole time he was teaching, and the phone was never gone. The two used to be one, so a
         * teach with the game in front read on the card as minutes the phone was away - and a run
         * the ceiling stopped after a long teach read as a slow device. 0 means not measured.
         */
        val teach: Long = 0L,
        /** Steps it completed, out of the steps the event has. */
        val done: Int,
        val of: Int,
        /** Touches it made, and how many of the steps were found on the first attempt. */
        val tries: Int,
        val first: Int,
        /** Why it stopped, in his words, or empty when it finished cleanly. */
        val why: String = "",
        /** The build it ran on, so a change in behaviour can be dated. */
        val v: String = "",
        /**
         * Steps the run passed over rather than played: a step whose fallback is skip advanced
         * without pressing anything. A run that finished with any of these did not really do the
         * whole event, and a card that says «تمام» for it is wrong.
         */
        val skipped: Int = 0,
        /**
         * The run played and the stage never confirmed it closed, so nothing was credited.
         *
         * The card decides a clean finish from `why` being empty, and this run has no stop reason - it
         * reached the end. Without this flag the card printed the previous run's clean line as if this
         * one had not happened, and the home row called it a skip.
         */
        val unconfirmed: Boolean = false
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("at", at)
            .put("ms", ms)
            .put("away", away)
            .put("teach", teach)
            .put("done", done)
            .put("of", of)
            .put("tries", tries)
            .put("first", first)
            .put("why", why)
            .put("v", v)
            .put("skipped", skipped)
            .put("unconfirmed", unconfirmed)
    }

    /** The last run recorded on an event file, or null when it has never run. */
    fun lastRunOf(json: JSONObject?): LastRun? {
        val o = json?.optJSONObject("lastRun") ?: return null
        if (!o.has("at")) return null
        return LastRun(
            at = o.optLong("at", 0L),
            ms = o.optLong("ms", 0L),
            away = o.optLong("away", 0L),
            teach = o.optLong("teach", 0L),
            done = o.optInt("done", 0),
            of = o.optInt("of", 0),
            tries = o.optInt("tries", 0),
            first = o.optInt("first", 0),
            why = o.optString("why", ""),
            v = o.optString("v", ""),
            skipped = o.optInt("skipped", 0),
            unconfirmed = o.optBoolean("unconfirmed", false)
        )
    }

    /**
     * A repair was made to this row and no run has confirmed it yet.
     *
     * Every repair path ends the same way: he accepts, the row is written, and the next run presses
     * with the new value unattended. A re-cut crop from a failing frame can be the control, or a
     * highlight, or a number, or background that happened to sit at the taught box - the resemblance
     * filter is a filter, not a proof - and the app's own doctrine is that no tap lands where a
     * taught picture did not match. A repaired picture was never taught, and until this existed
     * nothing told "just repaired" apart from "trusted".
     *
     * Its honest limit, and it is the reason this is a rehearsal rather than a refusal: a monitor
     * pass proves the pictures match, not that the game reacts to the press. It is the difference
     * between the app guessing once and pressing, and the app guessing and showing him first.
     */
    fun markVerify(context: Context, eventId: String) {
        update(context, eventId) { json ->
            json.put("verifyNext", true)
            // A new repair starts its own count: the two tries belong to the picture he just accepted,
            // not to the row's whole history.
            json.put("verifyTries", 0)
        }
    }

    /**
     * How many rehearsals have stopped since the picture was last repaired.
     *
     * The rehearsal exists so no tap lands where a taught picture did not match. But the re-cut crop
     * IS a picture he accepted, so the rehearsal is an extra proof, not a condition he set - and an
     * unbounded one costs him the event for ever: a rehearsal presses nothing, so a path whose second
     * control only appears after the first press can never pass, and the flag would keep the row in
     * rehearsal on every run after it.
     */
    fun verifyTries(context: Context, eventId: String): Int =
        read(context, eventId)?.optInt("verifyTries", 0) ?: 0

    /** Counts a stopped rehearsal, and answers how many there have been. */
    fun bumpVerifyTries(context: Context, eventId: String): Int {
        var tries = 0
        update(context, eventId) { json ->
            tries = json.optInt("verifyTries", 0) + 1
            json.put("verifyTries", tries)
        }
        return tries
    }

    /** The most rehearsals a repaired picture gets before the row plays with the picture he accepted. */
    const val VERIFY_TRIES = 2

    /** The next run of this row is a rehearsal. */
    fun verifyNext(context: Context, eventId: String): Boolean =
        read(context, eventId)?.optBoolean("verifyNext", false) ?: false

    /**
     * A clean pass: every step matched and none was skipped. Only then is the repair confirmed.
     *
     * A pass that stopped keeps the flag: it proved nothing about the steps it never reached.
     */
    fun clearVerify(context: Context, eventId: String) {
        update(context, eventId) { json ->
            json.remove("verifyNext")
            json.remove("verifyTries")
        }
    }

    /** True when this event needs his eyes: it failed, or it was created without being confirmed. */
    fun isUnderReview(context: Context, eventId: String): Boolean =
        (read(context, eventId)?.optString("state") ?: OK) == REVIEW

    fun markReview(context: Context, eventId: String, reason: String) {
        update(context, eventId) { json ->
            json.put("state", REVIEW)
            json.put("reviewReason", reason)
            json.put("reviewedAt", System.currentTimeMillis())
        }
    }

    /**
     * The last run with the build it ran on filled in, when the runner did not name one.
     *
     * The field existed and was never filled, so a change in behaviour could not be dated from the row:
     * "it started failing on the 24th" was all it could say. This file holds the Context, so the build
     * is filled here rather than asked of every caller - and it is the same [RunLedger.buildTag] the
     * ledger's own seam writes, so the row and the file cannot name different builds.
     */
    private fun dated(context: Context, run: LastRun): LastRun =
        if (run.v.isNotBlank()) run else run.copy(v = RunLedger.buildTag(context))

    /**
     * Whether this event id is the play half of a row he started by hand.
     *
     * A hand-started row queues two events - the doorway and what is inside - and both finish through the same
     * per-event block, each building its own LastRun. Both wrote it to one key, so the record every reader sees was
     * whichever half finished last: on a row with a play side, the play half's count overwrote the doorway's, and
     * RowVerdict, the page's runTotal and the report's stopped-or-finished all read the play side's numbers against
     * the path's step count printed beside them.
     */
    fun isPlayHalf(eventId: String): Boolean = eventId.startsWith("rowplay:")

    /**
     * The key one event's last run is written under.
     *
     * The path half keeps `lastRun`, which is the row's own record: the row is the doorway, and every reader of a
     * row's last run wants that one. The play half keeps its own under `lastRunPlay` rather than losing it - one
     * press is two events and each of them did run.
     *
     * [countsForPress] is [countsRun]'s answer, and the caller passes the one it counted by - FlowRunner sends
     * countsPress(event), the same call the counter uses. Without it the two answered the same question differently:
     * a hand-started row is queued as listOfNotNull(forcedPathEvent, forcedPlayEvent), and forcedPathEvent is null
     * when no path step has a picture - so a row with play steps only is sent as one event, `rowplay:`. The counter
     * counted it, because it is the press, and the record went to `lastRunPlay`, which nothing reads: the row counted
     * a run and lost the record of it, the card showed no last run and the verdict said it never ran. A play half
     * with a doorway beside it keeps its own key; a play half that IS the press keeps `lastRun`, because it is the
     * row's only run.
     */
    fun lastRunKey(eventId: String, countsForPress: Boolean = countsRun(eventId)): String =
        if (countsForPress) "lastRun" else "lastRunPlay"

    /**
     * The keys one event's stop pointer is written under.
     *
     * The same split as [lastRunKey], for the same reason: a hand-started row queues both halves and either can
     * stop last, so the play half's stop moved the row's «وقف عند الخطوة N من M» away from the doorway's - and the
     * card reads the doorway's pointer against the path's step count. The play half keeps its own two keys rather
     * than losing them: it did stop, and where is a fact about that half.
     */
    fun lastStopKeys(eventId: String, countsForPress: Boolean = countsRun(eventId)): Pair<String, String> =
        if (countsForPress) "lastStopStep" to "lastStopOfSteps"
        else "lastStopStepPlay" to "lastStopOfStepsPlay"

    /**
     * Whether this event's finish counts as one run of the row.
     *
     * One press is one run. The counters moved per half, so a single press on a row with a play side added two to
     * «شغّل N مرة», to ok/failed and to the day's finished events.
     */
    fun countsRun(eventId: String): Boolean = !isPlayHalf(eventId)

    /** A run that worked: the event earns trust and keeps the score of how often it does. */
    fun noteSuccess(
        context: Context,
        eventId: String,
        lastRun: LastRun? = null,
        /** Whether this event's finish is the press's finish: [countsRun]'s answer, sent by the caller. */
        countsForPress: Boolean = countsRun(eventId)
    ) {
        update(context, eventId) { json ->
            val stats = json.optJSONObject("stats") ?: JSONObject()
            // One press is one run: a play half with a doorway beside it does not count, or a hand-started row added
            // two to every number. The flag is the caller's, so the count and the key cannot disagree.
            if (countsForPress) {
                stats.put("runs", stats.optInt("runs") + 1)
                stats.put("ok", stats.optInt("ok") + 1)
                // A run that worked breaks the streak, so one bad evening does not bench a good event.
                stats.put("streak", 0)
            }
            json.put("stats", stats)
            // And it clears the last stop, so an old reason never sits under a row that just worked.
            json.put("state", OK)
            json.remove("reviewReason")
            json.remove("reviewAtStep")
            json.remove("reviewOfSteps")
            // And the date written beside that note. It was left behind, and the card prints it
            // unconditionally, so a row that failed once and then ran clean showed «تمام» with
            // « · 29 ديسمبر 21:40» under it - a date that dates nothing, on the card he opens to decide
            // whether to re-teach, and the one state where he cannot tell whether the row is fine.
            json.remove("reviewedAt")
            // A run that finished leaves what it did, and the reason it once stopped goes with it.
            if (lastRun != null) {
                json.put(lastRunKey(eventId, countsForPress), dated(context, lastRun).toJson())
                // When it ran, on the stats object, which is where the report reads it from. Nothing wrote
                // this key, so every row printed "last none", the day's run and finished counts were always
                // zero, and a row interrupted once showed the marker for ever.
                // This is the result stamp - when the result was written - and not the stamp the queue holds an
                // event on: that one is FlowState.playedAt, when the app handed the event to the run.
                stats.put("lastRunAt", System.currentTimeMillis())
                json.put("stats", stats)
            }
        }
    }

    /**
     * A run that failed: counted, and the event goes under review rather than being trusted. Where
     * it stopped is kept too, so the card can say it afterwards instead of going quiet.
     */
    fun noteFailure(
        context: Context,
        eventId: String,
        reason: String,
        step: Int = 0,
        steps: Int = 0,
        lastRun: LastRun? = null,
        /**
         * Whether this stop counts against the event: the failure count, the streak and the review state.
         *
         * False for a stop the app caused - a lost picture file, a phone that could not keep up - where benching the
         * row would be blaming it for something it did not do. The pointer to the step is written either way, because
         * where the run stopped is what he needs in order to repair it.
         */
        counts: Boolean = true,
        /** Whether this event's finish is the press's finish: [countsRun]'s answer, sent by the caller. */
        countsForPress: Boolean = countsRun(eventId)
    ) {
        update(context, eventId) { json ->
            if (counts) {
                val stats = json.optJSONObject("stats") ?: JSONObject()
                // The play half's stop is still the row failing - the state, the reason and the date below are
                // written for it - but it is not a second run of the row when a doorway sits beside it.
                if (countsForPress) {
                    stats.put("runs", stats.optInt("runs") + 1)
                    stats.put("failed", stats.optInt("failed") + 1)
                    stats.put("streak", stats.optInt("streak") + 1)
                }
                json.put("stats", stats)
                json.put("state", REVIEW)
                json.put("reviewReason", reason)
                // The date belongs to the note, so it is written with the note and only then. It used
                // to be written on every stop, so a stop the app caused - a lost picture, a phone
                // that could not keep up - dated a note it did not write, and overwrote the date of
                // a note an earlier blamed stop had left on the row. The card would then say the old
                // reason was written at the time of the newer, blameless stop.
                json.put("reviewedAt", System.currentTimeMillis())
                // The step the reason is about travels with the reason. It used to be written on
                // every stop, so a blameless stop later in the day moved the pointer away from the
                // stop the reason describes: the card then said "stopped at step 5" beside a reason
                // that was written at step 3.
                if (step > 0) json.put("reviewAtStep", step)
                if (steps > 0) json.put("reviewOfSteps", steps)
            }
            // The latest stop's own pointer, written on every stop, blamed or not: which step the run
            // stopped at is what he needs in order to repair it, and that is true of a stop the app
            // caused. It is a different fact from the reason's step, so it is a different key - and the
            // play half writes its own, or its stop moved the pointer the card reads away from the doorway's.
            val (stepKey, ofKey) = lastStopKeys(eventId, countsForPress)
            if (step > 0) json.put(stepKey, step)
            if (steps > 0) json.put(ofKey, steps)
            // Written through the same lock as the stats, so it can never race a teach landing on
            // the row and put an old list of steps back over it.
            if (lastRun != null) {
                json.put(lastRunKey(eventId, countsForPress), dated(context, lastRun).toJson())
                // The same key noteSuccess writes, for the same reason: the report reads the row's last run
                // from stats.lastRunAt, and nothing wrote it.
                val statsNow = json.optJSONObject("stats") ?: JSONObject()
                statsNow.put("lastRunAt", System.currentTimeMillis())
                json.put("stats", statsNow)
            }
        }
    }

    /** How many runs in a row have failed; a success puts it back to zero. */
    fun consecutiveFailures(context: Context, eventId: String): Int =
        read(context, eventId)?.optJSONObject("stats")?.optInt("streak", 0) ?: 0

    /**
     * True once an event has failed [FAILS_TO_BENCH] runs in a row. It stays out of automatic runs
     * until he teaches it again: burning every run on a path that no longer matches is worse than
     * saying plainly that it needs him.
     */
    /**
     * The step a run stopped at, counting from one, or 0 when no stop has been recorded.
     *
     * Written by every stop, blamed or not, so the card can say where it stopped without the row being under review:
     * a lost picture file is the phone's, and he still needs to know which step to repair.
     */
    fun stopStep(context: Context, eventId: String): Int =
        read(context, eventId)?.let { json ->
            // lastStopStep is every stop; reviewAtStep is where the note's reason was written, and a
            // row from before this split has only that one.
            json.optInt("lastStopStep", json.optInt("reviewAtStep", 0))
        } ?: 0

    /** How many steps the event had when it stopped, or 0. */
    fun stopOfSteps(context: Context, eventId: String): Int =
        read(context, eventId)?.let { json ->
            json.optInt("lastStopOfSteps", json.optInt("reviewOfSteps", 0))
        } ?: 0

    /** Why an event is محل نظر, or "" when it is not. Read by the day report. */
    fun reviewReason(context: Context, eventId: String): String =
        read(context, eventId)?.optString("reviewReason").orEmpty()

    fun isBenched(context: Context, eventId: String): Boolean =
        consecutiveFailures(context, eventId) >= FAILS_TO_BENCH

    /** A fresh teach clears the bench and the streak, so the next run starts from zero. */
    fun clearBench(context: Context, eventId: String) {
        update(context, eventId) { json ->
            val stats = json.optJSONObject("stats") ?: JSONObject()
            stats.put("streak", 0)
            json.put("stats", stats)
            json.put("state", OK)
            json.remove("reviewReason")
        }
    }

    /**
     * Corrects a shared step and takes every row that uses it off the bench.
     *
     * One call, so the page can show the card and act on one answer without knowing how the library,
     * the rows and the bench fit together. The entry keeps its id (StepLibrary.repair), so every row
     * that borrows it resolves the corrected picture; each of those rows then has its failure streak
     * cleared, because the reason it was benched was the picture that has just been replaced. A row
     * that borrows a different entry is left exactly as it was.
     *
     * Returns true only when the entry was actually repaired.
     */
    fun repairSharedStep(context: Context, ref: String, picture: java.io.File?): Boolean {
        if (ref.isBlank()) return false
        // Read before the write. The repair is the half that cannot be taken back from here, and a rows read that
        // threw after it left the library on a new picture with its rev bumped, the borrowing rows still benched on
        // the picture that no longer exists, and the card saying the repair failed - so he pressed «صلّح» again, and
        // every press copied another picture into the library folder. A read that fails is a real failure now, and
        // the first press is the first attempt.
        val rows = runCatching { EventRows.list(context) }.getOrNull() ?: return false
        val repaired = StepLibrary.repair(context, ref, picture) ?: return false
        var cleared = 0
        for (row in rows) {
            val carries = (row.path + row.play).any { it.ref == ref }
            if (!carries) continue
            clearBench(context, row.id)
            cleared++
        }
        SafetyLog.write(
            context,
            "shared step ${repaired.id} repaired to rev ${repaired.rev}; $cleared row(s) taken off the bench"
        )
        return true
    }

    /** Remembers where a step's control was last found, so a later run can look there first. */
    /**
     * Notes that this event's run was cut off, on its own durable slot.
     *
     * Deliberately not [noteFailure]: a run the process did not outlive is not the event failing, and
     * counting it would put a good row under review after three phone calls. Nothing here touches the
     * failure streak, the review flag or the bench - it records that the run stopped at a step, and when.
     *
     * [stepId] is the durable key and [step] is only for reading: a step id from before a re-teach
     * resolves to nothing, and a caller that cannot resolve it starts from the beginning rather than
     * trusting the index.
     */
    fun noteInterrupted(
        context: Context,
        eventId: String,
        stepId: String,
        step: Int,
        at: Long,
        note: String
    ) {
        if (eventId.isBlank()) return
        update(context, eventId) { json ->
            json.put(
                "interrupted",
                JSONObject()
                    .put("stepId", stepId)
                    .put("step", step)
                    .put("at", at)
                    .put("note", note)
            )
        }
    }

    fun noteAnchor(context: Context, eventId: String, stepId: String, x: Float, y: Float) {
        update(context, eventId) { json ->
            val anchors = json.optJSONObject("anchors") ?: JSONObject()
            anchors.put(stepId, JSONObject().put("x", x.toDouble()).put("y", y.toDouble()))
            json.put("anchors", anchors)
        }
    }
}
