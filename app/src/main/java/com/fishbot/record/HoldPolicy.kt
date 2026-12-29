package com.fishbot.record

/**
 * How long the app waits before it offers an event again.
 *
 * This is the app's own pacing and nothing else. It is not a claim about the game's counter: the game renews
 * attempts and gives more than one, so "played today" was never something the app could know. A hold says
 * only what this bot did, and it is still what stops a restart walking straight back into the event it just
 * finished.
 *
 * The single hold the queue uses today applies the same half hour to every event, whatever came of its last
 * run: an event that finished and one that failed at its first step wait exactly as long. That is the
 * outcome-blind half of the cooldown. This is the other half - the answer per event - written and tested so
 * that when the queue can take one hold per member the wire is one line:
 *
 *     skipIfPlayedWithin = ...            // today: one number for the whole run
 *     hold = { member -> HoldPolicy.holdMs(state.status(member.id)) }
 *
 * Until then [FlowRunner]'s single number comes from [AFTER_DONE_MS], so the pacing lives in one place and
 * nothing behaves differently.
 */
object HoldPolicy {

    /**
     * The hold after a run that finished cleanly.
     *
     * Half an hour is the app's own pace: long enough that a restart does not replay the event it just
     * finished, short enough that an event the game has renewed is offered again in the same session.
     */
    const val AFTER_DONE_MS = 30 * 60_000L

    /**
     * The hold after a run that did not finish, or that never started: none.
     *
     * A failed event is either worth another try on the next scan or is on its way to being benched by its
     * own failure count - EventStore.FAILS_TO_BENCH in a row and the row is out until he re-teaches it. Waiting half an hour
     * first changes neither: it only makes the retry the failure count is designed to make happen arrive
     * half an hour late, and it leaves him watching a bot that is not doing anything about the event that
     * just failed.
     */
    const val AFTER_OTHER_MS = 0L

    /** The hold for an event whose day-status is [status], from [FlowState]. */
    fun holdMs(status: String): Long =
        if (status == FlowState.DONE) AFTER_DONE_MS else AFTER_OTHER_MS

    /** The same number in whole minutes, for the line he reads. */
    fun minutes(ms: Long): Long = ms / 60_000L
}
