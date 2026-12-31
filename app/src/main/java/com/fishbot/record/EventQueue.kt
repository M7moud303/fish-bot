package com.fishbot.record

/**
 * The one queue of events a run works through.
 *
 * A run used to be about one event: something started it, it played, it stopped. Here the queue owns
 * the set instead. It holds every event the profile knows, asks the screen which of them are
 * actually there, hands out whichever one is, and remembers what it has already handed out so a
 * later look at the same screen does not play it again.
 *
 * What it does not own is how an event is played or whether it is allowed to touch the screen. The
 * watchdogs, the tap gate and the account check all stay where they were, in the runner, in front of
 * every touch. This class decides order and presence, and nothing else - which is why it can be read
 * and tested on its own.
 */
data class QueueMember(
    val id: String,
    val name: String,
    /** The picture that identifies this event on the events screen. No picture, never on screen. */
    val entry: String?,
    /**
     * Set when the event cannot be played as it stands - a shared step it references is missing, so
     * its path is incomplete. It is reported by name and never guessed at.
     */
    val broken: String? = null,
    /** Failed its last runs in a row: it needs a fresh teach before it is offered again. */
    val benched: Boolean = false,
    /**
     * When the app last handed this event to a run, wall clock, 0 when it never has. This is the
     * app's own record of what it did, not the game's counter: the game may well hand out more
     * attempts today, so nothing here may be read as "the day is spent".
     *
     * Named after its source, [FlowState.playedAt], which is also the stamp [HoldPolicy] compares a finish against.
     * The row's `stats.lastRunAt` is a different fact under the old shared name: when the result was recorded.
     */
    val playedAt: Long = 0L
)

/** One look at the screen: what can be played now, and what was asked for but is not there. */
data class QueueScan(
    /**
     * The events that are on screen right now, ready to be played one after another, oldest run
     * first - not the order he taught them in.
     */
    val queue: List<QueueMember>,
    /** Events that are known and fine but were not on the screen this time. */
    val missing: List<String>,
    /**
     * The same events, by id, filled at the same two places that fill [missing].
     *
     * [missing] is names and stays names: the log line and the status line read as they did, and a
     * reader that wants a sentence keeps getting one. But a name is not a key - the name dialog lets
     * him type one that already exists - so a reader that SELECTS by name matches every row with that
     * name. FlowRunner's «مش موجود النهارده» did exactly that: with two rows called «صيد» and one of
     * them off screen, the filter matched both and named the name twice, and the row that was on the
     * screen was reported missing. Same defect as excluding by name, on the other side of the same
     * condition.
     */
    val missingIds: List<String>,
    /** Events held back because they failed too often. */
    val benched: List<String>,
    /** Events that cannot play as they stand, each with the reason. */
    val broken: List<QueueMember>,
    /**
     * Events the app played too recently to offer again. They are on the screen and they are fine:
     * the app is pacing itself, which is its own claim and never a claim about the game.
     */
    val cooling: List<String> = emptyList(),
    /**
     * The same events, by id, filled at the place that fills [cooling].
     *
     * [cooling] is names because the line he reads is names. A reader that SELECTS with it matches every
     * row of that name, and the name dialog lets him type one that already exists - so the run's own
     * cooldown line was computed over the wrong rows whenever two shared a name. A name is not a key.
     */
    val coolingIds: List<String> = emptyList(),
    /**
     * False when this sweep has not looked at every event yet.
     *
     * A sweep can span frames: looking for one event's picture is a full walk of the frame, so the
     * runner spreads the looks over a few frames instead of paying for all of them on one. An
     * incomplete sweep is not a decision - [queue] is what has been found so far, and the events it
     * has not reached are in none of these lists, least of all [missing].
     */
    val complete: Boolean = true,
    /**
     * Events with no entry picture at all: they can never be recognised, so they are never on the screen.
     *
     * They were put in [missing] beside the events that simply are not there this time, and the two are different
     * facts: one will be back tomorrow, the other can never be recognised until he teaches its picture, and the
     * sentence for it is an instruction, not a wait. It has its own list so the run can say the right one - and so
     * a run whose only unplayable row is one of these stops saying «مفيش أحداث ظاهرة» about a row that is the whole
     * reason nothing can be played.
     */
    val blind: List<String> = emptyList()
) {
    val nothingToTake: Boolean get() = queue.isEmpty()
}

