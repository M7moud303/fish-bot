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
class FlowState(
    context: Context,
    /**
     * The account this state belongs to, handed in rather than asked for.
     *
     * The file was already one per account, but the account was read once, when this object was built -
     * and a run builds it at its start, while the resolver can switch the active account on a later
     * screen (AccountResolver -> AccountStore.setActive). A run that crossed a switch then wrote its day
     * state into the account it began on while its ledger lines named the account it ended on: the marks
     * landed on the account that did not play, and the one that did was offered the same events again.
     * The run's own account is what the caller already holds for its rows and its covers; this takes it.
     * It is readable because the day's other counters are keyed by account too, and the runner is the only
     * thing that knows which account it is playing for after the resolver has switched the active one.
     */
    val accountId: String = AccountStore.active(context)
) {

    private val app = context.applicationContext

    private val prefs = app.getSharedPreferences(
        "flow_state_$accountId",
        Context.MODE_PRIVATE
    )

    /**
     * The day this object reports, when the caller pinned one.
     *
     * A run reads and writes the day's marks for its whole life, and a run that crosses midnight used to
     * move under itself: an event finished at 23:59 was marked done on the day it began, and a minute
     * later that mark was a key of another day - so the same event read as pending and the next scan in
     * the same run offered it again, an entry the game had already used, written as a failure on a good
     * row. The runner pins the day it started on. Every other reader of this class - the pages, the
     * report - leaves it unpinned and reads the clock, which is what they want.
     */
    private var pinnedDay: String? = null

    /** The day this run is played on: the one it started on, not the one the clock says now. */
    fun pinDay(day: String) {
        if (day.isNotBlank()) pinnedDay = day
    }

    fun today(): String = pinnedDay ?: TodaySource.dayKey(app)

    /** pending, done or skipped for [eventId] today. */
    fun status(eventId: String): String = prefs.getString("${today()}/$eventId", PENDING) ?: PENDING

    fun mark(eventId: String, value: String) {
        val edit = prefs.edit().putString("${today()}/$eventId", value)
        // Any word that is not «in progress» means no stage is standing, so the pointer goes with it -
        // one rule here rather than a clear at every place an event can finish, which is the kind of
        // call site that gets forgotten.
        if (!value.startsWith("$IN_PROGRESS:")) edit.remove("$PROGRESS_PREFIX$eventId")
        edit.apply()
        pruneOtherDays()
    }

    fun isDoneToday(eventId: String): Boolean = status(eventId) == DONE

    /**
     * When this event last finished cleanly, wall clock, 0 when it never has - and it does not roll
     * at midnight.
     *
     * The hold that keeps a run from walking straight back into the event it just finished was read
     * off the day's word, and the day's word rolls at local midnight: a row finished at 23:50 read
     * PENDING at 00:00, HoldPolicy answered zero, and a run that crossed midnight played it again on
     * the same screen and spent an attempt doing it. He plays at night, so that was his ordinary
     * hour. Same shape as [markInProgress]'s pointer: the fact belongs to the run, not to the day.
     */
    fun finishedAt(eventId: String): Long = prefs.getLong("$FINISHED_PREFIX$eventId", 0L)

    fun markFinished(eventId: String, at: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("$FINISHED_PREFIX$eventId", at).apply()
    }

    /**
     * Drops the run stamps of a row whose steps were just rewritten, because it is not the row that ran.
     *
     * A re-teach - or a one-step repair - writes a new path, and the stamps beside it were written for
     * the path it replaced: [finishedAt] still says this row finished cleanly and [playedAt] says the
     * app walked into it, so [HoldPolicy.holdFor] answers the half hour and the queue skips the row for
     * every sweep after the fix. The log then names the reason - «لسه متلعب من قريب» - which from where
     * he sits is the fix not taking, and the row he just corrected is the one row the bot will not play.
     * The new path has not run at all.
     *
     * The half hour itself is right and stays: it is what keeps a restart from walking back into the
     * event it just finished, and that event's path has not changed. Rewriting the steps is the one act
     * that says this path is a different one.
     */
    fun forget(eventId: String) {
        val edit = prefs.edit()
        for (key in forgetKeys(today(), eventId)) edit.remove(key)
        edit.apply()
    }

    /**
     * The event was started and has not finished: the step it is on, from zero.
     *
     * Without this the day held one word per event - pending, done, skipped - and the step index lived only
     * in the runner. Every interruption (a failure at step 3, the ceiling, his own stop, the phone killing the
     * app) then left the game on a stage screen with nothing written down, and the next run scanned for entry
     * pictures that are not on it: the only recovery was his finger, and four timed-out replays bench a row
     * whose path was fine.
     */
    fun markInProgress(eventId: String, step: Int) {
        // The pointer is about the game's stage, not about the day: written under the day key it stopped
        // existing at midnight, so a stage still standing on screen read as «مش موجود النهارده», the row
        // lost the step it stopped at, and the next play started at 1 on a stage sitting at 3. The day's
        // word is still written, because the pages and the hold policy read it.
        prefs.edit().putInt("$PROGRESS_PREFIX$eventId", step).apply()
        mark(eventId, "$IN_PROGRESS:$step")
    }


    /**
     * Clears a pointer left by an interrupted run, without claiming the run stopped on its first step.
     *
     * The day's zero is not "no pointer": a run that started and is on its first step is written as
     * «in-progress:0», and the runner reads any pointer as "this row is mid-stage, open the game and
     * continue". So a row whose pointer is dropped has to go back to pending, not to zero - written as
     * zero it reads as a run that began and stopped on step one, and the page would tell him to open the
     * game and continue a row that never started.
     *
     * Only a pointer is cleared. A row that finished or was skipped today keeps its word: those are the
     * day's answers, not a run's leftovers.
     */
    fun clearInProgress(eventId: String) {
        prefs.edit().remove("$PROGRESS_PREFIX$eventId").apply()
        if (inProgressStep(eventId) != null) mark(eventId, PENDING)
    }

    /**
     * The step an unfinished run stopped on, or null when the event is not in progress.
     *
     * Null for every event he has not started today, so the normal case reads exactly as it did: a fresh event
     * starts at zero and nothing else changes.
     */
    fun inProgressStep(eventId: String): Int? {
        // The day-independent pointer first, then the day's own word for anything written before it.
        if (prefs.contains("$PROGRESS_PREFIX$eventId")) {
            return prefs.getInt("$PROGRESS_PREFIX$eventId", 0)
        }
        val value = status(eventId)
        if (!value.startsWith("$IN_PROGRESS:")) return null
        return value.removePrefix("$IN_PROGRESS:").toIntOrNull()
    }

    /**
     * When the app last handed this event to a run today, wall clock, 0 when it has not.
     *
     * Kept here rather than on the event file because it is a fact about this bot's behaviour and
     * not about the event: the row's own record says how a run went, this says when the app last
     * walked into it, which is what a cooldown is for.
     */
    fun playedAt(eventId: String): Long = maxOf(
        prefs.getLong("${today()}/at/$eventId", 0L),
        // Dayless, like the finish it is compared against: the day key resets at local midnight, and
        // the queue needs a stamp above zero to hold a member at all - so a run that crossed midnight
        // read no stamp, skipped the hold, and played the event it had finished minutes before.
        prefs.getLong("$PLAYED_PREFIX$eventId", 0L)
    )

    fun notePlayed(eventId: String, at: Long) {
        prefs.edit()
            .putLong("${today()}/at/$eventId", at)
            .putLong("$PLAYED_PREFIX$eventId", at)
            .apply()
        pruneOtherDays()
    }

    /**
     * Drops every key from a day that is not today.
     *
     * A key per event per day, written on every mark and never removed, and the file is rewritten
     * whole on each write: it grew for the life of the install, and only this day's keys are ever
     * read. PlayBudget carries the same rule with its own prune; [resetToday] does the opposite job
     * and had no caller.
     */
    private fun pruneOtherDays() {
        val keep = "${today()}/"
        // Today's keys, and the stage pointer, which belongs to the game and not to the day. Without the
        // second exemption this deleted the pointer in the same call that wrote it - markInProgress
        // writes it and then calls mark, which ends here - so the midnight fix was inert.
        // The two stamps the hold compares are exempt, for the reason they are dayless at all: the
        // prune ran on every mark, and it deleted the finish stamp the mark beside it had just written.
        // [HoldPolicy.holdFor] then read 0 and answered "no hold", so the half hour that keeps a run
        // from walking back into the event it just finished applied to the last event finished and to
        // nothing else - and not at all across midnight, which is when he plays.
        val stale = prefs.all.keys.filter {
            !it.startsWith(keep) && !it.startsWith(PROGRESS_PREFIX) &&
                !it.startsWith(FINISHED_PREFIX) && !it.startsWith(PLAYED_PREFIX)
        }
        if (stale.isEmpty()) return
        val edit = prefs.edit()
        for (key in stale) edit.remove(key)
        edit.apply()
    }

    fun resetToday() {
        val prefix = "${today()}/"
        val edit = prefs.edit()
        for (key in prefs.all.keys) if (key.startsWith(prefix)) edit.remove(key)
        edit.apply()
    }

    companion object {
        /** Dayless on purpose: see [finishedAt]. */
        private const val FINISHED_PREFIX = "finished/"
        /** Dayless on purpose, for the reason the finish stamp is: one per event, never pruned. */
        private const val PLAYED_PREFIX = "played/"
        /** The prefix the stage pointer lives under, beside the day rather than inside it. */
        private const val PROGRESS_PREFIX = "progress."

        /**
         * Every key a row's run leaves behind, named for the day it was written on.
         *
         * The day's word and its «played at» stamp are keyed by day; the finish and the dayless play
         * stamp are not, and both are what the hold reads. Spelled here rather than inside [forget] so a
         * test can say which keys it means without a preferences file behind it.
         */
        fun forgetKeys(day: String, eventId: String): List<String> = listOf(
            "$day/$eventId",
            "$day/at/$eventId",
            "$PROGRESS_PREFIX$eventId",
            "$FINISHED_PREFIX$eventId",
            "$PLAYED_PREFIX$eventId"
        )

        const val PENDING = "pending"

        /** The word an unfinished event's day-value starts with: «in-progress:3». */
        const val IN_PROGRESS = "in-progress"
        const val DONE = "done"

        /**
         * Played, and the app could not tell whether the stage closed.
         *
         * A state of knowledge, not a decision: the run happened, nothing was credited because the one fact
         * that decides a success was missing, and the row says so instead of borrowing a word that claims
         * more than the app knows.
         *
         * The day had a second word once - "skipped", for an event the bot chose to pass by - and nothing
         * wrote it: the runner writes this one where it used to, and no other path in the app decides to
         * skip an event. It is gone rather than kept as a word with no writer. If a skip becomes a real
         * decision, it comes back as its own word then.
         */
        const val UNCONFIRMED = "unconfirmed"
    }
}