class EventQueue(
    members: List<QueueMember>,
    /** A single event asked for by name: the queue is the same queue, narrowed to one member. */
    private val onlyId: String? = null
) {

    private val live: List<QueueMember> =
        members.filter { onlyId == null || it.id == onlyId }

    /** Handed out in this run. A second look at the same screen does not offer them again. */
    private val played = LinkedHashSet<String>()

    /** How many events this queue could ever play, before looking at the screen. */
    val size: Int get() = live.size

    /**
     * Looks at the screen once and returns what can be played.
     *
     * An event the screen shows is offered, whatever the app did with it earlier. The queue used to
     * skip anything its own state called done today, and that was a claim it could not back up: the
     * game renews attempts and gives more than one, so an evening run's first look came back empty
     * while the events sat plainly on the screen, the run said so for fifteen seconds, and the next
     * look played them anyway. The row said "finished today" about an event it was about to run.
     *
     * [present] answers whether an event's picture is on the screen, or null when this sweep has not
     * looked at that event yet - which is not the same answer as "it is not there".
     *
     * [skipIfPlayedWithin] is the app's own pacing instead. It says only this: a run that starts
     * again two minutes after the last one does not walk straight back into the same event. Zero
     * switches it off, and a named event is his pick, so it is never held back by it.
     */
    fun scan(
        present: (QueueMember) -> Boolean?,
        now: Long = 0L,
        skipIfPlayedWithin: Long = 0L,
        /**
         * How long this particular member is held back and from when, in place of [skipIfPlayedWithin].
         *
         * The queue used to hold every event for the same half hour, with no idea whether the run it
         * was holding it for had worked or failed: an event that failed was made to wait exactly as
         * long as one that finished cleanly. Which of the two it was is not something the queue knows
         * - it has never had an opinion about whether a run succeeded, and the state it would need
         * lives with the caller - so the caller answers it, per member, and null keeps the old
         * behaviour for every call site that has no such answer to give.
         */
        holdOf: ((QueueMember) -> HoldPolicy.Held)? = null,
        /**
         * The events a run may play, or null when every event is allowed.
         *
         * The selection he ticks in the list is a filter here and nowhere else: the queue already
         * decides what is on the screen and what order to play it in, so "play the ticked ones" is the
         * same machine with a narrower list rather than a second runner beside it. Null is the whole
         * list - he ticked nothing, so the run is over everything he has.
         */
        allow: Set<String>? = null
    ): QueueScan {
        var complete = true
        val queue = ArrayList<QueueMember>()
        val missing = ArrayList<String>()
        val missingIds = ArrayList<String>()
        val blind = ArrayList<String>()
        val benched = ArrayList<String>()
        val broken = ArrayList<QueueMember>()
        val cooling = ArrayList<String>()
        val coolingIds = ArrayList<String>()
        for (member in live) {
            if (allow != null && member.id !in allow) continue
            if (member.id in played) continue
            if (member.broken != null) {
                broken.add(member)
                continue
            }
            if (member.benched) {
                benched.add(member.name)
                continue
            }
            val entry = member.entry
            if (entry == null) {
                // An event with no identifying picture can never be recognised, so it is never offered - and it is
                // not "missing today": nothing about it changes tomorrow, and the fix is teaching its picture. Its
                // own list, so the run can say which of the two it is looking at.
                blind.add(member.name)
                continue
            }
            // The moment comes with the duration: the half hour after a finish is measured from the finish, not
            // from the start of the run that finished, or a long run spends the whole hold before it ends.
            val held = holdOf?.invoke(member)
            val hold = held?.ms ?: skipIfPlayedWithin
            val since = held?.from ?: member.playedAt
            if (onlyId == null && hold > 0 && since > 0 &&
                now - since < hold
            ) {
                // On the screen, fine, and too recent to play again: named on its own, because
                // calling it missing would be the same kind of false line this change removed.
                cooling.add(member.name)
                coolingIds.add(member.id)
                continue
            }
            // A member this sweep has not reached yet is left out of every list: not offered, and
            // above all not called missing - "not on the screen" is a claim about the screen, and
            // this one is only a claim about how far the sweep has got.
            when (present(member)) {
                null -> complete = false
                true -> queue.add(member)
                false -> {
                    missing.add(member.name)
                    missingIds.add(member.id)
                }
            }
        }
        // The order he taught them in is fixed, and a loop only plays the first few of it: with more
        // events on the screen than a loop may play, the tail of a fixed order is never reached, so
        // the same few ran in the same order every loop and the rest waited on a cooldown that
        // someone who plays once a day never reaches. Oldest first, and never-run before that: the
        // event that just ran carries the newest stamp, so it lands at the back by itself and every
        // event eventually gets played. The sort is stable, so equal stamps keep his order - on a
        // fresh install, where every stamp is zero, nothing he taught first jumps the queue.
        // Only what will run is sorted: missing, benched and cooling are reports, not a run order.
        val ordered = queue.sortedBy { it.playedAt }
        return QueueScan(ordered, missing, missingIds, benched, broken, cooling, coolingIds, complete, blind)
    }

    /** Records that this member was handed to the runner, so no later scan offers it again. */
    fun played(member: QueueMember) {
        played.add(member.id)
    }

    fun playedCount(): Int = played.size
}
